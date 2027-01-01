package com.romm.arleylauncher.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.core.content.FileProvider
import java.io.File
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

class FakeRomImporter(private val context: Context) {
    data class Progress(val processed: Int, val total: Int, val imported: Int, val currentPath: String)

    suspend fun importTree(treeUri: Uri, dao: GameDao, onProgress: (Progress) -> Unit = {}): Int {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return 0
        val files = mutableListOf<Pair<DocumentFile, String>>()
        collectFiles(root, "", files)
        val zipFiles = files.filter { it.first.name.orEmpty().endsWith(".zip", true) }
        val fakeRomZipFiles = zipFiles.filter { readFakeRomText(it.first) != null }
        val actualArchives = zipFiles - fakeRomZipFiles.toSet()
        val zipEntryCounts = actualArchives.sumOf { countZipEntries(it.first) }
        val normalFileCount = files.count { !it.first.name.orEmpty().endsWith(".zip", true) }
        val total = (normalFileCount + fakeRomZipFiles.size + zipEntryCounts).coerceAtLeast(1)
        var processed = 0
        var imported = 0
        val found = linkedMapOf<String, Game>()
        fun report(path: String) = onProgress(Progress(processed, total, imported, path))

        for ((file, systemPath) in files) {
            val name = file.name ?: continue
            val system = systemPath.ifBlank { "Unknown system" }
            report("$systemPath/$name")
            if (name.endsWith(".zip", true)) {
                val fakeRomText = readFakeRomText(file)
                if (fakeRomText != null) {
                    parseFakeRom(name, fakeRomText, system, file.uri.toString())?.let {
                        found[it.stableId] = it
                        imported++
                    }
                    processed++
                    report("$systemPath/$name")
                    continue
                }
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
                                    parseFakeRom(entryName, contentBytes.toString(Charsets.UTF_8), entrySystem,
                                        cacheFakeRom(entryName, contentBytes))?.let {
                                        found[it.stableId] = it
                                        imported++
                                    }
                                }
                                processed++
                                report("${file.name} → ${entry.name}")
                                zip.closeEntry()
                            }
                        }
                    }
                }
            } else {
                val text = readFakeRomText(file, requireUrl = false)
                if (text != null) parseFakeRom(name, text, system, file.uri.toString())?.let {
                    found[it.stableId] = it
                    imported++
                }
                processed++
                report(file.uri.toString())
            }
        }
        if (found.isNotEmpty()) dao.upsertAll(found.values.toList())
        onProgress(Progress(total, total, imported, "Importación local terminada"))
        return imported
    }

    private fun collectFiles(directory: DocumentFile, relative: String, result: MutableList<Pair<DocumentFile, String>>) {
        directory.listFiles().forEach { child ->
            val name = child.name ?: return@forEach
            if (child.isDirectory) {
                val next = if (relative.isBlank()) name else "$relative/$name"
                collectFiles(child, next, result)
            } else if (child.isFile) {
                result += child to relative.substringBefore('/').ifBlank { "Unknown system" }
            }
        }
    }

    private fun readFakeRomText(file: DocumentFile, requireUrl: Boolean = true): String? = runCatching {
        context.contentResolver.openInputStream(file.uri)?.bufferedReader(Charsets.UTF_8)?.use {
            val text = it.readText()
            if (!requireUrl || extractDownloadUrl(text) != null) text else null
        }
    }.getOrNull()

    private fun extractDownloadUrl(content: String): String? {
        val firstLine = content.lineSequence().firstOrNull()?.trim()?.removePrefix("\uFEFF").orEmpty()
        val markdown = Regex("^\\[(https?://[^\\]]+)\\]\\((https?://[^)]+)\\)$").matchEntire(firstLine)
        val url = markdown?.groupValues?.get(2) ?: firstLine
        return url.takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) }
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
        val url = extractDownloadUrl(content) ?: return null
        val extension = name.substringAfterLast('.', "").lowercase()
        if (extension.isBlank()) return null
        val title = name.substringBeforeLast('.', name).replace('_', ' ').trim()
        val stableId = sha256("${system.lowercase()}|${title.lowercase()}")
        return Game(stableId = stableId, title = title, system = system, extension = extension,
            fakeRomUri = sourceUri, downloadUrl = url)
    }
    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
}
