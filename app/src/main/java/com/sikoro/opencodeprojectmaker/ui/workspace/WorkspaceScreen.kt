package com.sikoro.opencodeprojectmaker.ui.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sikoro.opencodeprojectmaker.OpenCodeApp
import com.sikoro.opencodeprojectmaker.ui.common.VmFactory
import com.sikoro.opencodeprojectmaker.ui.theme.StatusError
import com.sikoro.opencodeprojectmaker.ui.theme.StatusOk
import com.sikoro.opencodeprojectmaker.ui.theme.StatusWarn

@Composable
fun WorkspaceScreen(
    projectId: String,
    onBack: () -> Unit,
    onOpenProgress: (String) -> Unit,
    onOpenExport: (String) -> Unit
) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as OpenCodeApp
    val vm: WorkspaceViewModel = viewModel(
        key = projectId,
        factory = VmFactory { WorkspaceViewModel(app.container, projectId) }
    )
    val project by vm.project.collectAsState()
    val files by vm.files.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val selected by vm.selectedFile.collectAsState()
    val running by vm.running.collectAsState()
    val error by vm.error.collectAsState()

    LaunchedEffect(project?.status) {
        if (project?.status in setOf("EXPORTED")) {
            onOpenExport(projectId)
        }
    }

    val canResume = project?.status in setOf("PAUSED", "FAILED", "QUEUED")

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(Modifier.weight(1f)) {
                    Text(project?.name ?: "Project", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "${project?.packageId.orEmpty()} · ${project?.status.orEmpty()} · ${project?.stage.orEmpty()}",
                        style = MaterialTheme.typography.bodySmall, color = Color.Gray
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.startOrResume { } }, enabled = !running) {
                    Text(
                        when {
                            running -> "Running…"
                            canResume -> "Resume generation"
                            else -> "Regenerate"
                        }
                    )
                }
                OutlinedButton(onClick = { vm.cancel() }, enabled = running) { Text("Cancel") }
                OutlinedButton(onClick = { onOpenProgress(projectId) }) { Text("Progress") }
                OutlinedButton(onClick = { onOpenExport(projectId) }, enabled = project?.status == "EXPORTED") {
                    Text("Export")
                }
            }
        }
        error?.let { item { Text(error!!, color = StatusError) } }
        item { Text("Project plan", style = MaterialTheme.typography.titleMedium) }
        item {
            Card {
                Text(
                    project?.planJson?.take(1200) ?: "No plan yet — start generation",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        item { Text("Tasks", style = MaterialTheme.typography.titleMedium) }
        items(tasks, key = { it.id }) { task ->
            Card {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(task.title, style = MaterialTheme.typography.bodyMedium)
                        task.detail.takeIf { it.isNotBlank() }?.let {
                            Text(it.take(160), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                        }
                    }
                    Text(
                        task.status,
                        color = when (task.status) {
                            "DONE" -> StatusOk
                            "FAILED" -> StatusError
                            "RUNNING" -> StatusWarn
                            else -> Color.Gray
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        item { Text("Files (${files.size})", style = MaterialTheme.typography.titleMedium) }
        items(files, key = { it.path }) { file ->
            Card(onClick = { vm.selectFile(file) }) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(file.path, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Text("${file.content.length} B", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
            }
        }
        selected?.let { file ->
            item {
                Card {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(file.path, style = MaterialTheme.typography.titleSmall)
                        Text(
                            file.content.take(4000),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.deleteFile(file.path) }) { Text("Delete file") }
                            OutlinedButton(onClick = { vm.selectFile(null) }) { Text("Close") }
                        }
                    }
                }
            }
        }
    }
}
