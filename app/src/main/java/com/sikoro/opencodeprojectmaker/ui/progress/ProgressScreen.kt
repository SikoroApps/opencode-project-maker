package com.sikoro.opencodeprojectmaker.ui.progress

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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sikoro.opencodeprojectmaker.OpenCodeApp
import com.sikoro.opencodeprojectmaker.ui.common.VmFactory
import com.sikoro.opencodeprojectmaker.ui.theme.StatusError
import com.sikoro.opencodeprojectmaker.ui.theme.StatusOk
import com.sikoro.opencodeprojectmaker.ui.theme.StatusWarn

@Composable
fun ProgressScreen(
    projectId: String,
    onBack: () -> Unit,
    onOpenExport: (String) -> Unit
) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as OpenCodeApp
    val vm: ProgressViewModel = viewModel(
        key = projectId,
        factory = VmFactory { ProgressViewModel(app.container, projectId) }
    )
    val progress by vm.progress.collectAsState()
    val project by vm.project.collectAsState()
    val tasks by vm.tasks.collectAsState()

    val active = !progress.finished || (progress.projectId == projectId && !progress.succeeded && !progress.message.contains("paused", true))
    val total = maxOf(progress.totalTasks, tasks.size)
    val done = maxOf(progress.completedTasks, tasks.count { it.status == "DONE" })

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
                    Text("Generation Progress", style = MaterialTheme.typography.headlineSmall)
                    Text(project?.name.orEmpty(), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
                if (active) {
                    OutlinedButton(onClick = { vm.cancel() }) { Text("Cancel") }
                }
            }
        }
        item {
            Column {
                Text(
                    "Stage: ${progress.stage} (${progress.stageStatus}) · Task: ${progress.currentTask.ifEmpty { "—" }}",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (total > 0) {
                    LinearProgressIndicator(
                        progress = { done.toFloat() / total.toFloat() },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    Text("Tasks: $done / $total completed · ${progress.failedTasks} failed", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "Model: ${progress.currentProvider}/${progress.currentModel}".removeSuffix("/"),
                    style = MaterialTheme.typography.bodySmall
                )
                Text("Build status: ${progress.buildStatus}", style = MaterialTheme.typography.bodySmall)
                progress.message.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = StatusWarn)
                }
            }
        }
        if (progress.fallbackEvents.isNotEmpty()) {
            item { Text("Fallback activity", style = MaterialTheme.typography.titleMedium) }
            items(progress.fallbackEvents.takeLast(20)) { event ->
                Text("• $event", style = MaterialTheme.typography.bodySmall, color = StatusWarn)
            }
        }
        if (progress.validationErrors.isNotEmpty()) {
            item { Text("Validation errors", style = MaterialTheme.typography.titleMedium) }
            items(progress.validationErrors.take(40)) { err ->
                Text("• $err", style = MaterialTheme.typography.bodySmall, color = StatusError)
            }
        }
        if (progress.finished && progress.succeeded) {
            item {
                OutlinedButton(onClick = { onOpenExport(projectId) }) { Text("Open export") }
            }
        }
        item { Text("Tasks", style = MaterialTheme.typography.titleMedium) }
        items(tasks, key = { it.id }) { task ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    task.status,
                    color = when (task.status) {
                        "DONE" -> StatusOk
                        "FAILED" -> StatusError
                        "RUNNING" -> StatusWarn
                        else -> Color.Gray
                    },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Text(task.title, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
