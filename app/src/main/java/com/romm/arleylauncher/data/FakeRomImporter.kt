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
 * Imports text-based Fake ROMs recursively. Files ending in .zip may either
 * be Fake ROM text files containing a download URL or real ZIP archives
 * containing Fake ROM text files. Archives are read in place.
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

        // A .zip file whose contents start with a URL is a Fake ROM text file,
        // not an archive. Count it as one item in the progress indicator.
        val zipFiles = files.filter { it.first.name.orEmpty().endsWith(".zip", true) }
        val fakeRomZipFiles = zipFiles.filter { readFakeRomText(it.first) != null }
        val actualArchives = zipFiles - fakeRomZipFiles.toSet()
        val zipEntryCounts = actualArchives.sumOf { countZipEntries(it.first) }
        val normalFileCount = files.count { !it.first.name.orEmpty().endsWith(".zip", true) }
        val total = (normalFileCount + fakeRomZipFiles.size + zipEntryCounts).coerceAtLeast(1)

        var processed = 0
        var imported = 0
        val found = linkedMapOf<String, Game>()

        fun report() = onProgress(Progress(processed, total, imported))

        for ((file, systemPath) in files) {
            val name = file.name ?: continue
            val system = systemPath.ifBlank { "Unknown system" }

            if (name.endsWith(".zip", true)) {
                // First check whether this is actually a text-based Fake ROM
                // with a .zip extension. The emulator expects this URL file.
                val fakeRomText = readFakeRomText(file)
                if (fakeRomText != null) {
                    parseFakeRom(name, fakeRomText, system, file.uri.toString())?.let {
                        found[it.stableId] = it
                        imported++
                    }
                    processed++
                    report()
                    continue
                }

                // Otherwise treat it as a real ZIP archive containing Fake ROM files.
                runCatching {
                    context.contentResolver.openInputStream(file.uri)?.use { input ->
                        ZipInputStream(input).use { zip ->
                            while (true) {
                                val entry = zip.nextEntry ?: break
                                if (!entry.isDirectory) {
                                    val entryName = entry.name.substringAfterLast('/')
                                    val entrySystem = systemPath.ifBlank {
                                        entry.name.substringBeforeLast('/', "").substringBefore('/')
                                    }.ifBlank { "Unknown system" }
                                    val bytes = ByteArrayOutputStream()
                                    zip.copyTo(bytes)
                                    val contentBytes = bytes.toByteArray()
                                    parseFakeRom(
                                        entryName,
                                        contentBytes.toString(Charsets.UTF_8),
                                        entrySystem,
                                        cacheFakeRom(entryName, contentBytes)
                                    )?.let {
                                        found[it.stableId] = it
                                        imported++
                                    }
                                }
                                processed++
                                report()
                                zip.closeEntry()
                            }
                        }
                    }
                }
            } else {
                val text = readFakeRomText(file, requireUrl = false)
                if (text != null) {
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

    /**
     * Returns text when the file begins with an HTTP(S) URL. A .zip suffix
     * does not imply that the file is a real ZIP archive in this collection.
     */
    private fun readFakeRomText(file: DocumentFile, requireUrl: Boolean = true): String? = runCatching {
        context.contentResolver.openInputStream(file.uri)?.bufferedReader(Charsets.UTF_8)?.use {
            val text = it.readText()
            val firstLine = text.lineSequence().firstOrNull()?.trim()?.removePrefix("\uFEFF").orEmpty()
            if (!requireUrl || firstLine.startsWith("https://", true) || firstLine.startsWith("http://", true)) {
                text
            } else {
                null
            }
        }
    }.getOrNull()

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
        val url = content.lineSequence().firstOrNull()?.trim()?.removePrefix("\uFEFF").orEmpty()
        if (!url.startsWith("https://", true) && !url.startsWith("http://", true)) return null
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
