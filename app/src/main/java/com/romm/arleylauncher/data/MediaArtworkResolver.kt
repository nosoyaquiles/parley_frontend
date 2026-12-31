package com.romm.arleylauncher.data

import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL

/** Initial artwork provider: exact-name matches in the public Libretro thumbnails library. */
class MediaArtworkResolver {
    private val folders = mapOf(
        "nes" to "Nintendo - Nintendo Entertainment System",
        "nintendo entertainment system" to "Nintendo - Nintendo Entertainment System",
        "famicom" to "Nintendo - Nintendo Entertainment System",
        "snes" to "Nintendo - Super Nintendo Entertainment System",
        "super nintendo" to "Nintendo - Super Nintendo Entertainment System",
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
        "psx" to "Sony - PlayStation",
        "playstation" to "Sony - PlayStation",
        "psp" to "Sony - PlayStation Portable",
        "genesis" to "Sega - Mega Drive - Genesis",
        "mega drive" to "Sega - Mega Drive - Genesis",
        "megadrive" to "Sega - Mega Drive - Genesis",
        "dreamcast" to "Sega - Dreamcast",
        "atari 2600" to "Atari - 2600",
        "atari2600" to "Atari - 2600"
    )

    fun resolve(system: String, title: String): String? {
        val folder = folders[system.trim().lowercase()] ?: return null
        val encodedFolder = URLEncoder.encode(folder, "UTF-8").replace("+", "%20")
        val encodedTitle = URLEncoder.encode(title.trim(), "UTF-8").replace("+", "%20")
        val candidate = "https://thumbnails.libretro.com/$encodedFolder/Named_Boxarts/$encodedTitle.png"
        return runCatching {
            val connection = URL(candidate).openConnection() as HttpURLConnection
            connection.requestMethod = "HEAD"
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            try { if (connection.responseCode in 200..299) candidate else null }
            finally { connection.disconnect() }
        }.getOrNull()
    }
}
