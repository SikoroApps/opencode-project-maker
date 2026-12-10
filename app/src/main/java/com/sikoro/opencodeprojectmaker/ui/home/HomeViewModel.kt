package com.sikoro.opencodeprojectmaker.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sikoro.opencodeprojectmaker.data.opencode.ConnectionTestResult
import com.sikoro.opencodeprojectmaker.data.opencode.ServerUrlValidator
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

    val serverUrlInput = MutableStateFlow("https://openrouter.ai")
    val apiKeyInput = MutableStateFlow("")
    val connectionStatus = MutableStateFlow("Configure your OpenCode server URL, then test the connection.")
    val connectionTest = MutableStateFlow<ConnectionTestResult?>(null)
    val connected = MutableStateFlow(false)
    val busy = MutableStateFlow(false)
    val lastCreatedProjectId = MutableStateFlow<String?>(null)
    val error = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val savedSettings = container.settingsStore.current()
            serverUrlInput.value = savedSettings.serverUrl.ifBlank { "https://openrouter.ai" }
            apiKeyInput.value = container.settingsStore.apiKey(container.secretVault).orEmpty()
            if (savedSettings.serverUrl.isNotBlank()) {
                connectionStatus.value = "Saved API endpoint: ${savedSettings.serverUrl} — tap Test connection to verify."
            }
        }
    }

    fun onApiKeyChange(key: String) { apiKeyInput.value = key }

    fun onServerUrlChange(url: String) {
        serverUrlInput.value = url
        connected.value = false
        connectionTest.value = null
    }

    fun saveAndTestConnection() {
        viewModelScope.launch(Dispatchers.IO) {
            busy.value = true
            error.value = null
            val check = ServerUrlValidator.validate(serverUrlInput.value)
            if (!check.valid) {
                connected.value = false
                connectionTest.value = null
                connectionStatus.value = check.message ?: "Invalid server URL"
                busy.value = false
                return@launch
            }
            val url = check.normalized!!
            val current = container.settingsStore.current()
            val encryptedKey = if (apiKeyInput.value.isNotBlank()) container.secretVault.encrypt(apiKeyInput.value.trim()) else current.apiKeyEncrypted
            container.settingsStore.save(current.copy(serverUrl = url, apiKeyEncrypted = encryptedKey))
            try {
                val client = container.clientFor(url, container.settingsStore.apiKey(container.secretVault))
                val result = client.testConnection()
                connectionTest.value = result
                connected.value = result.ok
                connectionStatus.value = result.message
            } catch (e: Exception) {
                connected.value = false
                connectionTest.value = null
                connectionStatus.value = e.message?.take(300) ?: "Connection test failed"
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
            val check = ServerUrlValidator.validate(serverUrlInput.value)
            if (!check.valid) {
                error.value = check.message ?: "Configure a valid OpenCode server URL first"
                return@launch
            }
            val id = UUID.randomUUID().toString()
            try {
                val client = container.clientFor(check.normalized!!, container.settingsStore.apiKey(container.secretVault))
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
