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
    data class Repository(val owner: String, val name: String, var branch: String = "main")

    fun parseRepository(input: String): Repository {
        val clean = input.trim().removeSuffix(".git").trimEnd('/')
        val uri = URL(if (clean.startsWith("http")) clean else "https://github.com/$clean")
        require(uri.host.equals("github.com", true)) { "El enlace debe ser de github.com" }
        val parts = uri.path.trim('/').split('/')
        require(parts.size >= 2) { "Usa un enlace como https://github.com/usuario/repositorio" }
        return Repository(parts[0], parts[1])
    }

    fun listJsonlFiles(repo: Repository): List<JsonlFile> {
        val metadata = getJson("https://api.github.com/repos/${repo.owner}/${repo.name}")
        repo.branch = metadata.optString("default_branch").ifBlank { repo.branch }
        val tree = getJson("https://api.github.com/repos/${repo.owner}/${repo.name}/git/trees/${repo.branch}?recursive=1")
        if (tree.optBoolean("truncated")) throw IllegalStateException("GitHub truncó el listado del repositorio; prueba con uno más pequeño.")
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

    fun importFiles(repo: Repository, selected: List<JsonlFile>, onProgress: (Progress) -> Unit): List<Game> {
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
                val code = connection.responseCode
                if (code !in 200..299) throw IllegalStateException("No se pudo leer ${file.path} (HTTP $code)")
                connection.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        val game = runCatching { parseEntry(line, file) }.getOrNull()
                        if (game != null) {
                            games[game.stableId] = game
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
        return games.values.toList()
    }

    private fun parseEntry(line: String, source: JsonlFile): Game? {
        if (line.isBlank()) return null
        val json = JSONObject(line.replace("\\:", ":"))
        if (json.optString("type") != "file") return null
        val urls = json.optJSONArray("urls") ?: return null
        if (urls.length() == 0) return null
        val downloadUrl = urls.optJSONObject(0)?.optString("u").orEmpty()
            .replace("\\:", ":").trim()
        if (!downloadUrl.startsWith("http://") && !downloadUrl.startsWith("https://")) return null

        // Preserve the complete encoded path after /download/, including nested folders.
        val rawPath = runCatching { URL(downloadUrl).toURI().rawPath }.getOrNull().orEmpty()
        val relativeDownloadPath = rawPath.substringAfter("/download/", "").takeIf { it.isNotBlank() }
            ?: rawPath.substringAfterLast('/').takeIf { it.isNotBlank() } ?: return null
        val safeRelativePath = relativeDownloadPath.split('/').joinToString("/") { segment ->
            require(segment.isNotBlank() && segment != "." && segment != "..")
            segment.replace(Regex("[\\\\\\u0000-\\u001F]"), "_")
        }
        val extension = safeRelativePath.substringAfterLast('.', "").lowercase()
        if (extension.isBlank()) return null
        val system = source.name.substringBeforeLast('.', source.name).ifBlank { "Unknown system" }
        val filename = safeRelativePath.substringAfterLast('/')
        val title = json.optString("n").ifBlank { filename.substringBeforeLast('.').replace('_', ' ') }
        val systemDirectory = File(File(context.filesDir, "fake_roms"), system.replace(Regex("[^A-Za-z0-9._-]"), "_"))
        val root = systemDirectory.canonicalFile
        val target = File(systemDirectory, safeRelativePath).canonicalFile
        require(target.path.startsWith(root.path + File.separator)) { "Ruta de Fake ROM no válida" }
        target.parentFile?.mkdirs()
        // Store the literal Markdown link expected by this Fake ROM format.
        target.writeText("[$downloadUrl]($downloadUrl)", Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target).toString()
        val stableId = MessageDigest.getInstance("SHA-256")
            .digest("$system|$safeRelativePath".lowercase().toByteArray())
            .joinToString("") { "%02x".format(it) }
        return Game(stableId = stableId, title = title, system = system, extension = extension,
            fakeRomUri = uri, downloadUrl = downloadUrl)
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
