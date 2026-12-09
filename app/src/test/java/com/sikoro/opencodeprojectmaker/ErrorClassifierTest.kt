package com.sikoro.opencodeprojectmaker

import com.sikoro.opencodeprojectmaker.data.fallback.ErrorClassifier
import com.sikoro.opencodeprojectmaker.data.fallback.FailureKind
import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorClassifierTest {

    private val classifier = ErrorClassifier()

    @Test
    fun `429 is rate limit`() {
        assertEquals(FailureKind.RATE_LIMIT, classifier.classify(429, null))
    }

    @Test
    fun `rate limit message is rate limit`() {
        assertEquals(FailureKind.RATE_LIMIT, classifier.classify(400, "Rate limit exceeded for model"))
    }

    @Test
    fun `401 and 403 are auth`() {
        assertEquals(FailureKind.AUTH, classifier.classify(401, null))
        assertEquals(FailureKind.AUTH, classifier.classify(403, "forbidden"))
    }

    @Test
    fun `invalid api key message is auth even with 200`() {
        assertEquals(FailureKind.AUTH, classifier.classify(500, "invalid api key provided"))
    }

    @Test
    fun `timeouts are recognized`() {
        assertEquals(FailureKind.TIMEOUT, classifier.classify(null, "connection timed out"))
        assertEquals(FailureKind.TIMEOUT, classifier.classify(null, "read timeout"))
    }

    @Test
    fun `5xx are server errors`() {
        assertEquals(FailureKind.SERVER_ERROR, classifier.classify(500, null))
        assertEquals(FailureKind.SERVER_ERROR, classifier.classify(502, "bad gateway"))
    }

    @Test
    fun `503 and overloaded are rate limit like`() {
        assertEquals(FailureKind.RATE_LIMIT, classifier.classify(503, "provider overloaded"))
    }

    @Test
    fun `missing model is unavailable`() {
        assertEquals(FailureKind.MODEL_UNAVAILABLE, classifier.classify(404, "model not found"))
        assertEquals(FailureKind.MODEL_UNAVAILABLE, classifier.classify(null, "This model is currently unavailable"))
    }

    @Test
    fun `unknown falls through`() {
        assertEquals(FailureKind.UNKNOWN, classifier.classify(400, "weird payload"))
    }
}
