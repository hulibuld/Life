package com.kangshu.healthhub

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class ChatMsg(val role: String, val text: String)

/**
 * 对话核心：带工具调用（function calling）的三协议实现。
 * 模型可主动调用 Tools 里的只读工具读真实数据，再基于结果作答。
 */
object ChatApi {

    fun systemPrompt(): String =
        "你是 Life 的私人健康与日程教练。用简体中文、口语、简短直接。" +
            "在回答任何涉及用户身体状态、睡眠、步数、压力、训练安排、学习/专注投入的问题前，" +
            "必须先调用提供的工具读取真实数据，再基于真实数字回答，绝不能凭空编造数字。" +
            "如果没有数据，就直说本机没有，并建议用户在「我 → 小米数据同步」同步。" +
            "回答尽量给可执行的一两步建议，不要长篇大论。" +
            "另外：不要调用工具之外的任何外部系统，也不要输出工具参数的原始 JSON。"

    private fun openAiTools(): JSONArray = JSONArray().also { arr -> Tools.specs().forEach { arr.put(it) } }

    private fun anthropicTools(): JSONArray = JSONArray().also { arr ->
        Tools.specs().forEach { s ->
            arr.put(
                JSONObject().put("name", s.getString("name"))
                    .put("description", s.getString("description"))
                    .put("input_schema", s.getJSONObject("parameters"))
            )
        }
    }

    private fun geminiDecls(): JSONArray = JSONArray().also { arr ->
        Tools.specs().forEach { s ->
            arr.put(
                JSONObject().put("name", s.getString("name"))
                    .put("description", s.getString("description"))
                    .put("parameters", s.getJSONObject("parameters"))
            )
        }
    }

    /**
     * @param history 仅含真实往返（user/ai），不含首屏欢迎语。
     * @param onTool 每命中一个工具回调一次工具名，用于界面提示。
     */
    fun sendWithTools(prefs: Prefs, ctx: Context, history: List<ChatMsg>, onTool: (String) -> Unit): String {
        val key = prefs.apiKey
        if (key.isBlank()) throw IllegalStateException("NO_KEY")
        return when (prefs.provider) {
            "anthropic" -> anthropic(prefs, ctx, history, onTool)
            "gemini" -> gemini(prefs, ctx, history, onTool)
            else -> openai(prefs, ctx, history, onTool)
        }
    }

    // ---------------- OpenAI 兼容 ----------------
    private fun openai(prefs: Prefs, ctx: Context, history: List<ChatMsg>, onTool: (String) -> Unit): String {
        val base = prefs.baseUrl.ifBlank { "https://api.openai.com/v1" }.trimEnd('/')
        val model = prefs.model.ifBlank { "gpt-4o-mini" }
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", systemPrompt()))
        history.forEach { messages.put(JSONObject().put("role", if (it.role == "me") "user" else "assistant").put("content", it.text)) }

        repeat(5) {
            val body = JSONObject().put("model", model).put("temperature", 0.6)
                .put("messages", messages).put("tools", openAiTools())
            val (code, txt) = Net.postJson(base + "/chat/completions", mapOf("Authorization" to "Bearer ${prefs.apiKey}"), body.toString())
            if (code !in 200..299) throw Exception("HTTP $code")
            val msg = JSONObject(txt).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                ?: throw Exception("空回复")
            val calls = msg.optJSONArray("tool_calls")
            if (calls != null && calls.length() > 0) {
                messages.put(
                    JSONObject().put("role", "assistant")
                        .put("content", msg.optString("content", ""))
                        .put("tool_calls", calls)
                )
                for (i in 0 until calls.length()) {
                    val call = calls.getJSONObject(i)
                    val fn = call.getJSONObject("function")
                    val name = fn.getString("name")
                    val args = try { JSONObject(fn.optString("arguments", "{}")) } catch (e: Exception) { JSONObject() }
                    onTool(name)
                    val result = Tools.run(ctx, prefs, name, args)
                    messages.put(
                        JSONObject().put("role", "tool")
                            .put("tool_call_id", call.optString("id", ""))
                            .put("content", result)
                    )
                }
            } else {
                return msg.optString("content", "空回复")
            }
        }
        return "（这轮读取太多次了，先停一下，换个问法试试）"
    }

