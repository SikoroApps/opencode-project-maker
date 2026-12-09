package com.sikoro.opencodeprojectmaker.ui.export

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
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
import java.io.File

class ExportViewModel(
    private val container: AppContainer,
    private val projectId: String
) : ViewModel() {

    val project: StateFlow<ProjectEntity?> = container.database.projectDao()
        .observe(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val zipFile = MutableStateFlow<File?>(null)
    val zipInfo = MutableStateFlow<Pair<Int, Long>?>(null)
    val integrityErrors = MutableStateFlow<List<String>>(emptyList())
    val fileCount = MutableStateFlow(0)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            fileCount.value = container.database.generatedFileDao().all(projectId).size
            refresh()
        }
    }

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            val project = container.database.projectDao().get(projectId) ?: return@launch
            val file = container.exportManager.find(projectId, project.name)
            zipFile.value = file
            integrityErrors.value = file?.let { com.sikoro.opencodeprojectmaker.data.zip.ProjectZipper.verify(it) } ?: emptyList()
            zipInfo.value = file?.let { f ->
                runCatching {
                    java.util.zip.ZipFile(f).use { zip -> zip.entries().asSequence().count() to f.length() }
                }.getOrNull()
            }
        }
    }

    fun reexport() {
        viewModelScope.launch(Dispatchers.IO) {
            val project = container.database.projectDao().get(projectId) ?: return@launch
            val files = container.database.generatedFileDao().all(projectId).associate { it.path to it.content }
            runCatching { container.exportManager.export(projectId, project.name, files) }
                .onSuccess { zipFile.value = it.file; zipInfo.value = it.entryCount to it.sizeBytes }
                .onFailure { integrityErrors.value = listOf(it.message ?: "Export failed") }
            refresh()
        }
    }

    fun share(context: Context): Boolean {
        val file = zipFile.value ?: return false
        if (integrityErrors.value.isNotEmpty()) return false
        val uri = FileProvider.getUriForFile(
            context, context.packageName + ".fileprovider", file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share project ZIP"))
        return true
    }
}
