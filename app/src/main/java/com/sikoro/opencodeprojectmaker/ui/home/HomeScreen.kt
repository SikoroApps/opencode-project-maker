package com.sikoro.opencodeprojectmaker.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sikoro.opencodeprojectmaker.OpenCodeApp
import com.sikoro.opencodeprojectmaker.ui.common.VmFactory
import com.sikoro.opencodeprojectmaker.ui.theme.StatusError
import com.sikoro.opencodeprojectmaker.ui.theme.StatusOk

@Composable
fun HomeScreen(
    onOpenModels: () -> Unit,
    onOpenProject: (String) -> Unit,
    onGenerationStarted: (String) -> Unit
) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as OpenCodeApp
    val vm: HomeViewModel = viewModel(factory = VmFactory { HomeViewModel(app.container) })
    val projects by vm.projects.collectAsState()
    val status by vm.connectionStatus.collectAsState()
    val connected by vm.connected.collectAsState()
    val busy by vm.busy.collectAsState()
    val error by vm.error.collectAsState()
    val createdId by vm.lastCreatedProjectId.collectAsState()
    val serverUrl by vm.serverUrlInput.collectAsState()
    val apiKey by vm.apiKeyInput.collectAsState()

    var idea by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var packageId by remember { mutableStateOf("com.example.myapp") }

    createdId?.let { id ->
        if (projects.any { it.id == id && it.status != "QUEUED" }) {
            onGenerationStarted(id)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("OpenCode Project Maker", style = MaterialTheme.typography.headlineMedium)
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    status,
                    color = if (connected) StatusOk else if (busy) Color.Gray else StatusError,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = { vm.saveAndTestConnection() }, enabled = !busy) {
                    Text(if (busy) "Testing…" else "Test connection")
                }
            }
        }
        item {
            OutlinedTextField(
                value = serverUrl,
                onValueChange = { vm.onServerUrlChange(it) },
                label = { Text("AI provider API URL") },
                placeholder = { Text("https://openrouter.ai") },
                supportingText = { Text("OpenRouter: https://openrouter.ai · OpenCode: your server HTTPS URL") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            OutlinedTextField(
                value = apiKey,
                onValueChange = { vm.onApiKeyChange(it) },
                label = { Text("OpenRouter API key") },
                placeholder = { Text("sk-or-v1-…") },
                supportingText = { Text("Stored encrypted on this device. Required for generating with OpenRouter.") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            OutlinedButton(onClick = onOpenModels) { Text("Free Models") }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Describe your app idea", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = idea,
                        onValueChange = { idea = it },
                        label = { Text("App idea (simple, advanced, or extremely complex)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 4
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Project name (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = packageId,
                        onValueChange = { packageId = it },
                        label = { Text("Package ID") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { vm.createAndGenerate(idea, name, packageId) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Generate Android Studio Project")
                    }
                    error?.let { Text(it, color = StatusError, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        item {
            Text("Recent projects", style = MaterialTheme.typography.titleMedium)
        }
        items(projects, key = { it.id }) { project ->
            Card {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(project.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${project.packageId} · ${project.status} · ${project.stage}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray
                        )
                    }
                    OutlinedButton(onClick = { onOpenProject(project.id) }) { Text("Open") }
                    IconButton(onClick = { vm.deleteProject(project.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete project")
                    }
                }
            }
        }
    }
}
