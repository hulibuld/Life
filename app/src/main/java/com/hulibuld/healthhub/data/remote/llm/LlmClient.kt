package com.hulibuld.healthhub.data.remote.llm

import com.hulibuld.healthhub.core.result.AppError
import com.hulibuld.healthhub.core.result.AppResult
import com.hulibuld.healthhub.core.security.LlmProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.io.IOException
import java.util.UUID

data class LlmConfig(
    val provider: LlmProvider,
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val maxTokens: Int = 4096,
    val enableThinking: Boolean = true,
    val anthropicVersion: String = "2023-06-01"
)

@Serializable
enum class ChatRole {
    @SerialName("system") SYSTEM,
    @SerialName("user") USER,
    @SerialName("assistant") ASSISTANT,
    @SerialName("tool") TOOL
}

@Serializable
data class ToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String
)

@Serializable
data class LlmMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: ChatRole,
    val content: String = "",
    val reasoningContent: String? = null,
    val thinkingSignature: String? = null,
    val toolCalls: List<ToolCall> = emptyList(),
    val toolCallId: String? = null,
    val toolName: String? = null
)

data class ToolDefinition(
    val name: String,
    val description: String,
    val parametersSchema: JsonObject
)

sealed interface StreamEvent {
    data class ReasoningDelta(val text: String) : StreamEvent
    data class TextDelta(val text: String) : StreamEvent
    data class ToolCallExecuting(val call: ToolCall) : StreamEvent
    data class ToolCallCompleted(val call: ToolCall, val resultJson: String) : StreamEvent
    data class TurnComplete(val message: LlmMessage, val finishReason: String?) : StreamEvent
    data class Failed(val error: AppError) : StreamEvent
}

