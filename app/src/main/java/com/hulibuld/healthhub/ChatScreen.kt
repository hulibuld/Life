package com.hulibuld.healthhub

import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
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
    fun sendWithTools(prefs: Prefs, ctx: Context, history: List<ChatMsg>, contextNote: String = "", onTool: (String) -> Unit): String {
        val key = prefs.apiKey
        if (key.isBlank()) throw IllegalStateException("NO_KEY")
        return when (prefs.provider) {
            "anthropic" -> anthropic(prefs, ctx, history, contextNote, onTool)
            "gemini" -> gemini(prefs, ctx, history, contextNote, onTool)
            else -> openai(prefs, ctx, history, contextNote, onTool)
        }
    }
    private fun sysWith(note: String): String = systemPrompt() + (if (note.isNotBlank()) "\n此前对话要点：$note" else "")

    // ---------------- OpenAI 兼容 ----------------
    private fun openai(prefs: Prefs, ctx: Context, history: List<ChatMsg>, note: String, onTool: (String) -> Unit): String {
        val base = prefs.baseUrl.ifBlank { "https://api.openai.com/v1" }.trimEnd('/')
        val model = prefs.model.ifBlank { "gpt-4o-mini" }
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", sysWith(note)))
        history.forEach { messages.put(JSONObject().put("role", if (it.role == "me") "user" else "assistant").put("content", it.text)) }

        repeat(5) {
            val temp = when (prefs.effort) { 0 -> 0.2; 2 -> 0.9; else -> 0.6 }
            val body = JSONObject().put("model", model).put("temperature", temp)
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
    private fun anthropic(prefs: Prefs, ctx: Context, history: List<ChatMsg>, note: String, onTool: (String) -> Unit): String {
        val base = prefs.baseUrl.ifBlank { "https://api.anthropic.com" }.trimEnd('/')
        val model = prefs.model.ifBlank { "claude-3-5-sonnet-latest" }
        val messages = JSONArray()
        history.forEach { messages.put(JSONObject().put("role", if (it.role == "me") "user" else "assistant").put("content", it.text)) }
        if (messages.length() == 0) messages.put(JSONObject().put("role", "user").put("content", "你好"))

        repeat(5) {
            val body = JSONObject().put("model", model).put("max_tokens", 1024)
                .put("system", sysWith(note)).put("messages", messages).put("tools", anthropicTools())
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

    private fun gemini(prefs: Prefs, ctx: Context, history: List<ChatMsg>, note: String, onTool: (String) -> Unit): String {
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
            val temp = when (prefs.effort) { 0 -> 0.2; 2 -> 0.9; else -> 0.6 }
            val body = JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sysWith(note)))))
                .put("generationConfig", JSONObject().put("temperature", temp))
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(prefs: Prefs) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val msgs = remember { mutableStateListOf(ChatMsg("ai", "你好，我是 " + prefs.coachName + "。可以直接读你的睡眠、步数、压力、专注再回答。想聊什么？")) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var showCoach by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf("") }
    var keepFrom by remember { mutableStateOf(1) }
    val listState = rememberLazyListState()
    val modelLabel = (mapOf("openai" to "OpenAI", "anthropic" to "Claude", "gemini" to "Gemini")[prefs.provider] ?: "OpenAI") +
        " · " + (prefs.model.ifBlank { prefs.defaultModel(prefs.provider) })

    suspend fun compressIfNeeded(force: Boolean) {
        val chatCount = msgs.count { it.role != "tool" }
        val threshold = if (force) 4 else 10
        if (chatCount <= threshold) return
        val to = (msgs.size - 4).coerceAtLeast(keepFrom)
        if (to <= keepFrom) return
        val block = msgs.subList(keepFrom, to).filter { it.role == "me" || it.role == "ai" }
            .joinToString("\n") { (if (it.role == "me") "我：" else "教练：") + it.text }
        if (block.isBlank()) return
        val ns = try {
            withContext(Dispatchers.IO) {
                ChatApi.quick(prefs, "把对话压成不超过100字的中文要点，保留用户偏好、事实与未完成事项，只输出要点。",
                    (if (summary.isNotBlank()) "已有摘要：" + summary + "\n" else "") + block, 160)
            }
        } catch (e: Exception) { summary }
        if (ns.isNotBlank()) { summary = ns; keepFrom = to }
    }

    fun send(text: String) {
        val txt = text.trim(); if (txt.isEmpty() || busy) return
        msgs.add(ChatMsg("me", txt)); input = ""; busy = true
        scope.launch {
            if (prefs.apiKey.isNotBlank()) compressIfNeeded(false)
            val from = keepFrom.coerceIn(1, msgs.size)
            val hist = msgs.subList(from, msgs.size).filter { it.role == "me" || it.role == "ai" }
            val note = if (summary.isNotBlank()) summary else ""
            val used = LinkedHashSet<String>()
            val reply = try {
                if (prefs.apiKey.isBlank()) "还没配置 API Key。到「设置 → AI 模型」填你自己的 Key 就能对话了。"
                else withContext(Dispatchers.IO) { ChatApi.sendWithTools(prefs, ctx, hist, note) { used.add(it) } }
            } catch (e: Exception) {
                if (e is IllegalStateException && e.message == "NO_KEY") "先配置 API Key 再聊。" else "出错了：" + (e.message ?: "网络或密钥问题")
            }
            if (used.isNotEmpty()) msgs.add(ChatMsg("tool", "已读取：" + used.map { Tools.label(it) }.distinct().joinToString("、")))
            msgs.add(ChatMsg("ai", reply))
            prefs.chatDigest = (txt.take(48) + " → " + reply.take(48)).take(110)
            busy = false
            listState.animateScrollToItem(msgs.size - 1)
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CoachAvatar(prefs.coachAvatar, prefs.coachName, 34.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(prefs.coachName.ifBlank { "Life 教练" }, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(modelLabel + (if (summary.isNotBlank()) " · 上下文已压缩" else ""), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { showCoach = true }) { Text("设置", fontSize = 13.sp) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState,
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            items(msgs) { m -> MessageItem(m) }
            if (busy) item { TypingBubble() }
            if (msgs.size <= 1 && !busy) item { ChatSuggestions { send(it) } }
        }
        Surface(Modifier.fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
            Row(Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(input, { input = it }, Modifier.weight(1f), maxLines = 4,
                    placeholder = { Text("和教练说点什么…", fontSize = 14.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedBorderColor = Color.Transparent, focusedBorderColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
                    shape = RoundedCornerShape(22.dp))
                Spacer(Modifier.width(4.dp))
                FilledIconButton(onClick = { send(input) }, enabled = !busy,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Filled.Send, "发送", Modifier.size(20.dp))
                }
            }
        }
    }

    if (showCoach) {
        CoachSettingsSheet(prefs, onDismiss = { showCoach = false },
            onSwitch = { scope.launch { if (prefs.apiKey.isNotBlank()) compressIfNeeded(true) } })
    }
}

@Composable
private fun MessageItem(m: ChatMsg) {
    when (m.role) {
        "tool" -> Text(m.text, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontStyle = FontStyle.Italic, modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        "me" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(color = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 6.dp, bottomStart = 18.dp, bottomEnd = 18.dp)) {
                Text(m.text, Modifier.widthIn(max = 280.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                    color = Color.White, fontSize = 15.sp)
            }
        }
        else -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Box(Modifier.size(30.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF1C1C1E), Color(0xFF6B6B70)))),
                contentAlignment = Alignment.Center) { Text("L", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.width(8.dp))
            Surface(color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp),
                shadowElevation = 1.dp) {
                Text(m.text, Modifier.widthIn(max = 280.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                    color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun TypingBubble() {
    val inf = rememberInfiniteTransition(label = "t")
    val a by inf.animateFloat(0.3f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "a")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(30.dp).clip(CircleShape)
            .background(Brush.linearGradient(listOf(Color(0xFF1C1C1E), Color(0xFF6B6B70)))),
            contentAlignment = Alignment.Center) { Text("L", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(8.dp))
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(18.dp), shadowElevation = 1.dp) {
            Text("● ● ●", Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = a), fontSize = 12.sp)
        }
    }
}

@Composable
private fun ChatSuggestions(onPick: (String) -> Unit) {
    val items = listOf("我这周状态怎么样", "今天适合练什么", "帮我按最近作息排明天")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { s ->
            Surface(onClick = { onPick(s) }, shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                Text(s, Modifier.padding(horizontal = 14.dp, vertical = 12.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
fun CoachAvatar(path: String, name: String, size: Dp) {
    val bmp = remember(path) { if (path.isNotBlank()) runCatching { BitmapFactory.decodeFile(path) }.getOrNull() else null }
    Box(Modifier.size(size).clip(CircleShape)
        .background(Brush.linearGradient(listOf(Color(0xFF1C1C1E), Color(0xFF6B6B70)))),
        contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
        else Text(name.take(1).ifBlank { "L" }, color = Color.White, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CoachSettingsSheet(prefs: Prefs, onDismiss: () -> Unit, onSwitch: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(prefs.coachName) }
    var sel by remember { mutableStateOf(prefs.provider) }
    var mdl by remember(sel) { mutableStateOf(prefs.modelOf(sel)) }
    var keyv by remember(sel) { mutableStateOf(prefs.keyOf(sel)) }
    var effort by remember { mutableIntStateOf(prefs.effort) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching {
            val f = File(ctx.filesDir, "coach_avatar.png")
            ctx.contentResolver.openInputStream(uri)?.use { ins -> f.outputStream().use { os -> ins.copyTo(os) } }
            prefs.coachAvatar = f.absolutePath
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("教练设置", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    CoachAvatar(prefs.coachAvatar, prefs.coachName, 56.dp)
                    Box(Modifier.align(Alignment.BottomEnd).size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                        .clickable { picker.launch("image/*") }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.PhotoCamera, null, Modifier.size(13.dp), tint = Color.White)
                    }
                }
                Spacer(Modifier.width(12.dp))
                OutlinedTextField(name, { name = it; prefs.coachName = it }, Modifier.weight(1f), singleLine = true, label = { Text("教练名称") }, shape = RoundedCornerShape(12.dp))
            }
            Text("服务商", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("openai" to "OpenAI", "anthropic" to "Claude", "gemini" to "Gemini").forEach { (k, l) ->
                    FilterChip(selected = sel == k, onClick = {
                        if (sel != k) { sel = k; prefs.provider = k; if (mdl.isNotBlank()) prefs.model = mdl; onSwitch() }
                    }, label = { Text(l, fontSize = 12.sp) })
                }
            }
            OutlinedTextField(mdl, { mdl = it; prefs.provider = sel; prefs.model = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("模型名") }, placeholder = { Text(prefs.defaultModel(sel)) }, shape = RoundedCornerShape(12.dp))
            OutlinedTextField(keyv, { keyv = it; prefs.provider = sel; prefs.apiKey = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("API Key（仅存本机）") }, shape = RoundedCornerShape(12.dp))
            Text("思考强度", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("低", "中", "高").forEachIndexed { i, l ->
                    FilterChip(selected = effort == i, onClick = { effort = i; prefs.effort = i }, label = { Text(l, fontSize = 12.sp) })
                }
            }
            Text("换服务商会自动压缩一次当前对话上下文，省 token。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
