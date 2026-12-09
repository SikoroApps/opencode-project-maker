package com.sikoro.opencodeprojectmaker.data.fallback

enum class FailureKind {
    RATE_LIMIT,
    TIMEOUT,
    SERVER_ERROR,
    MODEL_UNAVAILABLE,
    AUTH,
    UNKNOWN
}

class ErrorClassifier {

    fun classify(httpCode: Int?, message: String?): FailureKind {
        val text = (message ?: "").lowercase()
        if (httpCode == 429) return FailureKind.RATE_LIMIT
        if (text.contains("rate limit") || text.contains("rate_limit") ||
            text.contains("too many requests") || text.contains("quota exceeded")
        ) return FailureKind.RATE_LIMIT
        if (httpCode == 401 || httpCode == 403) return FailureKind.AUTH
        if (text.contains("invalid api key") || text.contains("invalid_api_key") ||
            text.contains("unauthorized") || text.contains("authentication") ||
            text.contains("permission denied for provider")
        ) return FailureKind.AUTH
        if (text.contains("timed out") || text.contains("timeout") ||
            text.contains("connection reset") || text.contains("connection aborted") ||
            text.contains("econnreset")
        ) return FailureKind.TIMEOUT
        if (httpCode in 500..599) {
            return if (httpCode == 503 || text.contains("overloaded") || text.contains("capacity")) {
                FailureKind.RATE_LIMIT
            } else {
                FailureKind.SERVER_ERROR
            }
        }
        if (httpCode == 404 || text.contains("model not found") ||
            text.contains("no such model") || text.contains("model does not exist") ||
            text.contains("not available") || text.contains("unavailable")
        ) return FailureKind.MODEL_UNAVAILABLE
        return FailureKind.UNKNOWN
    }

    fun classifyException(error: Throwable): FailureKind {
        val message = error.message ?: ""
        val code = Regex("(?:error|status)\\s*(\\d{3})").find(message.lowercase())
            ?.groupValues?.get(1)?.toIntOrNull()
            ?: Regex("\\b(4\\d\\d|5\\d\\d)\\b").find(message.lowercase())
                ?.groupValues?.get(0)?.toIntOrNull()
        return classify(code, message)
    }
}
