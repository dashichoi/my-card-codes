package com.example.cardmanager.util

import com.example.cardmanager.repository.BackupData
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Stream image bytes separately from JSON so a library of images does not need to fit in memory. */
object ImageArchive {
    fun write(data: BackupData, store: ImageStore, output: OutputStream) {
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write(BackupJson.encode(data).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            data.quickSnippets.flatMap { it.imageNames() }.distinct().forEach { name ->
                zip.putNextEntry(ZipEntry("images/$name"))
                store.file(name).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    data class Imported(val data: BackupData, val pinned: List<String>)

    fun read(input: InputStream, store: ImageStore): Imported {
        val stream = input.buffered()
        stream.mark(4)
        val zipFile = stream.read() == 0x50 && stream.read() == 0x4b
        stream.reset()
        if (!zipFile) {
            val data = BackupJson.decode(stream.reader(Charsets.UTF_8).readText())
            require(data.quickSnippets.all { it.imageNames().isEmpty() }) { "含图片的备份请使用完整 ZIP 文件" }
            return Imported(data, emptyList())
        }
        val pinned = mutableListOf<String>()
        try {
            ZipInputStream(stream).use { zip ->
                require(zip.nextEntry?.name == "backup.json") { "备份文件缺少内容清单" }
                val data = BackupJson.decode(zip.reader(Charsets.UTF_8).readText())
                val needed = data.quickSnippets.flatMap { it.imageNames() }.toSet()
                val mapped = mutableMapOf<String, String>()
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val oldName = entry.name.removePrefix("images/")
                    if (entry.name == "images/$oldName" && oldName in needed && oldName !in mapped) {
                        val name = store.importStream(zip, true)
                        pinned += name
                        mapped[oldName] = name
                    }
                    zip.closeEntry()
                }
                require(mapped.keys.containsAll(needed)) { "备份中的图片不完整" }
                val snippets = data.quickSnippets.map { snippet ->
                    snippet.copy(imagesJson = ImageNames.encode(snippet.imageNames().map { mapped.getValue(it) }))
                }
                return Imported(data.copy(quickSnippets = snippets), pinned)
            }
        } catch (e: Exception) {
            store.unpin(pinned)
            throw e
        }
    }
}