class LlmClient(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val sseFactory: EventSource.Factory = EventSources.createFactory(okHttpClient)

    fun streamWithTools(
        config: LlmConfig,
        initialMessages: List<LlmMessage>,
        tools: List<ToolDefinition>,
        maxToolRounds: Int = 5,
        executeTool: suspend (ToolCall) -> AppResult<String>
    ): Flow<StreamEvent> = flow {
        val transcript = initialMessages.toMutableList()
        var round = 0
        while (round <= maxToolRounds) {
            var completedMessage: LlmMessage? = null
            var terminalError: AppError? = null

            streamSingleTurn(config, transcript, tools).collect { event ->
                when (event) {
                    is StreamEvent.TurnComplete -> completedMessage = event.message
                    is StreamEvent.Failed -> terminalError = event.error
                    else -> emit(event)
                }
            }

            terminalError?.let {
                emit(StreamEvent.Failed(it))
                return@flow
            }

            val assistantMsg = completedMessage ?: run {
                emit(StreamEvent.Failed(AppError.Protocol("流式响应意外提前结束")))
                return@flow
            }
            transcript += assistantMsg

            if (assistantMsg.toolCalls.isEmpty()) {
                emit(StreamEvent.TurnComplete(assistantMsg, "stop"))
                return@flow
            }

            for (call in assistantMsg.toolCalls) {
                emit(StreamEvent.ToolCallExecuting(call))
                val payload = when (val res = executeTool(call)) {
                    is AppResult.Success -> res.data
                    is AppResult.Failure -> buildJsonObject { put("error", res.error.userMessage) }.toString()
                }
                emit(StreamEvent.ToolCallCompleted(call, payload))
                transcript += LlmMessage(
                    role = ChatRole.TOOL,
                    content = payload,
                    toolCallId = call.id,
                    toolName = call.name
                )
            }
            round++
        }
        emit(StreamEvent.Failed(AppError.Protocol("工具调用轮次超过上限 ($maxToolRounds)")))
    }

    suspend fun quickComplete(
        config: LlmConfig,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 512
    ): AppResult<String> {
        var finalMsg: LlmMessage? = null
        var err: AppError? = null
        streamSingleTurn(
            config = config.copy(maxTokens = maxTokens, enableThinking = false),
            messages = listOf(
                LlmMessage(role = ChatRole.SYSTEM, content = systemPrompt),
                LlmMessage(role = ChatRole.USER, content = userPrompt)
            ),
            tools = emptyList()
        ).collect { ev ->
            when (ev) {
                is StreamEvent.TurnComplete -> finalMsg = ev.message
                is StreamEvent.Failed -> err = ev.error
                else -> Unit
            }
        }
        return err?.let { AppResult.Failure(it) }
            ?: AppResult.Success(finalMsg?.content.orEmpty())
    }

    fun streamSingleTurn(
        config: LlmConfig,
        messages: List<LlmMessage>,
        tools: List<ToolDefinition>
    ): Flow<StreamEvent> = callbackFlow {
        val request = try {
            buildRequest(config, messages, tools)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            trySend(StreamEvent.Failed(AppError.Protocol("构造请求失败: ${e.message}")))
            close()
            return@callbackFlow
        }

        val textBuf = StringBuilder()
        val reasoningBuf = StringBuilder()
        val signatureBuf = StringBuilder()
        val openAiToolAcc = mutableMapOf<Int, MutableToolCallAcc>()
        val anthropicToolAcc = mutableMapOf<Int, MutableToolCallAcc>()
        val geminiCalls = mutableListOf<ToolCall>()
        var finishReason: String? = null
        var finished = false

        val listener = object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                if (finished) return
                try {
                    when (config.provider) {
                        LlmProvider.DEEPSEEK, LlmProvider.OPENAI -> {
                            if (data.trim() == "[DONE]") {
                                finished = true
                                trySend(
                                    StreamEvent.TurnComplete(
                                        LlmMessage(
                                            role = ChatRole.ASSISTANT,
                                            content = textBuf.toString(),
                                            reasoningContent = reasoningBuf.toString().ifEmpty { null },
                                            toolCalls = openAiToolAcc.toSortedMap().values.map { it.toToolCall() }
                                        ),
                                        finishReason = finishReason
                                    )
                                )
                                close()
                                return
                            }
                            parseOpenAiChunk(data, textBuf, reasoningBuf, openAiToolAcc) { fr ->
                                if (fr != null) finishReason = fr
                            }.forEach { trySend(it) }
                        }

                        LlmProvider.ANTHROPIC -> {
                            val eventName = type.orEmpty()
                            if (eventName == "ping") return
                            val shouldClose = parseAnthropicEvent(
                                eventName, data, textBuf, reasoningBuf, signatureBuf, anthropicToolAcc,
                                onEmit = { trySend(it) },
                                onFinishReason = { fr -> if (fr != null) finishReason = fr },
                                onError = { err ->
                                    finished = true
                                    trySend(StreamEvent.Failed(err))
                                    close()
                                }
                            )
                            if (shouldClose) {
                                finished = true
                                val calls = if (finishReason == "tool_use") {
                                    anthropicToolAcc.toSortedMap().values.map { it.toToolCall() }
                                } else emptyList()
                                trySend(
                                    StreamEvent.TurnComplete(
                                        LlmMessage(
                                            role = ChatRole.ASSISTANT,
                                            content = textBuf.toString(),
                                            reasoningContent = reasoningBuf.toString().ifEmpty { null },
                                            thinkingSignature = signatureBuf.toString().ifEmpty { null },
                                            toolCalls = calls
                                        ),
                                        finishReason = finishReason
                                    )
                                )
                                close()
                            }
                        }

                        LlmProvider.GEMINI -> {
                            parseGeminiChunk(data, textBuf, reasoningBuf, geminiCalls) { fr ->
                                if (fr != null) finishReason = fr
                            }.forEach { trySend(it) }
                        }
                    }
                } catch (e: Exception) {
                    finished = true
                    trySend(StreamEvent.Failed(AppError.Protocol("SSE 解析失败: ${e.message}", data.take(200))))
                    eventSource.cancel()
                    close()
                }
            }

            override fun onClosed(eventSource: EventSource) {
                if (!finished) {
                    finished = true
                    if (config.provider == LlmProvider.GEMINI || textBuf.isNotEmpty() || openAiToolAcc.isNotEmpty()) {
                        trySend(
                            StreamEvent.TurnComplete(
                                LlmMessage(
                                    role = ChatRole.ASSISTANT,
                                    content = textBuf.toString(),
                                    reasoningContent = reasoningBuf.toString().ifEmpty { null },
                                    toolCalls = when (config.provider) {
                                        LlmProvider.GEMINI -> geminiCalls.toList()
                                        LlmProvider.ANTHROPIC -> anthropicToolAcc.toSortedMap().values.map { it.toToolCall() }
                                        else -> openAiToolAcc.toSortedMap().values.map { it.toToolCall() }
                                    }
                                ),
                                finishReason = finishReason
                            )
                        )
                    } else {
                        trySend(StreamEvent.Failed(AppError.Network("连接在收到完整回复前关闭")))
                    }
                    close()
                }
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                if (finished) return
                finished = true
                val err = when {
                    response != null && !response.isSuccessful -> {
                        val bodyStr = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
                        AppError.Http(response.code, bodyStr.take(512), config.provider.label)
                    }
                    t is IOException && t.message?.contains("Canceled", ignoreCase = true) == true -> {
                        AppError.Cancelled()
                    }
                    t != null -> AppError.Network(t.message ?: t.javaClass.simpleName, t)
                    else -> AppError.Network("未知网络错误")
                }
                trySend(StreamEvent.Failed(err))
                close()
            }
        }

        val eventSource = sseFactory.newEventSource(request, listener)
        awaitClose {
            finished = true
            eventSource.cancel()
        }
    }

    private fun buildRequest(config: LlmConfig, messages: List<LlmMessage>, tools: List<ToolDefinition>): Request {
        val base = config.baseUrl.trimEnd('/')
        return when (config.provider) {
            LlmProvider.DEEPSEEK, LlmProvider.OPENAI -> {
                val endpoint = if (base.endsWith("/v1")) "$base/chat/completions" else "$base/v1/chat/completions"
                Request.Builder()
                    .url(endpoint)
                    .header("Authorization", "Bearer ${config.apiKey}")
                    .header("Accept", "text/event-stream")
                    .post(buildOpenAiPayload(config, messages, tools).toString().toRequestBody(jsonMediaType))
                    .build()
            }
            LlmProvider.ANTHROPIC -> {
                Request.Builder()
                    .url("$base/v1/messages")
                    .header("x-api-key", config.apiKey)
                    .header("anthropic-version", config.anthropicVersion)
                    .header("Accept", "text/event-stream")
                    .post(buildAnthropicPayload(config, messages, tools).toString().toRequestBody(jsonMediaType))
                    .build()
            }
            LlmProvider.GEMINI -> {
                Request.Builder()
                    .url("$base/v1beta/models/${config.model}:streamGenerateContent?alt=sse")
                    .header("x-goog-api-key", config.apiKey)
                    .header("Accept", "text/event-stream")
                    .post(buildGeminiPayload(messages, tools).toString().toRequestBody(jsonMediaType))
                    .build()
            }
        }
    }

    private fun buildOpenAiPayload(config: LlmConfig, messages: List<LlmMessage>, tools: List<ToolDefinition>): JsonObject =
        buildJsonObject {
            put("model", config.model)
            put("stream", true)
            put("max_tokens", config.maxTokens)
            put("messages", buildJsonArray {
                for (m in messages) {
                    add(buildJsonObject {
                        put("role", m.role.name.lowercase())
                        put("content", m.content)
                        if (m.role == ChatRole.ASSISTANT && !m.reasoningContent.isNullOrEmpty() && tools.isNotEmpty()) {
                            put("reasoning_content", m.reasoningContent)
                        }
                        if (m.role == ChatRole.ASSISTANT && m.toolCalls.isNotEmpty()) {
                            put("tool_calls", buildJsonArray {
                                m.toolCalls.forEach { tc ->
                                    add(buildJsonObject {
                                        put("id", tc.id)
                                        put("type", "function")
                                        put("function", buildJsonObject {
                                            put("name", tc.name)
                                            put("arguments", tc.argumentsJson.ifBlank { "{}" })
                                        })
                                    })
                                }
                            })
                        }
                        if (m.role == ChatRole.TOOL && m.toolCallId != null) {
                            put("tool_call_id", m.toolCallId)
                        }
                    })
                }
            })
            if (tools.isNotEmpty()) {
                put("tools", buildJsonArray {
                    tools.forEach { t ->
                        add(buildJsonObject {
                            put("type", "function")
                            put("function", buildJsonObject {
                                put("name", t.name)
                                put("description", t.description)
                                put("parameters", t.parametersSchema)
                            })
                        })
                    }
                })
            }
        }

    private fun buildAnthropicPayload(config: LlmConfig, messages: List<LlmMessage>, tools: List<ToolDefinition>): JsonObject =
        buildJsonObject {
            val systemText = messages.filter { it.role == ChatRole.SYSTEM }.joinToString("\n\n") { it.content }
            put("model", config.model)
            put("max_tokens", config.maxTokens)
            put("stream", true)
            if (systemText.isNotBlank()) put("system", systemText)
            put("messages", buildJsonArray {
                messages.filter { it.role != ChatRole.SYSTEM }.forEach { m ->
                    when (m.role) {
                        ChatRole.USER -> add(buildJsonObject {
                            put("role", "user")
                            put("content", m.content)
                        })
                        ChatRole.ASSISTANT -> add(buildJsonObject {
                            put("role", "assistant")
                            put("content", buildJsonArray {
                                if (m.content.isNotEmpty()) {
                                    add(buildJsonObject { put("type", "text"); put("text", m.content) })
                                }
                                m.toolCalls.forEach { tc ->
                                    add(buildJsonObject {
                                        put("type", "tool_use")
                                        put("id", tc.id)
                                        put("name", tc.name)
                                        put("input", runCatching { json.parseToJsonElement(tc.argumentsJson) }.getOrDefault(buildJsonObject {}))
                                    })
                                }
                            })
                        })
                        ChatRole.TOOL -> add(buildJsonObject {
                            put("role", "user")
                            put("content", buildJsonArray {
                                add(buildJsonObject {
                                    put("type", "tool_result")
                                    put("tool_use_id", m.toolCallId.orEmpty())
                                    put("content", m.content)
                                })
                            })
                        })
                        ChatRole.SYSTEM -> Unit
                    }
                }
            })
            if (tools.isNotEmpty()) {
                put("tools", buildJsonArray {
                    tools.forEach { t ->
                        add(buildJsonObject {
                            put("name", t.name)
                            put("description", t.description)
                            put("input_schema", t.parametersSchema)
                        })
                    }
                })
            }
        }

    private fun buildGeminiPayload(messages: List<LlmMessage>, tools: List<ToolDefinition>): JsonObject =
        buildJsonObject {
            val systemText = messages.filter { it.role == ChatRole.SYSTEM }.joinToString("\n\n") { it.content }
            if (systemText.isNotBlank()) {
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray { add(buildJsonObject { put("text", systemText) }) })
                })
            }
            put("contents", buildJsonArray {
                messages.filter { it.role != ChatRole.SYSTEM }.forEach { m ->
                    val geminiRole = if (m.role == ChatRole.ASSISTANT) "model" else "user"
                    add(buildJsonObject {
                        put("role", geminiRole)
                        put("parts", buildJsonArray {
                            if (m.role == ChatRole.TOOL) {
                                add(buildJsonObject {
                                    put("functionResponse", buildJsonObject {
                                        put("name", m.toolName.orEmpty())
                                        put("response", runCatching { json.parseToJsonElement(m.content) }.getOrDefault(
                                            buildJsonObject { put("result", m.content) }
                                        ))
                                    })
                                })
                            } else {
                                if (m.content.isNotEmpty()) add(buildJsonObject { put("text", m.content) })
                                m.toolCalls.forEach { tc ->
                                    add(buildJsonObject {
                                        put("functionCall", buildJsonObject {
                                            put("name", tc.name)
                                            put("args", runCatching { json.parseToJsonElement(tc.argumentsJson) }.getOrDefault(buildJsonObject {}))
                                        })
                                    })
                                }
                            }
                        })
                    })
                }
            })
            if (tools.isNotEmpty()) {
                put("tools", buildJsonArray {
                    add(buildJsonObject {
                        put("functionDeclarations", buildJsonArray {
                            tools.forEach { t ->
                                add(buildJsonObject {
                                    put("name", t.name)
                                    put("description", t.description)
                                    put("parameters", t.parametersSchema)
                                })
                            }
                        })
                    })
                })
            }
        }

    private fun parseOpenAiChunk(
        data: String,
        textBuf: StringBuilder,
        reasoningBuf: StringBuilder,
        toolAcc: MutableMap<Int, MutableToolCallAcc>,
        onFinishReason: (String?) -> Unit
    ): List<StreamEvent> {
        val out = mutableListOf<StreamEvent>()
        val root = json.parseToJsonElement(data).jsonObject
        val choices = root["choices"]?.jsonArray ?: return out
        if (choices.isEmpty()) return out
        val choice = choices[0].jsonObject
        choice["finish_reason"]?.jsonPrimitive?.contentOrNull?.let(onFinishReason)
        val delta = choice["delta"]?.jsonObject ?: return out
        delta["reasoning_content"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let {
            reasoningBuf.append(it)
            out += StreamEvent.ReasoningDelta(it)
        }
        delta["content"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let {
            textBuf.append(it)
            out += StreamEvent.TextDelta(it)
        }
        delta["tool_calls"]?.jsonArray?.forEach { elem ->
            val tc = elem.jsonObject
            val idx = tc["index"]?.jsonPrimitive?.intOrNull ?: 0
            val acc = toolAcc.getOrPut(idx) { MutableToolCallAcc() }
            tc["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { acc.id = it }
            val fn = tc["function"]?.jsonObject
            fn?.get("name")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { acc.name = it }
            fn?.get("arguments")?.jsonPrimitive?.contentOrNull?.let { acc.args.append(it) }
        }
        return out
    }

    private fun parseAnthropicEvent(
        eventName: String,
        data: String,
        textBuf: StringBuilder,
        reasoningBuf: StringBuilder,
        signatureBuf: StringBuilder,
        toolAcc: MutableMap<Int, MutableToolCallAcc>,
        onEmit: (StreamEvent) -> Unit,
        onFinishReason: (String?) -> Unit,
        onError: (AppError) -> Unit
    ): Boolean {
        val root = json.parseToJsonElement(data).jsonObject
        when (eventName) {
            "content_block_start" -> {
                val idx = root["index"]?.jsonPrimitive?.intOrNull ?: 0
                val block = root["content_block"]?.jsonObject ?: return false
                if (block["type"]?.jsonPrimitive?.contentOrNull == "tool_use") {
                    val acc = toolAcc.getOrPut(idx) { MutableToolCallAcc() }
                    acc.id = block["id"]?.jsonPrimitive?.contentOrNull ?: UUID.randomUUID().toString()
                    acc.name = block["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                }
            }
            "content_block_delta" -> {
                val idx = root["index"]?.jsonPrimitive?.intOrNull ?: 0
                val delta = root["delta"]?.jsonObject ?: return false
                when (delta["type"]?.jsonPrimitive?.contentOrNull) {
                    "text_delta" -> delta["text"]?.jsonPrimitive?.contentOrNull?.let {
                        textBuf.append(it); onEmit(StreamEvent.TextDelta(it))
                    }
                    "thinking_delta" -> delta["thinking"]?.jsonPrimitive?.contentOrNull?.let {
                        reasoningBuf.append(it); onEmit(StreamEvent.ReasoningDelta(it))
                    }
                    "signature_delta" -> delta["signature"]?.jsonPrimitive?.contentOrNull?.let {
                        signatureBuf.append(it)
                    }
                    "input_json_delta" -> delta["partial_json"]?.jsonPrimitive?.contentOrNull?.let {
                        toolAcc.getOrPut(idx) { MutableToolCallAcc() }.args.append(it)
                    }
                }
            }
            "message_delta" -> {
                val delta = root["delta"]?.jsonObject
                delta?.get("stop_reason")?.jsonPrimitive?.contentOrNull?.let(onFinishReason)
            }
            "message_stop" -> return true
            "error" -> {
                val errObj = root["error"]?.jsonObject
                onError(AppError.Protocol(errObj?.get("message")?.jsonPrimitive?.contentOrNull ?: "Claude 流式错误", data))
            }
        }
        return false
    }

    private fun parseGeminiChunk(
        data: String,
        textBuf: StringBuilder,
        reasoningBuf: StringBuilder,
        geminiCalls: MutableList<ToolCall>,
        onFinishReason: (String?) -> Unit
    ): List<StreamEvent> {
        val out = mutableListOf<StreamEvent>()
        val root = json.parseToJsonElement(data).jsonObject
        val candidates = root["candidates"]?.jsonArray ?: return out
        if (candidates.isEmpty()) return out
        val c0 = candidates[0].jsonObject
        c0["finishReason"]?.jsonPrimitive?.contentOrNull?.let(onFinishReason)
        val parts = c0["content"]?.jsonObject?.get("parts")?.jsonArray ?: return out
        for (pElem in parts) {
            val part = pElem.jsonObject
            part["text"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let {
                if (part["thought"]?.jsonPrimitive?.contentOrNull == "true") {
                    reasoningBuf.append(it)
                    out += StreamEvent.ReasoningDelta(it)
                } else {
                    textBuf.append(it)
                    out += StreamEvent.TextDelta(it)
                }
            }
            part["functionCall"]?.jsonObject?.let { fc ->
                val name = fc["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val args = fc["args"]?.toString() ?: "{}"
                if (name.isNotBlank()) {
                    geminiCalls += ToolCall(UUID.randomUUID().toString(), name, args)
                }
            }
        }
        return out
    }

    private class MutableToolCallAcc {
        var id: String = UUID.randomUUID().toString()
        var name: String = ""
        val args: StringBuilder = StringBuilder()
        fun toToolCall(): ToolCall = ToolCall(id = id, name = name, argumentsJson = args.toString().ifBlank { "{}" })
    }
}
