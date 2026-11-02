package com.example.cardmanager.util

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest

class ImageStore(private val context: Context) {
    private val directory = File(context.filesDir, "snippet_images").apply { mkdirs() }
    private val lock = Any()
    private val pins = mutableMapOf<String, Int>()

    fun file(name: String): File {
        require(ImageNames.valid(name)) { "图片文件名无效" }
        return File(directory, name)
    }

    fun uri(name: String): Uri = FileProvider.getUriForFile(context, "${context.packageName}.images", file(name))
    fun pin(names: List<String>) = synchronized(lock) { names.forEach { pins[it] = (pins[it] ?: 0) + 1 } }
    fun unpin(names: List<String>) = synchronized(lock) {
        names.forEach { name ->
            val count = (pins[name] ?: 0) - 1
            if (count <= 0) pins.remove(name) else pins[name] = count
        }
    }

    fun import(uri: Uri): String = context.contentResolver.openInputStream(uri)?.use { importStream(it, true) }
        ?: error("无法读取图片")

    fun importStream(input: InputStream, pin: Boolean): String {
        val temp = File.createTempFile("image-", ".tmp", context.cacheDir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            temp.outputStream().use { output -> DigestInputStream(input, digest).copyTo(output) }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temp.path, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取此图片格式" }
            val ext = when (bounds.outMimeType) {
                "image/jpeg" -> "jpg"; "image/png" -> "png"; "image/webp" -> "webp"
                "image/gif" -> "gif"; "image/heif", "image/heic" -> "heic"; "image/avif" -> "avif"
                else -> error("不支持此图片格式")
            }
            val name = digest.digest().joinToString("") { "%02x".format(it) } + ".$ext"
            synchronized(lock) {
                val target = file(name)
                if (!target.exists()) check(temp.renameTo(target)) { "保存图片失败，请检查存储空间" }
                if (pin) pin(listOf(name))
            }
            return name
        } finally { temp.delete() }
    }

    fun collectUnused(live: Set<String>) = synchronized(lock) {
        directory.listFiles()?.filter { ImageNames.valid(it.name) && it.name !in live && it.name !in pins }
            ?.forEach { it.delete() }
    }
}
