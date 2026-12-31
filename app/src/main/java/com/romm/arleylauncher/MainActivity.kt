package com.romm.arleylauncher

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.room.Room
import coil.compose.AsyncImage
import com.romm.arleylauncher.data.*
import com.romm.arleylauncher.launch.ArleyBypassLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

private val Bg = Color(0xFF101318)
private val Panel = Color(0xFF1B222C)
private val Accent = Color(0xFF66C0F4)
private const val FAVORITES_SYSTEM = "★ Favoritos"

class MainActivity : ComponentActivity() {
    private lateinit var dao: GameDao

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        uri?.let {
            contentResolver.takePersistableUriPermission(it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startImport(it)
        }
    }

    private fun startImport(uri: Uri) {
        importing = true
        importProgress = 0f
        importStatus = "Preparando archivos…"
        importCurrentPath = "Escaneando carpeta"
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            val count = FakeRomImporter(this@MainActivity).importTree(uri, dao) { progress ->
                runOnUiThread {
                    importProgress = progress.processed.toFloat() / progress.total.coerceAtLeast(1)
                    importStatus = "Revisados ${progress.processed}/${progress.total} · ${progress.imported} agregadas"
                    importCurrentPath = progress.currentPath
                }
            }
            runOnUiThread {
                importing = false
                importMessage = "Importación terminada: $count Fake ROMs agregadas o actualizadas"
                importCurrentPath = ""
                refresh++
                if (count > 0) startArtworkSearch()
            }
        }
    }

    private var importing by mutableStateOf(false)
    private var importProgress by mutableFloatStateOf(0f)
    private var importStatus by mutableStateOf("")
    private var importCurrentPath by mutableStateOf("")
    private var importMessage by mutableStateOf("Tu colección, organizada por consola")
    private var mediaSearching by mutableStateOf(false)
    private var mediaProgress by mutableFloatStateOf(0f)
    private var mediaStatus by mutableStateOf("")
    private var refresh by mutableIntStateOf(0)

    private fun startArtworkSearch() {
        if (mediaSearching) return
        mediaSearching = true
        mediaProgress = 0f
        mediaStatus = "Buscando carátulas…"
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            val all = dao.all()
            var found = 0
            val resolver = MediaArtworkResolver()
            all.forEachIndexed { index, game ->
                if (game.artworkUrl.isNullOrBlank()) {
                    val artwork = resolver.resolve(game.system, game.title)
                    if (artwork != null) {
                        dao.updateArtwork(game.id, artwork)
                        found++
                    }
                }
                runOnUiThread {
                    mediaProgress = (index + 1).toFloat() / all.size.coerceAtLeast(1)
                    mediaStatus = "Revisados ${index + 1} de ${all.size} · $found carátulas encontradas"
                }
            }
            runOnUiThread {
                mediaSearching = false
                importMessage = "$found carátulas encontradas"
                refresh++
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dao = Room.databaseBuilder(applicationContext, LauncherDatabase::class.java, "arley-launcher.db").build().games()

        setContent {
            val scope = rememberCoroutineScope()
            var systems by remember { mutableStateOf(emptyList<String>()) }
            var games by remember { mutableStateOf(emptyList<Game>()) }
            var counts by remember { mutableStateOf(emptyMap<String, Int>()) }
            var favoritesCount by remember { mutableIntStateOf(0) }
            var query by remember { mutableStateOf("") }
            var selectedSystem by remember { mutableStateOf<String?>(null) }
            var selectedGame by remember { mutableStateOf<Game?>(null) }
            var showGithubPicker by remember { mutableStateOf(false) }

            BackHandler(enabled = selectedSystem != null) { selectedSystem = null }

            LaunchedEffect(refresh, selectedSystem, query) {
                systems = dao.systems()
                counts = systems.associateWith { dao.countForSystem(it) }
                favoritesCount = dao.favorites().size
                games = when {
                    query.isNotBlank() -> dao.search(query).let { results ->
                        when (selectedSystem) {
                            null -> results
                            FAVORITES_SYSTEM -> results.filter { it.isFavorite }
                            else -> results.filter { it.system == selectedSystem }
                        }
                    }
                    selectedSystem == FAVORITES_SYSTEM -> dao.favorites()
                    selectedSystem != null -> dao.bySystem(selectedSystem!!)
                    else -> emptyList()
                }
            }

            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Panel)) {
                Column(Modifier.fillMaxSize().background(Bg).padding(horizontal = 18.dp, vertical = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        if (selectedSystem != null) {
                            TextButton(onClick = { selectedSystem = null }) { Text("‹  CONSOLAS", color = Accent) }
                            Spacer(Modifier.width(8.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text("PARLEY FRONTEND", color = Accent, fontSize = 23.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                            Text(if (selectedSystem == null) "Selecciona una consola" else selectedSystem!!, color = Color.White, fontSize = 13.sp)
                        }
                        TextButton(onClick = { startArtworkSearch() }, enabled = !mediaSearching) {
                            Text("CARÁTULAS", color = Accent)
                        }
                        TextButton(onClick = { showGithubPicker = true }) { Text("GITHUB JSONL", color = Accent) }
                        TextButton(onClick = { pickFolder.launch(null) }) { Text("IMPORTAR", color = Accent) }
                    }

                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(if (selectedSystem == null) "Buscar en toda la colección" else "Buscar en esta biblioteca") },
                        singleLine = true
                    )
                    Spacer(Modifier.height(14.dp))

                    if (selectedSystem == null && query.isBlank()) {
                        Text("TUS CONSOLAS", color = Color.LightGray, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                        Spacer(Modifier.height(10.dp))
                        LazyVerticalGrid(
                            modifier = Modifier.weight(1f),
                            columns = GridCells.Adaptive(minSize = 145.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item(key = "favorites") { ConsoleCard("Favoritos", favoritesCount, true) { selectedSystem = FAVORITES_SYSTEM } }
                            items(systems, key = { it }) { system ->
                                ConsoleCard(system, counts[system] ?: 0, false) { selectedSystem = system }
                            }
                        }
                    } else {
                        Text(
                            if (selectedSystem == null) "RESULTADOS DE BÚSQUEDA" else "JUEGOS",
                            color = Color.LightGray, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        if (games.isEmpty()) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Text("No hay juegos para mostrar. Importa tu carpeta de Fake ROMs.", color = Color.Gray)
                            }
                        } else {
                            LazyVerticalGrid(
                                modifier = Modifier.weight(1f),
                                columns = GridCells.Adaptive(minSize = 135.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(games, key = { it.id }) { game -> GameCard(game) { selectedGame = game } }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(if (importing) "$importStatus · $importCurrentPath" else importMessage, color = if (importing) Accent else Color.Gray, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }



                if (showGithubPicker) {
                    GitHubJsonlPicker(
                        onProgress = { path, processed, total, imported ->
                            runOnUiThread {
                                importing = true
                                importStatus = "JSONL ${processed}/${total} · ${imported} Fake ROMs"
                                importCurrentPath = path
                            }
                        },
                        onImported = { importedGames ->
                            showGithubPicker = false
                            scope.launch(Dispatchers.IO) {
                                runCatching {
                                    importedGames.chunked(300).forEach { dao.upsertAll(it) }
                                }.onSuccess {
                                    runOnUiThread {
                                        importing = false
                                        importCurrentPath = ""
                                        importMessage = "GitHub: ${importedGames.size} Fake ROMs importadas o actualizadas"
                                        refresh++
                                        if (importedGames.isNotEmpty()) startArtworkSearch()
                                    }
                                }.onFailure { error ->
                                    runOnUiThread {
                                        importing = false
                                        importCurrentPath = ""
                                        importMessage = "Error al guardar: ${error.message}"
                                    }
                                }
                            }
                        },
                        onClose = { showGithubPicker = false }
                    )
                }

                if (mediaSearching) {
                    AlertDialog(
                        onDismissRequest = { },
                        title = { Text("Buscando carátulas") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                LinearProgressIndicator(progress = { mediaProgress }, modifier = Modifier.fillMaxWidth())
                                Text(mediaStatus, color = Color.Gray)
                            }
                        },
                        confirmButton = {}
                    )
                }

                selectedGame?.let { game ->
                    AlertDialog(
                        onDismissRequest = { selectedGame = null },
                        title = { Text(game.title) },
                        text = { Text("${game.system}\n\nLa Fake ROM se entregará a ArleyBypass. La integración directa debe verificarse en el dispositivo.") },
                        confirmButton = {
                            TextButton(onClick = {
                                val result = ArleyBypassLauncher(this@MainActivity).launch(game)
                                if (result.isSuccess) {
                                    scope.launch { dao.markPlayed(game.id, System.currentTimeMillis()); refresh++ }
                                } else {
                                    importMessage = "No se pudo abrir ArleyBypass: ${result.exceptionOrNull()?.message}"
                                }
                                selectedGame = null
                            }) { Text("JUGAR") }
                        },
                        dismissButton = {
                            Row {
                                TextButton(onClick = {
                                    scope.launch {
                                        dao.setFavorite(game.id, !game.isFavorite)
                                        refresh++
                                    }
                                    selectedGame = game.copy(isFavorite = !game.isFavorite)
                                }) { Text(if (game.isFavorite) "Quitar favorito" else "Favorito") }
                                TextButton(onClick = { selectedGame = null }) { Text("Cerrar") }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ConsoleCard(name: String, count: Int, isFavorites: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(12.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(105.dp)
                .background(if (isFavorites) Color(0xFF382333) else Color(0xFF273343), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (isFavorites) {
                Text("♥", color = Color(0xFFFF7894), fontSize = 42.sp, fontWeight = FontWeight.Black)
            } else {
                ConsoleIcon(system = name, modifier = Modifier.size(88.dp))
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(name, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("$count juegos", color = Color.Gray, fontSize = 11.sp)
    }
}

@Composable
private fun GameCard(game: Game, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(9.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(155.dp)
                .background(Color(0xFF273343), RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (!game.artworkUrl.isNullOrBlank()) {
                AsyncImage(model = game.artworkUrl, contentDescription = "Carátula de ${game.title}", modifier = Modifier.fillMaxSize())
            } else {
                Text(game.title.take(2).uppercase(), color = Accent, fontSize = 30.sp, fontWeight = FontWeight.Black)
            }
            if (game.isFavorite) {
                Text("♥", color = Color(0xFFFF7894), modifier = Modifier.align(Alignment.TopEnd).padding(7.dp), fontSize = 18.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(game.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(game.system, color = Color.Gray, fontSize = 10.sp, maxLines = 1)
    }
}
