package com.romm.arleylauncher.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.core.content.FileProvider
import java.io.File
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Imports text-based Fake ROMs recursively. ZIP archives are read in place;
 * they are never extracted to or managed by Parley.
 */
class FakeRomImporter(private val context: Context) {
    data class Progress(val processed: Int, val total: Int, val imported: Int)

    suspend fun importTree(
        treeUri: Uri,
        dao: GameDao,
        onProgress: (Progress) -> Unit = {}
    ): Int {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return 0
        val files = mutableListOf<Pair<DocumentFile, String>>()
        collectFiles(root, "", files)

        val zipEntryCounts = files.filter { it.first.name.orEmpty().endsWith(".zip", true) }
            .sumOf { countZipEntries(it.first) }
        val normalFileCount = files.count { !it.first.name.orEmpty().endsWith(".zip", true) }
        val total = (normalFileCount + zipEntryCounts).coerceAtLeast(1)
        var processed = 0
        var imported = 0
        val found = linkedMapOf<String, Game>()

        fun report() = onProgress(Progress(processed, total, imported))

        for ((file, systemPath) in files) {
            val name = file.name ?: continue
            if (name.endsWith(".zip", true)) {
                runCatching {
                    context.contentResolver.openInputStream(file.uri)?.use { input ->
                        ZipInputStream(input).use { zip ->
                            while (true) {
                                val entry = zip.nextEntry ?: break
                                if (!entry.isDirectory) {
                                    val entryName = entry.name.substringAfterLast('/')
                                    val system = systemPath.ifBlank {
                                        entry.name.substringBeforeLast('/', "").substringBefore('/')
                                    }.ifBlank { "Unknown system" }
                                    val bytes = ByteArrayOutputStream()
                                    zip.copyTo(bytes)
                                    parseFakeRom(entryName, bytes.toByteArray().toString(Charsets.UTF_8), system, cacheFakeRom(entryName, bytes.toByteArray()))
                                        ?.let { found[it.stableId] = it; imported++ }
                                }
                                processed++
                                report()
                                zip.closeEntry()
                            }
                        }
                    }
                }
            } else {
                val text = runCatching {
                    context.contentResolver.openInputStream(file.uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
                if (text != null) {
                    val system = systemPath.ifBlank { "Unknown system" }
                    parseFakeRom(name, text, system, file.uri.toString())?.let {
                        found[it.stableId] = it
                        imported++
                    }
                }
                processed++
                report()
            }
        }

        if (found.isNotEmpty()) dao.upsertAll(found.values.toList())
        onProgress(Progress(total, total, imported))
        return imported
    }

    private fun collectFiles(
        directory: DocumentFile,
        relative: String,
        result: MutableList<Pair<DocumentFile, String>>
    ) {
        directory.listFiles().forEach { child ->
            val name = child.name ?: return@forEach
            if (child.isDirectory) {
                val next = if (relative.isBlank()) name else "$relative/$name"
                collectFiles(child, next, result)
            } else if (child.isFile) {
                // The first directory below the selected root identifies the system.
                val system = relative.substringBefore('/').ifBlank { "Unknown system" }
                result += child to system
            }
        }
    }

    private fun countZipEntries(file: DocumentFile): Int = runCatching {
        context.contentResolver.openInputStream(file.uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                var count = 0
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory) count++
                    zip.closeEntry()
                }
                count
            }
        } ?: 0
    }.getOrDefault(0)

    private fun cacheFakeRom(name: String, bytes: ByteArray): String {
        val directory = File(context.filesDir, "fake_roms").apply { mkdirs() }
        val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val target = File(directory, "${System.nanoTime()}_$safeName")
        target.writeBytes(bytes)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target).toString()
    }

    private fun parseFakeRom(name: String, content: String, system: String, sourceUri: String): Game? {
        val url = content.lineSequence().firstOrNull()?.trim().orEmpty()
        if (!url.startsWith("https://") && !url.startsWith("http://")) return null
        val extension = name.substringAfterLast('.', "").lowercase()
        if (extension.isBlank()) return null
        val title = name.substringBeforeLast('.', name).replace('_', ' ').trim()
        val stableId = sha256("${system.lowercase()}|${title.lowercase()}")
        return Game(
            stableId = stableId,
            title = title,
            system = system,
            extension = extension,
            fakeRomUri = sourceUri,
            downloadUrl = url
        )
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
}
