package com.hulibuld.healthhub.ui.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.hulibuld.healthhub.core.ui.theme.LocalLifeColors
import com.hulibuld.healthhub.data.local.ChatMessageEntity
import com.hulibuld.healthhub.data.remote.llm.LlmConfig
import com.hulibuld.healthhub.data.remote.llm.StreamEvent
import com.hulibuld.healthhub.data.repository.ChatRepository
import com.hulibuld.healthhub.di.AppContainer
import com.hulibuld.healthhub.domain.tools.CoachProposal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class StreamingDraft(
    val active: Boolean = false,
    val reasoning: String = "",
    val content: String = "",
    val toolsUsed: List<String> = emptyList(),
    val errorBanner: String? = null
)

class CoachViewModel(private val container: AppContainer) : ViewModel() {
    val messages = container.chatRepository.observeMessages(ChatRepository.DEFAULT_SESSION)
    val summary = container.chatRepository.observeSummary(ChatRepository.DEFAULT_SESSION)
    val enabledPlugins = container.pluginRepository.observeEnabledManifests()

    private val _draft = MutableStateFlow(StreamingDraft())
    val draft: StateFlow<StreamingDraft> = _draft.asStateFlow()

    private var activeJob: Job? = null

    fun send(rawText: String) {
        val text = rawText.trim()
        if (text.isBlank() || _draft.value.active) return

        activeJob = viewModelScope.launch(Dispatchers.IO) {
            val settings = container.settingsDataStore.current()
            val provider = settings.activeProvider
            val apiKey = container.secureVault.getLlmApiKey(provider)

            container.chatRepository.saveMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sessionId = ChatRepository.DEFAULT_SESSION,
                    role = "user",
                    content = text
                )
            )

            if (apiKey.isBlank()) {
                container.chatRepository.saveMessage(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        sessionId = ChatRepository.DEFAULT_SESSION,
                        role = "assistant",
                        content = "尚未配置 ${provider.label} 的 API Key。请前往「设置 → AI 模型」填入你自己的密钥（将通过 Android Keystore 加密存储于本机）。",
                        modelName = "系统提示"
                    )
                )
                return@launch
            }

            val config = LlmConfig(
                provider = provider,
                baseUrl = settings.baseUrlFor(provider),
                apiKey = apiKey,
                model = settings.modelFor(provider),
                enableThinking = settings.enableThinking
            )

            _draft.value = StreamingDraft(active = true)

            val skillAppends = container.database.pluginDao().getEnabledPlugins()
                .mapNotNull { com.hulibuld.healthhub.domain.plugin.PluginEngine.parseManifest(container.json, it.manifestJson).getOrNull() }
                .flatMap { it.coachSkills }
                .joinToString("\n") { it.promptAppend }

            val sysPrompt = buildString {
                append("你是 Life 个人健康与效率副驾驶。回答任何涉及健康/习惯/专注的问题前，必须先调用工具读取用户真实数据，严禁编造任何数字。")
                append("当给出具体的待办或习惯调整建议时，优先调用 propose_task / propose_habit 生成可一键采纳的审批卡。")
                if (skillAppends.isNotBlank()) append("\n\n【已启用插件技能】\n$skillAppends")
            }

            val contextMsgs = container.contextCompactor.prepareContext(
                sessionId = ChatRepository.DEFAULT_SESSION,
                config = config,
                systemPrompt = sysPrompt
            )

            val proposals = mutableListOf<CoachProposal>()
            val toolsUsed = linkedSetOf<String>()
            val rBuf = StringBuilder()
            val tBuf = StringBuilder()
            var finalError: String? = null

            container.llmClient.streamWithTools(
                config = config,
                initialMessages = contextMsgs,
                tools = container.coachTools.definitions,
                executeTool = { call ->
                    container.coachTools.execute(call) { p -> proposals += p }
                }
            ).collect { ev ->
                when (ev) {
                    is StreamEvent.ReasoningDelta -> {
                        rBuf.append(ev.text)
                        _draft.value = _draft.value.copy(reasoning = rBuf.toString())
                    }
                    is StreamEvent.TextDelta -> {
                        tBuf.append(ev.text)
                        _draft.value = _draft.value.copy(content = tBuf.toString())
                    }
                    is StreamEvent.ToolCallExecuting -> {
                        toolsUsed += container.coachTools.labelOf(ev.call.name)
                        _draft.value = _draft.value.copy(toolsUsed = toolsUsed.toList())
                    }
                    is StreamEvent.ToolCallCompleted -> Unit
                    is StreamEvent.TurnComplete -> Unit
                    is StreamEvent.Failed -> finalError = ev.error.userMessage
                }
            }

            val finalText = tBuf.toString().ifBlank { finalError ?: "（空回复）" }
            val firstProposal = proposals.firstOrNull()
            container.chatRepository.saveMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sessionId = ChatRepository.DEFAULT_SESSION,
                    role = "assistant",
                    content = finalText,
                    reasoningContent = rBuf.toString().ifBlank { null },
                    toolMetaJson = toolsUsed.takeIf { it.isNotEmpty() }?.joinToString("、"),
                    proposalJson = firstProposal?.let { container.coachTools.encodeProposal(it) },
                    proposalStatus = if (firstProposal != null) "pending" else null,
                    modelName = "${provider.label} · ${config.model}"
                )
            )
            _draft.value = StreamingDraft(active = false, errorBanner = finalError)
        }
    }

    fun stopGeneration() {
        activeJob?.cancel()
        val cur = _draft.value
        if (cur.active && cur.content.isNotBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                container.chatRepository.saveMessage(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        sessionId = ChatRepository.DEFAULT_SESSION,
                        role = "assistant",
                        content = cur.content + "\n\n（已手动停止）",
                        reasoningContent = cur.reasoning.ifBlank { null }
                    )
                )
            }
        }
        _draft.value = StreamingDraft(active = false)
    }

    fun acceptProposal(msgId: String, proposal: CoachProposal) {
        viewModelScope.launch(Dispatchers.IO) {
            container.coachTools.applyProposal(proposal)
            container.chatRepository.updateProposalStatus(msgId, "accepted")
        }
    }

    fun rejectProposal(msgId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            container.chatRepository.updateProposalStatus(msgId, "rejected")
        }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            container.chatRepository.clearSession(ChatRepository.DEFAULT_SESSION)
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = CoachViewModel(container) as T
        }
    }
}

