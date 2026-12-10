package com.sikoro.opencodeprojectmaker.ui.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sikoro.opencodeprojectmaker.data.generation.GenerationEngine
import com.sikoro.opencodeprojectmaker.data.store.GeneratedFileEntity
import com.sikoro.opencodeprojectmaker.data.store.ProjectEntity
import com.sikoro.opencodeprojectmaker.data.store.TaskEntity
import com.sikoro.opencodeprojectmaker.di.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WorkspaceViewModel(
    private val container: AppContainer,
    private val projectId: String
) : ViewModel() {

    val project: StateFlow<ProjectEntity?> = container.database.projectDao()
        .observe(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val files: StateFlow<List<GeneratedFileEntity>> = container.database.generatedFileDao()
        .observeAll(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tasks: StateFlow<List<TaskEntity>> = container.database.taskDao()
        .observeAll(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val selectedFile = MutableStateFlow<GeneratedFileEntity?>(null)
    val running = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)

    fun selectFile(file: GeneratedFileEntity?) {
        selectedFile.value = file
    }

    fun saveFile(path: String, content: String) {
        viewModelScope.launch(Dispatchers.IO) {
            container.database.generatedFileDao().upsertAll(
                listOf(GeneratedFileEntity(projectId, path, content, System.currentTimeMillis()))
            )
        }
    }

    fun deleteFile(path: String) {
        viewModelScope.launch(Dispatchers.IO) {
            container.database.generatedFileDao().delete(projectId, path)
            if (selectedFile.value?.path == path) selectedFile.value = null
        }
    }

    fun startOrResume(onFinished: (Boolean) -> Unit) {
        if (running.value) return
        viewModelScope.launch(Dispatchers.IO) {
            running.value = true
            error.value = null
            try {
                val project = container.database.projectDao().get(projectId)
                    ?: throw IllegalStateException("Project not found")
                val settings = container.settingsStore.current()
                val check = com.sikoro.opencodeprojectmaker.data.opencode.ServerUrlValidator.validate(settings.serverUrl)
                if (!check.valid) {
                    throw IllegalStateException(check.message ?: "Configure a valid OpenCode server URL in Home first")
                }
                val client = container.clientFor(check.normalized!!, container.settingsStore.apiKey(container.secretVault))
                val engine = engine(client)
                val result = engine.run(projectId)
                withContext(Dispatchers.Main) { onFinished(result.succeeded) }
            } catch (e: Exception) {
                error.value = e.message?.take(300)
            } finally {
                running.value = false
            }
        }
    }

    fun cancel() {
        val client = container.opencodeClient
        if (client != null) engine(client).cancel()
    }

    private fun engine(client: com.sikoro.opencodeprojectmaker.data.opencode.OpenCodeClient): GenerationEngine =
        container.generationEngine(client)
}
