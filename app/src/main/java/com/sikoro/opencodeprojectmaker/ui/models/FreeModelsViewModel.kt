package com.sikoro.opencodeprojectmaker.ui.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sikoro.opencodeprojectmaker.data.fallback.FailureKind
import com.sikoro.opencodeprojectmaker.data.fallback.HealthRecord
import com.sikoro.opencodeprojectmaker.data.fallback.ModelStatus
import com.sikoro.opencodeprojectmaker.data.opencode.ModelInfo
import com.sikoro.opencodeprojectmaker.data.opencode.ProviderInfo
import com.sikoro.opencodeprojectmaker.di.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class FreeModelsViewModel(private val container: AppContainer) : ViewModel() {

    val providers = MutableStateFlow<List<ProviderInfo>>(emptyList())
    val freeModels = MutableStateFlow<List<ModelInfo>>(emptyList())
    val health = MutableStateFlow<Map<String, HealthRecord>>(emptyMap())
    val preferred = MutableStateFlow<Pair<String, String>?>(null)
    val loading = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val lastRefresh = MutableStateFlow<Long?>(null)

    init {
        refresh()
        viewModelScope.launch(Dispatchers.IO) {
            val settings = container.settingsStore.current()
            if (settings.preferredModel.isNotBlank()) {
                preferred.value = settings.preferredProvider to settings.preferredModel
            }
        }
    }

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            loading.value = true
            error.value = null
            try {
                val settings = container.settingsStore.current()
                val check = com.sikoro.opencodeprojectmaker.data.opencode.ServerUrlValidator.validate(settings.serverUrl)
                if (!check.valid) {
                    error.value = check.message
                    return@launch
                }
                val client = container.clientFor(check.normalized!!, container.settingsStore.apiKey(container.secretVault))
                val all = client.providers()
                providers.value = all
                freeModels.value = client.freeModels(all)
                health.value = freeModels.value.associate { it.key to container.fallbackEngine.record(it) }
                lastRefresh.value = System.currentTimeMillis()
            } catch (e: Exception) {
                error.value = e.message?.take(300) ?: "Could not reach the OpenCode server"
            } finally {
                loading.value = false
            }
        }
    }

    fun setPreferred(model: ModelInfo) {
        viewModelScope.launch(Dispatchers.IO) {
            preferred.value = model.providerId to model.id
            val settings = container.settingsStore.current()
            container.settingsStore.save(
                settings.copy(preferredProvider = model.providerId, preferredModel = model.id)
            )
        }
    }

    fun reviveProvider(providerId: String) {
        container.fallbackEngine.reviveProvider(providerId)
        refresh()
    }

    fun healthLabel(key: String): String {
        val record = health.value[key] ?: return "AVAILABLE"
        return when (record.status) {
            ModelStatus.AVAILABLE -> "AVAILABLE"
            ModelStatus.COOLDOWN -> "COOLDOWN — ${record.lastReason}"
            ModelStatus.DISABLED -> "DISABLED — ${record.lastReason}"
        }
    }

    fun isAuthDead(providerId: String): Boolean =
        container.fallbackEngine.isProviderDead(providerId)

    fun failureKinds(): List<FailureKind> = FailureKind.entries.toList()
}
