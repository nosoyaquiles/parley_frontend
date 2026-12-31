package com.romm.arleylauncher.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.security.MessageDigest

/** Reads text-based Fake ROM files. Folder names are treated as system names. */
class FakeRomImporter(private val context: Context) {
    suspend fun importTree(treeUri: Uri, dao: GameDao): Int {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return 0
        val found = mutableListOf<Game>()
        for (systemFolder in root.listFiles().filter { it.isDirectory }) {
            val system = systemFolder.name ?: "Unknown system"
            for (file in systemFolder.listFiles().filter { it.isFile }) {
                val name = file.name ?: continue
                val extension = name.substringAfterLast('.', "").lowercase()
                if (extension.isBlank()) continue
                val url = runCatching {
                    context.contentResolver.openInputStream(file.uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText().trim() }
                }.getOrNull()?.lineSequence()?.firstOrNull()?.trim().orEmpty()
                if (!url.startsWith("https://") && !url.startsWith("http://")) continue
                val title = name.substringBeforeLast('.', name).replace('_', ' ').trim()
                val stableId = sha256("${system.lowercase()}|${title.lowercase()}")
                found += Game(stableId = stableId, title = title, system = system, extension = extension,
                    fakeRomUri = file.uri.toString(), downloadUrl = url)
            }
        }
        if (found.isNotEmpty()) dao.upsertAll(found)
        return found.size
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
}