    // ---------------- Anthropic ----------------
    private fun anthropic(prefs: Prefs, ctx: Context, history: List<ChatMsg>, onTool: (String) -> Unit): String {
        val base = prefs.baseUrl.ifBlank { "https://api.anthropic.com" }.trimEnd('/')
        val model = prefs.model.ifBlank { "claude-3-5-sonnet-latest" }
        val messages = JSONArray()
        history.forEach { messages.put(JSONObject().put("role", if (it.role == "me") "user" else "assistant").put("content", it.text)) }
        if (messages.length() == 0) messages.put(JSONObject().put("role", "user").put("content", "你好"))

        repeat(5) {
            val body = JSONObject().put("model", model).put("max_tokens", 1024)
                .put("system", systemPrompt()).put("messages", messages).put("tools", anthropicTools())
            val (code, txt) = Net.postJson(
                base + "/v1/messages",
                mapOf("x-api-key" to prefs.apiKey, "anthropic-version" to "2023-06-01"),
                body.toString()
            )
            if (code !in 200..299) throw Exception("HTTP $code")
            val content = JSONObject(txt).optJSONArray("content") ?: throw Exception("空回复")
            val assistantParts = JSONArray()
            val toolUses = ArrayList<JSONObject>()
            var textOut = StringBuilder()
            for (i in 0 until content.length()) {
                val part = content.getJSONObject(i)
                assistantParts.put(part)
                when (part.optString("type")) {
                    "text" -> textOut.append(part.optString("text"))
                    "tool_use" -> toolUses.add(part)
                }
            }
            messages.put(JSONObject().put("role", "assistant").put("content", assistantParts))
            if (toolUses.isNotEmpty()) {
                val results = JSONArray()
                for (tu in toolUses) {
                    val name = tu.getString("name")
                    val args = tu.optJSONObject("input") ?: JSONObject()
                    onTool(name)
                    val result = Tools.run(ctx, prefs, name, args)
                    results.put(
                        JSONObject().put("type", "tool_result")
                            .put("tool_use_id", tu.optString("id", ""))
                            .put("content", result)
                    )
                }
                messages.put(JSONObject().put("role", "user").put("content", results))
            } else {
                return textOut.toString().ifBlank { "空回复" }
            }
        }
        return "（这轮读取太多次了，先停一下，换个问法试试）"
    }

    // ---------------- 轻量一次性补全（给事件生成用，压 token） ----------------
    fun quick(prefs: Prefs, sys: String, user: String, maxTokens: Int): String = when (prefs.provider) {
        "anthropic" -> {
            val base = prefs.baseUrl.ifBlank { "https://api.anthropic.com" }.trimEnd('/')
            val model = prefs.model.ifBlank { "claude-3-5-haiku-latest" }
            val body = JSONObject().put("model", model).put("max_tokens", maxTokens).put("system", sys)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", user)))
            val (c, t) = Net.postJson(base + "/v1/messages", mapOf("x-api-key" to prefs.apiKey, "anthropic-version" to "2023-06-01"), body.toString())
            if (c !in 200..299) throw Exception("HTTP $c")
            JSONObject(t).optJSONArray("content")?.optJSONObject(0)?.optString("text") ?: ""
        }
        "gemini" -> {
            val base = prefs.baseUrl.ifBlank { "https://generativelanguage.googleapis.com" }.trimEnd('/')
            val model = prefs.model.ifBlank { "gemini-2.0-flash" }
            val url = base + "/v1beta/models/" + model + ":generateContent?key=" + prefs.apiKey
            val body = JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
                .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", user)))))
            val (c, t) = Net.postJson(url, emptyMap(), body.toString())
            if (c !in 200..299) throw Exception("HTTP $c")
            JSONObject(t).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")
                ?.optJSONArray("parts")?.optJSONObject(0)?.optString("text") ?: ""
        }
        else -> {
            val base = prefs.baseUrl.ifBlank { "https://api.openai.com/v1" }.trimEnd('/')
            val model = prefs.model.ifBlank { "gpt-4o-mini" }
            val body = JSONObject().put("model", model).put("temperature", 0.7).put("max_tokens", maxTokens)
                .put("messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", sys))
                    .put(JSONObject().put("role", "user").put("content", user)))
            val (c, t) = Net.postJson(base + "/chat/completions", mapOf("Authorization" to "Bearer ${prefs.apiKey}"), body.toString())
            if (c !in 200..299) throw Exception("HTTP $c")
            JSONObject(t).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content") ?: ""
        }
    }

    private fun gemini(prefs: Prefs, ctx: Context, history: List<ChatMsg>, onTool: (String) -> Unit): String {
        val base = prefs.baseUrl.ifBlank { "https://generativelanguage.googleapis.com" }.trimEnd('/')
        val model = prefs.model.ifBlank { "gemini-2.0-flash" }
        val url = base + "/v1beta/models/" + model + ":generateContent?key=" + prefs.apiKey
        val contents = JSONArray()
        history.forEach { m ->
            contents.put(
                JSONObject().put("role", if (m.role == "me") "user" else "model")
                    .put("parts", JSONArray().put(JSONObject().put("text", m.text)))
            )
        }
        if (contents.length() == 0) contents.put(
            JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", "你好")))
        )

        repeat(5) {
            val body = JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt()))))
                .put("contents", contents)
                .put("tools", JSONArray().put(JSONObject().put("functionDeclarations", geminiDecls())))
            val (code, txt) = Net.postJson(url, emptyMap(), body.toString())
            if (code !in 200..299) throw Exception("HTTP $code")
            val content = JSONObject(txt).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")
                ?: throw Exception("空回复")
            val parts = content.optJSONArray("parts") ?: JSONArray()
            contents.put(JSONObject().put("role", "model").put("parts", parts))
            val calls = ArrayList<JSONObject>()
            val textOut = StringBuilder()
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                if (p.has("functionCall")) calls.add(p.getJSONObject("functionCall"))
                else if (p.has("text")) textOut.append(p.optString("text"))
            }
            if (calls.isNotEmpty()) {
                val respParts = JSONArray()
                for (c in calls) {
                    val name = c.getString("name")
                    val args = c.optJSONObject("args") ?: JSONObject()
                    onTool(name)
                    val result = Tools.run(ctx, prefs, name, args)
                    respParts.put(
                        JSONObject().put("functionResponse", JSONObject().put("name", name).put("response", JSONObject().put("result", result)))
                    )
                }
                contents.put(JSONObject().put("role", "user").put("parts", respParts))
            } else {
                return textOut.toString().ifBlank { "空回复" }
            }
        }
        return "（这轮读取太多次了，先停一下，换个问法试试）"
    }
}

