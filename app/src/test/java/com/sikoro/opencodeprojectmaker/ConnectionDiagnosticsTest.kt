package com.sikoro.opencodeprojectmaker

import com.sikoro.opencodeprojectmaker.data.opencode.ConnectionDiagnostics
import com.sikoro.opencodeprojectmaker.data.opencode.ConnectionErrorKind
import com.sikoro.opencodeprojectmaker.data.opencode.OpenCodeException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class ConnectionDiagnosticsTest {

    @Test
    fun `cleartext policy errors are recognized`() {
        val error = java.net.UnknownServiceException(
            "CLEARTEXT communication to 10.0.2.2 not permitted by network security policy"
        )
        assertEquals(ConnectionErrorKind.BLOCKED_CLEARTEXT, ConnectionDiagnostics.describe(error))
    }

    @Test
    fun `dns failures are unreachable`() {
        assertEquals(
            ConnectionErrorKind.UNREACHABLE,
            ConnectionDiagnostics.describe(UnknownHostException("Unable to resolve host \"opencode.example.com\""))
        )
        assertEquals(
            ConnectionErrorKind.UNREACHABLE,
            ConnectionDiagnostics.describe(ConnectException("Failed to connect to /10.0.2.2:4096"))
        )
    }

    @Test
    fun `timeouts are timeouts`() {
        assertEquals(
            ConnectionErrorKind.TIMEOUT,
            ConnectionDiagnostics.describe(SocketTimeoutException("Read timed out"))
        )
    }

    @Test
    fun `tls failures are unreachable with guidance`() {
        assertEquals(
            ConnectionErrorKind.UNREACHABLE,
            ConnectionDiagnostics.describe(SSLHandshakeException("Certificate chain not trusted"))
        )
    }

    @Test
    fun `http status codes map to kinds`() {
        assertEquals(ConnectionErrorKind.AUTH, ConnectionDiagnostics.describe(OpenCodeException("401", 401)))
        assertEquals(ConnectionErrorKind.NOT_OPENCODE, ConnectionDiagnostics.describe(OpenCodeException("404", 404)))
        assertEquals(ConnectionErrorKind.SERVER_ERROR, ConnectionDiagnostics.describe(OpenCodeException("500", 500)))
    }

    @Test
    fun `every kind produces a user-facing message with the url`() {
        val url = "https://opencode.example.com:4096"
        for (kind in ConnectionErrorKind.entries) {
            val message = ConnectionDiagnostics.message(kind, url)
            assertTrue("Message for $kind should be actionable", message.length > 20)
            if (kind != ConnectionErrorKind.INVALID_URL) {
                assertTrue("Message for $kind should mention the server", message.contains("opencode.example.com"))
            }
        }
    }

    @Test
    fun `blocked cleartext message advises https`() {
        val message = ConnectionDiagnostics.message(ConnectionErrorKind.BLOCKED_CLEARTEXT, "http://192.168.1.10:4096")
        assertTrue(message.contains("https", ignoreCase = true))
        assertTrue(message.contains("10.0.2.2"))
    }
}
