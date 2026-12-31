package com.romm.arleylauncher

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

private val consoleIconAliases = mapOf(
    "nes" to "nes", "famicom" to "nes", "nintendo entertainment system" to "nes",
    "snes" to "snes", "super nintendo" to "snes", "super famicom" to "snes",
    "n64" to "n64", "nintendo 64" to "n64", "64dd" to "64dd",
    "gb" to "gb", "game boy" to "gb", "gbc" to "gbc", "game boy color" to "gbc",
    "gba" to "gba", "game boy advance" to "gba", "nds" to "nds", "nintendo ds" to "nds",
    "3ds" to "n3ds", "n3ds" to "n3ds", "nintendo 3ds" to "n3ds",
    "gamecube" to "gc", "gc" to "gc", "wii" to "wii", "wiiu" to "wiiu", "wii u" to "wiiu",
    "switch" to "switch", "nintendo switch" to "switch", "virtualboy" to "virtualboy",
    "psx" to "psx", "ps1" to "psx", "playstation" to "psx", "ps2" to "ps2",
    "ps3" to "ps3", "psp" to "psp", "ps vita" to "psvita", "psvita" to "psvita",
    "dreamcast" to "dreamcast", "saturn" to "saturn", "genesis" to "megadrive",
    "mega drive" to "megadrive", "megadrive" to "megadrive", "sega cd" to "megacd",
    "megacd" to "megacd", "32x" to "sega32x", "sega 32x" to "sega32x",
    "master system" to "mastersystem", "mastersystem" to "mastersystem",
    "game gear" to "gamegear", "gamegear" to "gamegear", "sg-1000" to "sg-1000",
    "atari 2600" to "atari2600", "atari2600" to "atari2600",
    "atari 5200" to "atari5200", "atari5200" to "atari5200",
    "atari 7800" to "atari7800", "atari7800" to "atari7800",
    "jaguar" to "atarijaguar", "atarijaguar" to "atarijaguar",
    "jaguar cd" to "atarijaguarcd", "lynx" to "atarilynx", "atarilynx" to "atarilynx",
    "neogeo" to "neogeo", "neo geo" to "neogeo", "neogeo cd" to "neogeocd",
    "neo geo cd" to "neogeocd", "neo geo pocket color" to "ngpc", "ngpc" to "ngpc",
    "colecovision" to "colecovision", "intellivision" to "intellivision",
    "3do" to "3do", "pc engine" to "pcengine", "turbografx-16" to "tg16",
    "tg16" to "tg16", "pc engine cd" to "pcenginecd", "pc-fx" to "pcfx",
    "supergrafx" to "supergrafx", "wonderswan" to "wonderswan",
    "wonderswan color" to "wonderswancolor", "wonderswancolor" to "wonderswancolor",
    "arcade" to "arcade", "mame" to "arcade", "thor" to "thor"
)

@Composable
fun ConsoleIcon(system: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val key = system.trim().lowercase().replace('_', ' ').replace('-', ' ')
    val fileName = consoleIconAliases[key] ?: consoleIconAliases.entries.sortedByDescending { it.key.length }
        .firstOrNull { key.contains(it.key.replace('-', ' ')) }?.value
    val bitmap = remember(fileName) {
        fileName?.let { name ->
            runCatching {
                context.assets.open("console_icons/$name.png").use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        }
    }
    if (bitmap != null) {
        Image(bitmap = bitmap.asImageBitmap(), contentDescription = "Icono de $system",
            modifier = modifier, contentScale = ContentScale.Fit)
    } else {
        Text(system.take(8).uppercase(), modifier = modifier, color = Color(0xFF66C0F4), fontSize = 20.sp)
    }
}
