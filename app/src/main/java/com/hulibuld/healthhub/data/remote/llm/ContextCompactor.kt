package com.hulibuld.healthhub.data.remote.llm

import com.hulibuld.healthhub.core.result.AppResult
import com.hulibuld.healthhub.data.local.ChatDao
import com.hulibuld.healthhub.data.local.ChatMessageEntity
import com.hulibuld.healthhub.data.local.ChatSummaryEntity

class ContextCompactor(
    private val chatDao: ChatDao,
    private val llmClient: LlmClient
) {
    companion object {
        const val KEEP_RECENT_COUNT = 8
        const val COMPACT_THRESHOLD_MSGS = 12
        const val COMPACT_THRESHOLD_CHARS = 8000
    }

    suspend fun prepareContext(
        sessionId: String,
        config: LlmConfig,
        systemPrompt: String,
        forceCompact: Boolean = false
    ): List<LlmMessage> {
        val allMsgs = chatDao.getMessages(sessionId).filter { it.role == "user" || it.role == "assistant" }
        var summary = chatDao.getSummary(sessionId)
        val compactedUpTo = summary?.compactedUpToEpochMs ?: 0L

        val uncompacted = allMsgs.filter { it.createdAtEpochMs > compactedUpTo }
        val uncompactedChars = uncompacted.sumOf { it.content.length }

        val shouldCompact = uncompacted.size > KEEP_RECENT_COUNT && (
            forceCompact ||
                uncompacted.size > COMPACT_THRESHOLD_MSGS ||
                uncompactedChars > COMPACT_THRESHOLD_CHARS
            )

        if (shouldCompact && config.apiKey.isNotBlank()) {
            val toCompact = uncompacted.dropLast(KEEP_RECENT_COUNT)
            val newSummary = compactBlock(config, summary?.rollingSummary.orEmpty(), toCompact)
            if (newSummary.isNotBlank()) {
                val updated = ChatSummaryEntity(
                    sessionId = sessionId,
                    rollingSummary = newSummary,
                    compactedUpToEpochMs = toCompact.last().createdAtEpochMs,
                    compactedCount = (summary?.compactedCount ?: 0) + toCompact.size,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
                chatDao.upsertSummary(updated)
                summary = updated
            }
        }

        val finalPrompt = buildString {
            append(systemPrompt)
            val s = summary?.rollingSummary.orEmpty()
            if (s.isNotBlank()) {
                append("\n\n【历史对话压缩记忆（DSH分层摘要）】\n")
                append(s)
            }
        }

        val recentSlice = allMsgs.filter { it.createdAtEpochMs > (summary?.compactedUpToEpochMs ?: 0L) }
            .takeLast(KEEP_RECENT_COUNT)

        return buildList {
            add(LlmMessage(role = ChatRole.SYSTEM, content = finalPrompt))
            for (m in recentSlice) {
                add(
                    LlmMessage(
                        id = m.id,
                        role = if (m.role == "user") ChatRole.USER else ChatRole.ASSISTANT,
                        content = m.content,
                        reasoningContent = m.reasoningContent
                    )
                )
            }
        }
    }

    private suspend fun compactBlock(
        config: LlmConfig,
        existingSummary: String,
        messages: List<ChatMessageEntity>
    ): String {
        val transcript = messages.joinToString("\n") {
            val tag = if (it.role == "user") "用户" else "教练"
            "$tag: ${it.content.take(400)}"
        }
        val prompt = buildString {
            if (existingSummary.isNotBlank()) {
                append("已有摘要：\n$existingSummary\n\n")
            }
            append("新增对话：\n$transcript")
        }
        val sys = "你是会话上下文压缩器。请把对话压缩为不超过180字的中文结构化要点，严格保留：1)用户事实与健康背景 2)明确偏好 3)进行中的计划 4)待办事项。只输出要点，不要客套。"
        return when (val res = llmClient.quickComplete(config, sys, prompt, maxTokens = 320)) {
            is AppResult.Success -> res.data.trim().ifBlank { existingSummary }
            is AppResult.Failure -> existingSummary
        }
    }
}
