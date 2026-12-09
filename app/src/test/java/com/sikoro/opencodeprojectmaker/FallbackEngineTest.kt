package com.sikoro.opencodeprojectmaker

import com.sikoro.opencodeprojectmaker.data.fallback.ErrorClassifier
import com.sikoro.opencodeprojectmaker.data.fallback.FailureKind
import com.sikoro.opencodeprojectmaker.data.fallback.FallbackEngine
import com.sikoro.opencodeprojectmaker.data.opencode.ModelInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FallbackEngineTest {

    private var now = 1_000_000L
    private val engine = FallbackEngine(clock = { now })

    private fun model(id: String, provider: String = "p1") =
        ModelInfo(id = id, providerId = provider, label = id, isFree = true)

    @Test
    fun `returns preferred when available`() {
        val a = model("a")
        val b = model("b")
        assertEquals(a, engine.nextEligible(listOf(a, b), preferred = a))
    }

    @Test
    fun `skips rate limited model and picks next`() {
        val a = model("a")
        val b = model("b")
        engine.recordFailure(a, FailureKind.RATE_LIMIT, "429")
        assertEquals(b, engine.nextEligible(listOf(a, b)))
        assertFalse(engine.isAvailable(a))
    }

    @Test
    fun `cooldown expires`() {
        val a = model("a")
        engine.recordFailure(a, FailureKind.RATE_LIMIT, "429")
        now += FallbackEngine.COOLDOWN_RATE_LIMIT_MS + 1
        assertTrue(engine.isAvailable(a))
    }

    @Test
    fun `auth failure disables the whole provider`() {
        val a = model("a", "bad-provider")
        val b = model("b", "bad-provider")
        val c = model("c", "good-provider")
        engine.recordFailure(a, FailureKind.AUTH, "invalid api key")
        assertEquals(c, engine.nextEligible(listOf(a, b, c)))
        assertFalse(engine.isAvailable(b))
        assertTrue(engine.isProviderDead("bad-provider"))
    }

    @Test
    fun `reviveProvider restores auth-disabled models`() {
        val a = model("a", "bad-provider")
        engine.recordFailure(a, FailureKind.AUTH, "invalid api key")
        assertFalse(engine.isAvailable(a))
        engine.reviveProvider("bad-provider")
        assertTrue(engine.isAvailable(a))
    }

    @Test
    fun `unavailable model is disabled`() {
        val a = model("a")
        engine.recordFailure(a, FailureKind.MODEL_UNAVAILABLE, "model not found")
        assertFalse(engine.isAvailable(a))
    }

    @Test
    fun `returns null when everything is unavailable`() {
        val a = model("a")
        val b = model("b")
        engine.recordFailure(a, FailureKind.MODEL_UNAVAILABLE, "gone")
        engine.recordFailure(b, FailureKind.AUTH, "bad key")
        assertNull(engine.nextEligible(listOf(a, b)))
    }

    @Test
    fun `recordSuccess clears state`() {
        val a = model("a")
        engine.recordFailure(a, FailureKind.SERVER_ERROR, "boom")
        engine.recordSuccess(a)
        assertTrue(engine.isAvailable(a))
        assertEquals(1, engine.record(a).successes)
    }
}
