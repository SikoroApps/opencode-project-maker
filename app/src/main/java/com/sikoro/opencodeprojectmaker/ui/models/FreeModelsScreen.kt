package com.sikoro.opencodeprojectmaker.ui.models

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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sikoro.opencodeprojectmaker.OpenCodeApp
import com.sikoro.opencodeprojectmaker.data.opencode.ModelInfo
import com.sikoro.opencodeprojectmaker.ui.common.VmFactory
import com.sikoro.opencodeprojectmaker.ui.theme.StatusError
import com.sikoro.opencodeprojectmaker.ui.theme.StatusOk
import com.sikoro.opencodeprojectmaker.ui.theme.StatusWarn

@Composable
fun FreeModelsScreen(onBack: () -> Unit) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as OpenCodeApp
    val vm: FreeModelsViewModel = viewModel(factory = VmFactory { FreeModelsViewModel(app.container) })
    val providers by vm.providers.collectAsState()
    val freeModels by vm.freeModels.collectAsState()
    val preferred by vm.preferred.collectAsState()
    val loading by vm.loading.collectAsState()
    val error by vm.error.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text("Free Models", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { vm.refresh() }, enabled = !loading) {
                    Text(if (loading) "…" else "Refresh")
                }
            }
        }
        item {
            Text(
                "Providers: ${providers.size} · Free models: ${freeModels.size}. " +
                    "The catalog is discovered from your OpenCode server — nothing is hardcoded. " +
                    "Fallback order follows this list; preferred model first.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        error?.let { item { Text(error!!, color = StatusError) } }
        item {
            Text("Available providers", style = MaterialTheme.typography.titleMedium)
        }
        items(providers, key = { it.id }) { provider ->
            Card {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(provider.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${provider.models.size} models · ${if (vm.isAuthDead(provider.id)) "AUTH FAILED" else "ok"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (vm.isAuthDead(provider.id)) StatusError else Color.Gray
                        )
                    }
                    if (vm.isAuthDead(provider.id)) {
                        Button(onClick = { vm.reviveProvider(provider.id) }) { Text("Retry auth") }
                    }
                }
            }
        }
        item {
            Text("Available free models", style = MaterialTheme.typography.titleMedium)
        }
        items(freeModels, key = { it.key }) { model ->
            FreeModelRow(model, preferred, vm) { vm.setPreferred(model) }
        }
    }
}

@Composable
private fun FreeModelRow(
    model: ModelInfo,
    preferred: Pair<String, String>?,
    vm: FreeModelsViewModel,
    onSelect: () -> Unit
) {
    Card {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(model.label, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${model.providerId} · ctx ${model.contextLength ?: "?"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray
                )
                val label = vm.healthLabel(model.key)
                Text(
                    label,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        label.startsWith("AVAILABLE") -> StatusOk
                        label.startsWith("COOLDOWN") -> StatusWarn
                        else -> StatusError
                    }
                )
            }
            val isPreferred = preferred?.let { it.first == model.providerId && it.second == model.id } == true
            if (isPreferred) {
                Text("Preferred", color = StatusOk)
            } else {
                OutlinedButton(onClick = onSelect) { Text("Prefer") }
            }
        }
    }
}
