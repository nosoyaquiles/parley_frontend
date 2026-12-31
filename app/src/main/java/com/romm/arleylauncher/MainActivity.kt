package com.romm.arleylauncher

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.room.Room
import com.romm.arleylauncher.data.*
import com.romm.arleylauncher.launch.ArleyBypassLauncher
import kotlinx.coroutines.launch

private val Bg = Color(0xFF101318)
private val Panel = Color(0xFF1B222C)
private val Accent = Color(0xFF66C0F4)

class MainActivity : ComponentActivity() {
    private lateinit var dao: GameDao
    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        uri?.let {
            contentResolver.takePersistableUriPermission(it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            lifecycleScopeImport(it)
        }
    }
    private fun lifecycleScopeImport(uri: Uri) {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val count = FakeRomImporter(this@MainActivity).importTree(uri, dao)
            runOnUiThread { importMessage = "$count juegos importados"; refresh++ }
        }
    }
    private var importMessage by mutableStateOf("Selecciona la carpeta principal de Fake ROMs")
    private var refresh by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dao = Room.databaseBuilder(applicationContext, LauncherDatabase::class.java, "arley-launcher.db").build().games()
        setContent {
            val scope = rememberCoroutineScope()
            var games by remember { mutableStateOf(emptyList<Game>()) }
            var query by remember { mutableStateOf("") }
            var selected by remember { mutableStateOf<Game?>(null) }
            var tab by remember { mutableStateOf("Todos") }
            LaunchedEffect(refresh, query, tab) {
                games = when (tab) {
                    "Favoritos" -> dao.favorites()
                    "Recientes" -> dao.recent()
                    else -> if (query.isBlank()) dao.all() else dao.search(query)
                }
            }
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Panel)) {
                Row(Modifier.fillMaxSize().background(Bg)) {
                    Column(Modifier.width(190.dp).fillMaxHeight().background(Color(0xFF151A21)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("PARLEY", color = Accent, fontSize = 25.sp, fontWeight = FontWeight.Black)
                        Text("FRONTEND", color = Color.White, fontSize = 12.sp, letterSpacing = 3.sp)
                        Spacer(Modifier.height(20.dp))
                        listOf("Todos", "Favoritos", "Recientes").forEach { item ->
                            Text(item, color = if (tab == item) Accent else Color.LightGray,
                                modifier = Modifier.fillMaxWidth().clickable { tab = item }.background(if (tab == item) Panel else Color.Transparent, RoundedCornerShape(8.dp)).padding(12.dp), fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.weight(1f))
                        Button(onClick = { pickFolder.launch(null) }, modifier = Modifier.fillMaxWidth()) { Text("Importar carpeta") }
                    }
                    Column(Modifier.fillMaxSize().padding(22.dp)) {
                        Text("Biblioteca", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                        Text(importMessage, color = Color.Gray, fontSize = 12.sp)
                        Spacer(Modifier.height(14.dp))
                        OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Buscar juegos o consolas") }, singleLine = true)
                        Spacer(Modifier.height(16.dp))
                        LazyVerticalGrid(columns = GridCells.Adaptive(minSize = 155.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(games, key = { it.id }) { game ->
                                Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).clickable { selected = game }.padding(14.dp)) {
                                    Box(Modifier.fillMaxWidth().height(105.dp).background(Color(0xFF273343), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                                        Text(game.system.take(14), color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Spacer(Modifier.height(9.dp))
                                    Text(game.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2)
                                    Text(game.system, color = Color.Gray, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
                selected?.let { game ->
                    AlertDialog(onDismissRequest = { selected = null }, title = { Text(game.title) },
                        text = { Text("${game.system}\n\nLa Fake ROM se entregará a ArleyBypass. La integración directa debe verificarse en el dispositivo.") },
                        confirmButton = { TextButton(onClick = {
                            val result = ArleyBypassLauncher(this@MainActivity).launch(game)
                            if (result.isSuccess) scope.launch { dao.markPlayed(game.id, System.currentTimeMillis()); refresh++ }
                            else importMessage = "No se pudo abrir ArleyBypass: ${result.exceptionOrNull()?.message}"
                            selected = null
                        }) { Text("JUGAR") } },
                        dismissButton = { Row { TextButton(onClick = { scope.launch { dao.setFavorite(game.id, !game.isFavorite); refresh++ } }) { Text(if (game.isFavorite) "Quitar favorito" else "Favorito") }; TextButton(onClick = { selected = null }) { Text("Cerrar") } } })
                }
            }
        }
    }
}
