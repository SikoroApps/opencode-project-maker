package com.sikoro.opencodeprojectmaker

import com.sikoro.opencodeprojectmaker.data.opencode.ServerUrlKind
import com.sikoro.opencodeprojectmaker.data.opencode.ServerUrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerUrlValidatorTest {

    @Test
    fun `https urls are valid and normalized`() {
        val check = ServerUrlValidator.validate("  https://OpenCode.Example.com:4096/  ")
        assertEquals(ServerUrlKind.VALID_HTTPS, check.kind)
        assertTrue(check.valid)
        assertEquals("https://opencode.example.com:4096", check.normalized)
    }

    @Test
    fun `scheme-less urls default to https`() {
        val check = ServerUrlValidator.validate("opencode.example.com:4096")
        assertEquals(ServerUrlKind.VALID_HTTPS, check.kind)
        assertEquals("https://opencode.example.com:4096", check.normalized)
    }

    @Test
    fun `http to emulator and loopback hosts is allowed for development`() {
        for (host in listOf("10.0.2.2", "10.0.3.2", "localhost", "127.0.0.1")) {
            val check = ServerUrlValidator.validate("http://$host:4096")
            assertEquals(host, ServerUrlKind.VALID_LOCAL_DEV_HTTP, check.kind)
            assertTrue(check.valid)
        }
    }

    @Test
    fun `http to lan or public hosts is blocked with clear guidance`() {
        for (host in listOf("192.168.1.10", "opencode.local", "example.com")) {
            val check = ServerUrlValidator.validate("http://$host:4096")
            assertEquals(ServerUrlKind.BLOCKED_CLEARTEXT, check.kind)
            assertFalse(check.valid)
            assertTrue(check.message!!.contains("blocked", ignoreCase = true))
            assertTrue(check.message!!.contains("https", ignoreCase = true))
        }
    }

    @Test
    fun `non-http schemes are invalid`() {
        assertEquals(ServerUrlKind.INVALID, ServerUrlValidator.validate("ftp://example.com").kind)
        assertEquals(ServerUrlKind.INVALID, ServerUrlValidator.validate("file:///tmp").kind)
    }

    @Test
    fun `blank urls are invalid with actionable message`() {
        val check = ServerUrlValidator.validate("   ")
        assertEquals(ServerUrlKind.INVALID, check.kind)
        assertFalse(check.valid)
        assertTrue(check.message!!.contains("Enter", ignoreCase = true))
    }

    @Test
    fun `urls without a host are invalid`() {
        assertEquals(ServerUrlKind.INVALID, ServerUrlValidator.validate("https://").kind)
    }

    @Test
    fun `cleartext allowlist matches the network security config`() {
        assertTrue(ServerUrlValidator.canUseCleartext("localhost"))
        assertTrue(ServerUrlValidator.canUseCleartext("127.0.0.1"))
        assertTrue(ServerUrlValidator.canUseCleartext("10.0.2.2"))
        assertTrue(ServerUrlValidator.canUseCleartext("10.0.3.2"))
        assertFalse(ServerUrlValidator.canUseCleartext("192.168.0.20"))
        assertFalse(ServerUrlValidator.canUseCleartext("example.com"))
    }
}
