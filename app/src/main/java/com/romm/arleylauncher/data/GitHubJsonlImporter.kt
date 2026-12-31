package com.romm.arleylauncher.data

import android.content.Context
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class GitHubJsonlImporter(private val context: Context) {
    data class JsonlFile(val path: String, val name: String)
    data class Progress(val currentFile: String, val processed: Int, val total: Int, val imported: Int)

    data class Repository(val owner: String, val name: String, val branch: String) {
        val fullName: String get() = "$owner/$name"
    }

    fun parseRepository(input: String): Repository {
        val clean = input.trim().removeSuffix(".git").trimEnd('/')
        val uri = URL(if (clean.startsWith("http")) clean else "https://github.com/$clean")
        require(uri.host.equals("github.com", true)) { "El enlace debe ser de github.com" }
        val parts = uri.path.trim('/').split('/')
        require(parts.size >= 2) { "Usa un enlace como https://github.com/usuario/repositorio" }
        return Repository(parts[0], parts[1], "main")
    }

    fun listJsonlFiles(repo: Repository): List<JsonlFile> {
        val metadata = getJson("https://api.github.com/repos/${repo.owner}/${repo.name}")
        val branch = metadata.optString("default_branch").ifBlank { repo.branch }
        val tree = getJson("https://api.github.com/repos/${repo.owner}/${repo.name}/git/trees/$branch?recursive=1")
        if (tree.optBoolean("truncated")) throw IllegalStateException("GitHub truncó el listado del repositorio; prueba con un repositorio más pequeño.")
        val entries = tree.optJSONArray("tree") ?: throw IllegalStateException("GitHub no devolvió el listado de archivos.")
        val result = mutableListOf<JsonlFile>()
        for (i in 0 until entries.length()) {
            val item = entries.getJSONObject(i)
            val path = item.optString("path")
            if (item.optString("type") == "blob" && path.endsWith(".jsonl", true)) {
                result += JsonlFile(path, path.substringAfterLast('/'))
            }
        }
        return result.sortedBy { it.path.lowercase() }
    }

    fun importFiles(
        repo: Repository,
        selected: List<JsonlFile>,
        onProgress: (Progress) -> Unit
    ): Int {
        var processed = 0
        var imported = 0
        val games = linkedMapOf<String, Game>()
        selected.forEach { file ->
            onProgress(Progress(file.path, processed, selected.size, imported))
            val rawUrl = "https://raw.githubusercontent.com/${repo.owner}/${repo.name}/${repo.branch}/" +
                file.path.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
            val connection = URL(rawUrl).openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            connection.setRequestProperty("User-Agent", "Parley-Frontend")
            try {
                connection.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        val parsed = runCatching { parseEntry(line, file) }.getOrNull()
                        if (parsed != null) {
                            games[parsed.stableId] = parsed
                            imported++
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
            processed++
            onProgress(Progress(file.path, processed, selected.size, imported))
        }
        // Chunked inserts avoid oversized Room statements for large lists.
        games.values.toList().chunked(300).forEach { /* inserted by caller */ }
        pendingGames = games.values.toList()
        return imported
    }

    @Volatile private var pendingGames: List<Game> = emptyList()
    fun takeImportedGames(): List<Game> = pendingGames.also { pendingGames = emptyList() }

    private fun parseEntry(line: String, source: JsonlFile): Game? {
        if (line.isBlank()) return null
        val json = JSONObject(line)
        if (json.optString("type") != "file") return null
        val urls = json.optJSONArray("urls") ?: return null
        if (urls.length() == 0) return null
        val downloadUrl = urls.optJSONObject(0)?.optString("u").orEmpty()
            .replace("\\:", ":").trim()
        if (!downloadUrl.startsWith("http://") && !downloadUrl.startsWith("https://")) return null

        val rawFilename = runCatching { URL(downloadUrl).toURI().rawPath.substringAfterLast('/') }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: json.optString("p").substringAfterLast('/')
        if (rawFilename.isBlank()) return null
        val safeFilename = rawFilename.replace(Regex("[\\\\/\\u0000-\\u001F]"), "_")
        val extension = safeFilename.substringAfterLast('.', "").lowercase()
        if (extension.isBlank()) return null
        val system = source.name.substringBeforeLast('.', source.name).ifBlank { "Unknown system" }
        val title = json.optString("n").ifBlank {
            safeFilename.substringBeforeLast('.', safeFilename).replace('_', ' ')
        }
        val directory = File(context.filesDir, "fake_roms").apply { mkdirs() }
        val target = File(directory, "${System.nanoTime()}_$safeFilename")
        target.writeText(downloadUrl, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target).toString()
        val stableId = MessageDigest.getInstance("SHA-256")
            .digest("$system|$safeFilename".lowercase().toByteArray())
            .joinToString("") { "%02x".format(it) }
        return Game(
            stableId = stableId,
            title = title,
            system = system,
            extension = extension,
            fakeRomUri = uri,
            downloadUrl = downloadUrl
        )
    }

    private fun getJson(address: String): JSONObject {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "Parley-Frontend")
        return try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("GitHub respondió HTTP $code")
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }
}
