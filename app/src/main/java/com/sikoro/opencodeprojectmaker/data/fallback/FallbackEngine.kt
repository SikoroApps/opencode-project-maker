package com.sikoro.opencodeprojectmaker.data.fallback

import com.sikoro.opencodeprojectmaker.data.opencode.ModelInfo
import java.util.concurrent.ConcurrentHashMap

enum class ModelStatus { AVAILABLE, COOLDOWN, DISABLED }

data class HealthRecord(
    val status: ModelStatus,
    val cooldownUntil: Long,
    val failures: Int,
    val successes: Int,
    val lastReason: String
)

class FallbackEngine(
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val records = ConcurrentHashMap<String, MutableHealth>()
    private val deadProviders = ConcurrentHashMap.newKeySet<String>()

    private class MutableHealth {
        var status: ModelStatus = ModelStatus.AVAILABLE
        var cooldownUntil: Long = 0L
        var failures: Int = 0
        var successes: Int = 0
        var lastReason: String = ""
    }

    fun recordFailure(model: ModelInfo, kind: FailureKind, reason: String) {
        val now = clock()
        val health = records.getOrPut(model.key) { MutableHealth() }
        health.failures += 1
        health.lastReason = "$kind: $reason".take(240)
        when (kind) {
            FailureKind.RATE_LIMIT -> {
                health.status = ModelStatus.COOLDOWN
                health.cooldownUntil = now + COOLDOWN_RATE_LIMIT_MS
            }
            FailureKind.TIMEOUT -> {
                health.status = ModelStatus.COOLDOWN
                health.cooldownUntil = now + COOLDOWN_TIMEOUT_MS
            }
            FailureKind.SERVER_ERROR -> {
                health.status = ModelStatus.COOLDOWN
                health.cooldownUntil = now + COOLDOWN_SERVER_MS
            }
            FailureKind.MODEL_UNAVAILABLE -> {
                health.status = ModelStatus.DISABLED
                health.cooldownUntil = now + COOLDOWN_UNAVAILABLE_MS
            }
            FailureKind.AUTH -> {
                deadProviders.add(model.providerId)
                health.status = ModelStatus.DISABLED
                health.cooldownUntil = now + COOLDOWN_AUTH_MS
            }
            FailureKind.UNKNOWN -> {
                health.status = ModelStatus.COOLDOWN
                health.cooldownUntil = now + COOLDOWN_UNKNOWN_MS
            }
        }
    }

    fun recordSuccess(model: ModelInfo) {
        val health = records.getOrPut(model.key) { MutableHealth() }
        health.successes += 1
        health.status = ModelStatus.AVAILABLE
        health.cooldownUntil = 0L
        health.lastReason = "ok"
    }

    fun isProviderDead(providerId: String): Boolean = deadProviders.contains(providerId)

    fun reviveProvider(providerId: String) {
        deadProviders.remove(providerId)
        records.keys.filter { it.startsWith("$providerId/") }.forEach { key ->
            records[key]?.let { health ->
                if (health.status == ModelStatus.DISABLED && health.lastReason.contains("AUTH")) {
                    health.status = ModelStatus.AVAILABLE
                    health.cooldownUntil = 0L
                }
            }
        }
    }

    fun isAvailable(model: ModelInfo, now: Long = clock()): Boolean {
        if (deadProviders.contains(model.providerId)) return false
        val health = records[model.key] ?: return true
        return when (health.status) {
            ModelStatus.AVAILABLE -> true
            ModelStatus.COOLDOWN -> now >= health.cooldownUntil
            ModelStatus.DISABLED -> now >= health.cooldownUntil
        }
    }

    fun nextEligible(candidates: List<ModelInfo>, preferred: ModelInfo? = null, now: Long = clock()): ModelInfo? {
        val ordered = listOfNotNull(preferred).filter { it.key in candidates.map { c -> c.key } } +
            candidates.filter { preferred == null || it.key != preferred.key }
        return ordered.firstOrNull { isAvailable(it, now) }
    }

    fun record(model: ModelInfo, now: Long = clock()): HealthRecord {
        val health = records[model.key]
        return HealthRecord(
            status = health?.status ?: ModelStatus.AVAILABLE,
            cooldownUntil = health?.cooldownUntil ?: 0L,
            failures = health?.failures ?: 0,
            successes = health?.successes ?: 0,
            lastReason = health?.lastReason ?: ""
        ).let { if (it.status != ModelStatus.AVAILABLE && now >= it.cooldownUntil && it.status == ModelStatus.COOLDOWN) it.copy(status = ModelStatus.AVAILABLE) else it }
    }

    companion object {
        const val COOLDOWN_RATE_LIMIT_MS: Long = 60_000L
        const val COOLDOWN_TIMEOUT_MS: Long = 30_000L
        const val COOLDOWN_SERVER_MS: Long = 30_000L
        const val COOLDOWN_UNAVAILABLE_MS: Long = 300_000L
        const val COOLDOWN_AUTH_MS: Long = Long.MAX_VALUE / 4
        const val COOLDOWN_UNKNOWN_MS: Long = 15_000L
    }
}