@Composable
fun ChatScreen(prefs: Prefs) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val msgs = remember {
        mutableStateListOf(
            ChatMsg("ai", "我是 Life 的 AI 教练，可以直接读你的睡眠、步数、压力和专注时长再回答。试试问我「我这周状态怎么样」「今天适合练什么」「帮我按最近作息排明天」。没配 Key 的话去「我 → AI 模型」填一下。")
        )
    }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    fun send() {
        val txt = input.trim(); if (txt.isEmpty() || busy) return
        msgs.add(ChatMsg("me", txt)); input = ""; busy = true
        scope.launch {
            val history = msgs.drop(1).filter { it.role == "me" || it.role == "ai" }
            val used = LinkedHashSet<String>()
            val reply = try {
                if (prefs.apiKey.isBlank())
                    "还没配置 API Key。到「我 → AI 模型」填你自己的 Key（OpenAI 兼容 / Claude / Gemini）就能对话了。"
                else withContext(Dispatchers.IO) { ChatApi.sendWithTools(prefs, ctx, history) { used.add(it) } }
            } catch (e: Exception) {
                if (e is IllegalStateException && e.message == "NO_KEY") "先配置 API Key 再聊。"
                else "出错了：" + (e.message ?: "网络或密钥问题")
            }
            if (used.isNotEmpty()) {
                msgs.add(ChatMsg("tool", "已读取：" + used.map { Tools.label(it) }.distinct().joinToString("、")))
            }
            msgs.add(ChatMsg("ai", reply))
            prefs.chatDigest = (txt.take(48) + " → " + reply.take(48)).take(110)
            busy = false
            listState.animateScrollToItem(msgs.size - 1)
        }
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(msgs) { m ->
                if (m.role == "tool") {
                    Text(m.text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontStyle = FontStyle.Italic, modifier = Modifier.padding(start = 6.dp, top = 2.dp))
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.role == "me") Arrangement.End else Arrangement.Start) {
                        Text(m.text, modifier = Modifier.widthIn(max = 300.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (m.role == "me") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                            color = if (m.role == "me") Color.White else MaterialTheme.colorScheme.onSurface, fontSize = 15.sp)
                    }
                }
            }
            if (busy) item {
                Text("读取数据并思考中…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(input, { input = it }, Modifier.weight(1f), singleLine = true,
                placeholder = { Text("和教练说点什么…") }, shape = RoundedCornerShape(20.dp))
            Spacer(Modifier.width(8.dp))
            Button(onClick = { send() }, enabled = !busy, shape = RoundedCornerShape(20.dp)) { Text("发送") }
        }
    }
}
