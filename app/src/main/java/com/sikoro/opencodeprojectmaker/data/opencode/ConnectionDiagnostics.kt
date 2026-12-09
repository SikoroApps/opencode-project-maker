package com.sikoro.opencodeprojectmaker.data.opencode

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

enum class ConnectionErrorKind {
    UNREACHABLE,
    BLOCKED_CLEARTEXT,
    TIMEOUT,
    AUTH,
    SERVER_ERROR,
    NOT_OPENCODE,
    INVALID_URL
}

data class ConnectionTestResult(
    val ok: Boolean,
    val url: String,
    val latencyMs: Long,
    val providerCount: Int = 0,
    val freeModelCount: Int = 0,
    val errorKind: ConnectionErrorKind? = null,
    val message: String
)

object ConnectionDiagnostics {

    fun describe(error: Throwable): ConnectionErrorKind {
        val message = (error.message ?: "").lowercase()
        if (message.contains("cleartext")) return ConnectionErrorKind.BLOCKED_CLEARTEXT
        if (error is SocketTimeoutException || message.contains("timed out") || message.contains("timeout")) {
            return ConnectionErrorKind.TIMEOUT
        }
        if (error is UnknownHostException || message.contains("unable to resolve host")) {
            return ConnectionErrorKind.UNREACHABLE
        }
        if (error is SSLException || message.contains("ssl") || message.contains("certificate")) {
            return ConnectionErrorKind.UNREACHABLE
        }
        if (error is ConnectException || message.contains("failed to connect") || message.contains("econnrefused")) {
            return ConnectionErrorKind.UNREACHABLE
        }
        if (error is OpenCodeException) {
            return when (error.httpCode) {
                401, 403 -> ConnectionErrorKind.AUTH
                404 -> ConnectionErrorKind.NOT_OPENCODE
                null -> ConnectionErrorKind.INVALID_URL
                else -> ConnectionErrorKind.SERVER_ERROR
            }
        }
        return ConnectionErrorKind.SERVER_ERROR
    }

    fun message(kind: ConnectionErrorKind, url: String, detail: String? = null): String {
        val detailSuffix = detail?.take(200)?.let { " ($it)" }.orEmpty()
        return when (kind) {
            ConnectionErrorKind.UNREACHABLE ->
                "Server unreachable at $url. Check the address and that the OpenCode server is running.$detailSuffix"
            ConnectionErrorKind.BLOCKED_CLEARTEXT ->
                "Cleartext HTTP to this host is blocked by the network security policy. $detailSuffix".trim() +
                    " " + ServerUrlValidator.HTTPS_HINT
            ConnectionErrorKind.TIMEOUT ->
                "Connection to $url timed out. The server may be slow or unreachable.$detailSuffix"
            ConnectionErrorKind.AUTH ->
                "The server rejected the stored API key. Update or clear the key and try again.$detailSuffix"
            ConnectionErrorKind.NOT_OPENCODE ->
                "$url answered but /config/providers was not found — this does not look like an OpenCode server.$detailSuffix"
            ConnectionErrorKind.SERVER_ERROR ->
                "OpenCode server error at $url.$detailSuffix"
            ConnectionErrorKind.INVALID_URL ->
                "The server URL is invalid.$detailSuffix"
        }
    }
}
