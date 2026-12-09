package com.sikoro.opencodeprojectmaker.data.opencode

import java.net.URI

enum class ServerUrlKind {
    VALID_HTTPS,
    VALID_LOCAL_DEV_HTTP,
    BLOCKED_CLEARTEXT,
    INVALID
}

data class ServerUrlCheck(
    val kind: ServerUrlKind,
    val normalized: String? = null,
    val message: String? = null
) {
    val valid: Boolean
        get() = kind == ServerUrlKind.VALID_HTTPS || kind == ServerUrlKind.VALID_LOCAL_DEV_HTTP
}

object ServerUrlValidator {

    val CLEARTEXT_ALLOWED_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2", "10.0.3.2")

    const val HTTPS_HINT = "Use an HTTPS URL for your OpenCode server (for example https://opencode.example.com:4096). Cleartext HTTP is only permitted for emulator/loopback dev hosts such as http://10.0.2.2:4096."

    fun validate(rawUrl: String): ServerUrlCheck {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return ServerUrlCheck(
                ServerUrlKind.INVALID,
                message = "Enter your OpenCode server URL (for example https://opencode.example.com:4096)."
            )
        }
        val withScheme = if (!trimmed.contains("://")) "https://$trimmed" else trimmed
        val uri = runCatching { URI(withScheme) }.getOrElse {
            return ServerUrlCheck(ServerUrlKind.INVALID, message = "Not a valid URL: ${it.message?.take(160)}")
        }
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        if (scheme !in setOf("http", "https") || host.isNullOrBlank()) {
            return ServerUrlCheck(
                ServerUrlKind.INVALID,
                message = "The server URL must look like https://host:port (got \"${trimmed.take(80)}\")."
            )
        }
        val normalized = buildString {
            append(scheme).append("://").append(host)
            if (uri.port > 0) append(":").append(uri.port)
        }
        return when (scheme) {
            "https" -> ServerUrlCheck(ServerUrlKind.VALID_HTTPS, normalized = normalized)
            else -> {
                if (host in CLEARTEXT_ALLOWED_HOSTS) {
                    ServerUrlCheck(ServerUrlKind.VALID_LOCAL_DEV_HTTP, normalized = normalized)
                } else {
                    ServerUrlCheck(
                        ServerUrlKind.BLOCKED_CLEARTEXT,
                        message = "Cleartext HTTP to $host is blocked by the network security policy. $HTTPS_HINT"
                    )
                }
            }
        }
    }

    fun canUseCleartext(host: String): Boolean = host.lowercase() in CLEARTEXT_ALLOWED_HOSTS
}
