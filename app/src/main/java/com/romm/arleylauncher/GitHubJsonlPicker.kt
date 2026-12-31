package com.romm.arleylauncher

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.romm.arleylauncher.data.Game
import com.romm.arleylauncher.data.GitHubJsonlImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun GitHubJsonlPicker(
    onProgress: (String, Int, Int, Int) -> Unit,
    onImported: (List<Game>) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var repositoryUrl by remember { mutableStateOf("") }
    var repository by remember { mutableStateOf<GitHubJsonlImporter.Repository?>(null) }
    var files by remember { mutableStateOf(emptyList<GitHubJsonlImporter.JsonlFile>()) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!loading) onClose() },
        title = { Text("Importar desde GitHub") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = repositoryUrl,
                    onValueChange = { repositoryUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("URL del repositorio") },
                    placeholder = { Text("https://github.com/usuario/repositorio") },
                    singleLine = true
                )
                if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                if (files.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Archivos JSONL encontrados: ${files.size}", modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            selected = if (selected.size == files.size) emptySet() else files.map { it.path }.toSet()
                        }) { Text(if (selected.size == files.size) "Ninguno" else "Todos") }
                    }
                    Column(Modifier.heightIn(max = 250.dp).verticalScroll(rememberScrollState())) {
                        files.forEach { file ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = file.path in selected,
                                    onCheckedChange = { checked ->
                                        selected = if (checked) selected + file.path else selected - file.path
                                    }
                                )
                                Text(file.path, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (files.isEmpty()) {
                TextButton(enabled = !loading && repositoryUrl.isNotBlank(), onClick = {
                    loading = true
                    error = ""
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                val importer = GitHubJsonlImporter(context)
                                val repo = importer.parseRepository(repositoryUrl)
                                repo to importer.listJsonlFiles(repo)
                            }
                        }.onSuccess { result ->
                            repository = result.first
                            files = result.second
                            selected = files.map { it.path }.toSet()
                            loading = false
                            if (files.isEmpty()) error = "No se encontraron archivos .jsonl en el repositorio."
                        }.onFailure { failure ->
                            loading = false
                            error = failure.message ?: "No se pudo consultar GitHub."
                        }
                    }
                }) { Text("BUSCAR JSONL") }
            } else {
                TextButton(enabled = !loading && selected.isNotEmpty(), onClick = {
                    val repo = repository ?: return@TextButton
                    val chosen = files.filter { it.path in selected }
                    loading = true
                    error = ""
                    onProgress("Preparando importación", 0, chosen.size, 0)
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                GitHubJsonlImporter(context).importFiles(repo, chosen) { progress ->
                                    onProgress(progress.currentFile, progress.processed, progress.total, progress.imported)
                                }
                            }
                        }.onSuccess { games ->
                            loading = false
                            onImported(games)
                        }.onFailure { failure ->
                            loading = false
                            error = failure.message ?: "Error al importar los JSONL."
                        }
                    }
                }) { Text("IMPORTAR ${selected.size}") }
            }
        },
        dismissButton = {
            TextButton(enabled = !loading, onClick = onClose) { Text("CERRAR") }
        }
    )
}
