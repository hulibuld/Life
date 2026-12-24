package com.hulibuld.healthhub.core.result

sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>
}

sealed interface AppError {
    val userMessage: String

    data class Http(val code: Int, val body: String, val provider: String) : AppError {
        override val userMessage: String
            get() = when (code) {
                401, 403 -> "$provider 鉴权失败（HTTP $code），请检查 API Key 或权限"
                429 -> "$provider 请求过于频繁或额度不足（HTTP 429）"
                else -> "$provider 请求失败（HTTP $code）：${body.take(120)}"
            }
    }

    data class Network(val detail: String, val cause: Throwable? = null) : AppError {
        override val userMessage: String get() = "网络连接异常：$detail"
    }

    data class AuthRequired(val detail: String) : AppError {
        override val userMessage: String get() = detail
    }

    data class Protocol(val detail: String, val raw: String? = null) : AppError {
        override val userMessage: String get() = "数据解析异常：$detail"
    }

    data class Cancelled(val detail: String = "已停止生成") : AppError {
        override val userMessage: String get() = detail
    }

    data class ToolExecution(val toolName: String, val detail: String) : AppError {
        override val userMessage: String get() = "工具 $toolName 执行失败：$detail"
    }
}
