package com.sikoro.opencodeprojectmaker.ui.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sikoro.opencodeprojectmaker.data.generation.GenerationProgress
import com.sikoro.opencodeprojectmaker.data.store.ProjectEntity
import com.sikoro.opencodeprojectmaker.data.store.TaskEntity
import com.sikoro.opencodeprojectmaker.di.AppContainer
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class ProgressViewModel(
    private val container: AppContainer,
    private val projectId: String
) : ViewModel() {

    val progress: StateFlow<GenerationProgress> = container.progressBus

    val project: StateFlow<ProjectEntity?> = container.database.projectDao()
        .observe(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val tasks: StateFlow<List<TaskEntity>> = container.database.taskDao()
        .observeAll(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun cancel() {
        container.opencodeClient?.let { container.generationEngine(it).cancel() }
    }
}