@Composable
fun CoachScreen(
    container: AppContainer,
    vm: CoachViewModel
) {
    val sem = LocalLifeColors.current
    val messages by vm.messages.collectAsStateWithLifecycle(emptyList())
    val summary by vm.summary.collectAsStateWithLifecycle(null)
    val draft by vm.draft.collectAsStateWithLifecycle()
    val plugins by vm.enabledPlugins.collectAsStateWithLifecycle(emptyList())
    val settings by container.settingsDataStore.settingsFlow.collectAsStateWithLifecycle(
        com.hulibuld.healthhub.data.local.UserSettings()
    )

    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val timeFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    LaunchedEffect(messages.size, draft.content.length) {
        if (messages.isNotEmpty() || draft.active) {
            listState.animateScrollToItem((messages.size + if (draft.active) 1 else 0).coerceAtLeast(0))
        }
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()
    ) {
        // Header
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("AI 副驾驶", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    "${settings.activeProvider.label} · ${settings.modelFor(settings.activeProvider)}" +
                        (summary?.let { " · 已压缩 ${it.compactedCount} 条" } ?: ""),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = { vm.clearHistory() }) { Text("清空", fontSize = 12.sp) }
        }

        // Quick prompts (default + installed plugin coachSkills)
        val quickPrompts = remember(plugins) {
            listOf(
                "复盘近7天状态" to "先读取我近7天的健康、微进步和专注数据，告诉我今天应该高负荷推进还是低电量恢复？",
                "生成今日待办提案" to "结合我最近的睡眠和未完成待办，帮我提出 1 条最关键的今日待办提案卡。"
            ) + plugins.flatMap { it.coachSkills }.map { it.label to it.quickPrompt }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(quickPrompts) { (label, prompt) ->
                AssistChip(onClick = { vm.send(prompt) }, label = { Text(label, fontSize = 11.sp) })
            }
        }

        // Messages list
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                var showMeta by remember { mutableStateOf(false) }
                var expandThinking by remember { mutableStateOf(false) }
                val isUser = msg.role == "user"

                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
                ) {
                    if (!isUser && !msg.toolMetaJson.isNullOrBlank()) {
                        Text(
                            "已读取：${msg.toolMetaJson}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    if (!isUser && !msg.reasoningContent.isNullOrBlank()) {
                        Text(
                            if (expandThinking) "▾ 收起思考过程" else "▸ 展开思考过程（${msg.reasoningContent.length} 字）",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { expandThinking = !expandThinking }.padding(bottom = 4.dp)
                        )
                        if (expandThinking) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.padding(bottom = 6.dp)
                            ) {
                                Text(
                                    msg.reasoningContent,
                                    modifier = Modifier.padding(10.dp),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Surface(
                        color = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.widthIn(max = 310.dp).clickable { showMeta = !showMeta }
                    ) {
                        Text(
                            text = msg.content,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            fontSize = 14.sp,
                            color = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (showMeta) {
                        Text(
                            timeFmt.format(Date(msg.createdAtEpochMs)) + (msg.modelName?.let { " · $it" } ?: ""),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }

                    // Native Actionable Proposal Card
                    val proposal = msg.proposalJson?.let { container.coachTools.decodeProposal(it) }
                    if (proposal != null) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedCard(
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(0.92f)
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("可执行提案 · ${proposal.title}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(proposal.detail, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                when (msg.proposalStatus) {
                                    "accepted" -> Text("已采纳并写入本地库", fontSize = 12.sp, color = sem.positive)
                                    "rejected" -> Text("已忽略", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilledTonalButton(onClick = { vm.acceptProposal(msg.id, proposal) }) {
                                            Text("采纳", fontSize = 12.sp)
                                        }
                                        TextButton(onClick = { vm.rejectProposal(msg.id) }) {
                                            Text("忽略", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (draft.active) {
                item(key = "streaming_draft") {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                        if (draft.toolsUsed.isNotEmpty()) {
                            Text("正在读取：${draft.toolsUsed.joinToString("、")}", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                        }
                        if (draft.reasoning.isNotBlank()) {
                            Text("思考中… (${draft.reasoning.length} 字)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.widthIn(max = 310.dp)
                        ) {
                            Text(
                                text = draft.content.ifBlank { "正在思考与连接模型…" },
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }
        }

        // Input Bar
        Surface(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 2.dp
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    maxLines = 4,
                    placeholder = { Text("和副驾驶聊聊状态、计划或习惯…", fontSize = 13.sp) }
                )
                Spacer(Modifier.width(8.dp))
                if (draft.active) {
                    FilledTonalButton(onClick = { vm.stopGeneration() }) { Text("停止", fontSize = 12.sp) }
                } else {
                    Button(
                        onClick = {
                            val toSend = input
                            input = ""
                            vm.send(toSend)
                        },
                        enabled = input.isNotBlank()
                    ) { Text("发送", fontSize = 12.sp) }
                }
            }
        }
    }
}
