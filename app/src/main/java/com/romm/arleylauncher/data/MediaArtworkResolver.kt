package com.romm.arleylauncher.data

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Finds exact box-art matches in the Libretro thumbnails collection.
 * Tries common title variants so punctuation/region tags don't block a match.
 */
class MediaArtworkResolver {
    private val folders = mapOf(
        "nes" to "Nintendo - Nintendo Entertainment System",
        "famicom" to "Nintendo - Nintendo Entertainment System",
        "nintendo entertainment system" to "Nintendo - Nintendo Entertainment System",
        "snes" to "Nintendo - Super Nintendo Entertainment System",
        "super nintendo" to "Nintendo - Super Nintendo Entertainment System",
        "super famicom" to "Nintendo - Super Nintendo Entertainment System",
        "gb" to "Nintendo - Game Boy",
        "game boy" to "Nintendo - Game Boy",
        "gbc" to "Nintendo - Game Boy Color",
        "game boy color" to "Nintendo - Game Boy Color",
        "gba" to "Nintendo - Game Boy Advance",
        "game boy advance" to "Nintendo - Game Boy Advance",
        "n64" to "Nintendo - Nintendo 64",
        "nintendo 64" to "Nintendo - Nintendo 64",
        "nds" to "Nintendo - Nintendo DS",
        "nintendo ds" to "Nintendo - Nintendo DS",
        "3ds" to "Nintendo - Nintendo 3DS",
        "n3ds" to "Nintendo - Nintendo 3DS",
        "gamecube" to "Nintendo - GameCube",
        "gc" to "Nintendo - GameCube",
        "wii" to "Nintendo - Wii",
        "wiiu" to "Nintendo - Wii U",
        "wii u" to "Nintendo - Wii U",
        "switch" to "Nintendo - Nintendo Switch",
        "psx" to "Sony - PlayStation",
        "ps1" to "Sony - PlayStation",
        "playstation" to "Sony - PlayStation",
        "ps2" to "Sony - PlayStation 2",
        "ps3" to "Sony - PlayStation 3",
        "psp" to "Sony - PlayStation Portable",
        "psvita" to "Sony - PlayStation Vita",
        "ps vita" to "Sony - PlayStation Vita",
        "genesis" to "Sega - Mega Drive - Genesis",
        "mega drive" to "Sega - Mega Drive - Genesis",
        "megadrive" to "Sega - Mega Drive - Genesis",
        "dreamcast" to "Sega - Dreamcast",
        "saturn" to "Sega - Saturn",
        "master system" to "Sega - Master System - Mark III",
        "mastersystem" to "Sega - Master System - Mark III",
        "game gear" to "Sega - Game Gear",
        "gamegear" to "Sega - Game Gear",
        "sega cd" to "Sega - Mega-CD - Sega CD",
        "megacd" to "Sega - Mega-CD - Sega CD",
        "32x" to "Sega - 32X",
        "sega 32x" to "Sega - 32X",
        "sg-1000" to "Sega - SG-1000",
        "atari 2600" to "Atari - 2600",
        "atari2600" to "Atari - 2600",
        "atari 5200" to "Atari - 5200",
        "atari5200" to "Atari - 5200",
        "atari 7800" to "Atari - 7800",
        "atari7800" to "Atari - 7800",
        "jaguar" to "Atari - Jaguar",
        "atarijaguar" to "Atari - Jaguar",
        "lynx" to "Atari - Lynx",
        "atarilynx" to "Atari - Lynx",
        "neogeo" to "SNK - Neo Geo",
        "neo geo" to "SNK - Neo Geo",
        "neogeocd" to "SNK - Neo Geo CD",
        "neo geo cd" to "SNK - Neo Geo CD",
        "ngpc" to "SNK - Neo Geo Pocket Color",
        "colecovision" to "Coleco - ColecoVision",
        "intellivision" to "Mattel - Intellivision",
        "3do" to "The 3DO Company - 3DO",
        "pcengine" to "NEC - PC Engine - TurboGrafx 16",
        "pc engine" to "NEC - PC Engine - TurboGrafx 16",
        "tg16" to "NEC - PC Engine - TurboGrafx 16",
        "pcenginecd" to "NEC - PC Engine CD - TurboGrafx-CD",
        "pcfx" to "NEC - PC-FX",
        "supergrafx" to "NEC - PC Engine SuperGrafx",
        "wonderswan" to "Bandai - WonderSwan",
        "wonderswancolor" to "Bandai - WonderSwan Color",
        "arcade" to "MAME",
        "mame" to "MAME"
    )

    fun resolve(system: String, title: String): String? {
        val normalizedSystem = system.trim().lowercase(Locale.ROOT)
        val folder = folders[normalizedSystem] ?: folders.entries.sortedByDescending { it.key.length }
            .firstOrNull { normalizedSystem.contains(it.key) }?.value ?: return null
        val encodedFolder = encode(folder)
        for (candidateTitle in titleCandidates(title)) {
            val candidate = "https://thumbnails.libretro.com/$encodedFolder/Named_Boxarts/${encode(candidateTitle)}.png"
            val exists = runCatching {
                val connection = URL(candidate).openConnection() as HttpURLConnection
                connection.requestMethod = "HEAD"
                connection.connectTimeout = 3500
                connection.readTimeout = 3500
                try { connection.responseCode in 200..299 }
                finally { connection.disconnect() }
            }.getOrDefault(false)
            if (exists) return candidate
        }
        return null
    }

    private fun titleCandidates(title: String): List<String> {
        val original = title.trim().removeSuffix(".zip").removeSuffix(".7z")
        val withoutTags = original.replace(Regex("\\s*[\\[(].*?[\\])]\\s*"), "").trim()
        val noPunctuation = original.replace(Regex("[:!?]+"), "").replace(Regex("\\s+"), " ").trim()
        return listOf(original, withoutTags, noPunctuation)
            .filter { it.isNotBlank() }.distinct()
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
