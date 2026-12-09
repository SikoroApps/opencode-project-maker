package com.sikoro.opencodeprojectmaker.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sikoro.opencodeprojectmaker.data.store.ProjectEntity
import com.sikoro.opencodeprojectmaker.di.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    val projects: StateFlow<List<ProjectEntity>> = container.database.projectDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings = container.settingsStore.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val connectionStatus = MutableStateFlow("Checking OpenCode server…")
    val connected = MutableStateFlow(false)
    val busy = MutableStateFlow(false)
    val lastCreatedProjectId = MutableStateFlow<String?>(null)
    val error = MutableStateFlow<String?>(null)

    fun checkConnection() {
        viewModelScope.launch(Dispatchers.IO) {
            val current = settings.value
            val url = current?.serverUrl ?: return@launch
            busy.value = true
            try {
                val client = container.clientFor(url, container.settingsStore.apiKey(container.secretVault))
                val providers = client.providers()
                val freeCount = client.freeModels(providers).size
                connected.value = true
                connectionStatus.value = "Connected — $freeCount free model(s) across ${providers.size} provider(s)"
            } catch (e: Exception) {
                connected.value = false
                connectionStatus.value = "Offline: ${e.message?.take(140) ?: "server unreachable"}"
            } finally {
                busy.value = false
            }
        }
    }

    fun createAndGenerate(idea: String, name: String, packageId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            error.value = null
            val trimmedIdea = idea.trim()
            if (trimmedIdea.isEmpty()) {
                error.value = "Describe your app idea first"
                return@launch
            }
            val id = UUID.randomUUID().toString()
            val appSettings = container.settingsStore.current()
            try {
                val client = container.clientFor(appSettings.serverUrl, container.settingsStore.apiKey(container.secretVault))
                val engine = container.generationEngine(client)
                container.database.projectDao().upsert(
                    ProjectEntity(
                        id = id,
                        name = name.ifBlank { "GeneratedApp" }.replace(Regex("[^A-Za-z0-9._-]"), ""),
                        packageId = packageId.ifBlank { "com.example.app" + id.take(4) },
                        idea = trimmedIdea,
                        status = "QUEUED",
                        stage = "ANALYZE",
                        buildStatus = "NOT_RUN",
                        createdAt = System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis()
                    )
                )
                lastCreatedProjectId.value = id
                engine.run(id)
            } catch (e: Exception) {
                error.value = e.message?.take(300) ?: "Failed to start generation"
            }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            container.database.projectDao().delete(projectId)
            container.database.generatedFileDao().deleteAll(projectId)
            container.database.taskDao().deleteAll(projectId)
        }
    }
}
