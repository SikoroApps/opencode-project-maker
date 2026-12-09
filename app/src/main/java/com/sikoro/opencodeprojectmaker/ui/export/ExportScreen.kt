package com.sikoro.opencodeprojectmaker.ui.export

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sikoro.opencodeprojectmaker.OpenCodeApp
import com.sikoro.opencodeprojectmaker.ui.common.VmFactory
import com.sikoro.opencodeprojectmaker.ui.theme.StatusError
import com.sikoro.opencodeprojectmaker.ui.theme.StatusOk

@Composable
fun ExportScreen(projectId: String, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as OpenCodeApp
    val vm: ExportViewModel = viewModel(
        key = projectId,
        factory = VmFactory { ExportViewModel(app.container, projectId) }
    )
    val project by vm.project.collectAsState()
    val zipFile by vm.zipFile.collectAsState()
    val zipInfo by vm.zipInfo.collectAsState()
    val integrityErrors by vm.integrityErrors.collectAsState()
    val fileCount by vm.fileCount.collectAsState()
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text("Export", style = MaterialTheme.typography.headlineSmall)
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(project?.name ?: "Project", style = MaterialTheme.typography.titleMedium)
                    Text("Package ID: ${project?.packageId.orEmpty()}")
                    Text("Generated files in workspace: $fileCount")
                    Text(
                        zipInfo?.let { (entries, bytes) -> "ZIP: $entries entries · ${bytes / 1024} KB" }
                            ?: "ZIP not exported yet"
                    )
                    Text(
                        if (integrityErrors.isEmpty() && zipFile != null) {
                            "ZIP integrity check: PASSED"
                        } else if (zipFile == null) {
                            "ZIP integrity check: not run"
                        } else {
                            "ZIP integrity check: FAILED"
                        },
                        color = if (zipFile != null && integrityErrors.isEmpty()) StatusOk else StatusError
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.share(context) }, enabled = zipFile != null && integrityErrors.isEmpty()) {
                    Text("Share ZIP")
                }
                OutlinedButton(onClick = { vm.reexport() }) { Text("Re-export") }
            }
        }
        if (integrityErrors.isNotEmpty()) {
            item { Text("Integrity errors", color = StatusError, style = MaterialTheme.typography.titleSmall) }
            items(integrityErrors.take(20)) { err ->
                Text("• $err", color = StatusError, style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Build evidence", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Validation status: ${project?.buildStatus ?: "NOT_RUN"}",
                        color = if (project?.buildStatus == "EXPORTED") StatusOk else Color.Gray
                    )
                    Text(
                        "No on-device Gradle build runs inside this app. The ZIP is verified structurally " +
                            "and by CRC integrity. To claim a real APK build, upload the ZIP to AndroidForge " +
                            "or run it through a GitHub Actions Android build — the build system's own logs are " +
                            "the only accepted build evidence.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray
                    )
                }
            }
        }
    }
}
