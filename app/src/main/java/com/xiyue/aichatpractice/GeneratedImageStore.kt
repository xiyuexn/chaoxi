package com.xiyue.aichatpractice

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object GeneratedImageStore {
    private const val DIRECTORY = "generated-images"
    private const val MAX_IMAGE_BYTES = 16L * 1024 * 1024
    private val SAFE_NAME = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-5][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}\\.jpg$")

    suspend fun save(context: Context, bytes: ByteArray): String = withContext(Dispatchers.IO) {
        require(bytes.isNotEmpty() && bytes.size <= MAX_IMAGE_BYTES) { "生成图片无效或过大" }
        require(bytes.size >= 4 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() &&
            bytes[bytes.lastIndex - 1] == 0xFF.toByte() && bytes[bytes.lastIndex] == 0xD9.toByte()) {
            "生成图片格式无效"
        }
        val directory = File(context.filesDir, DIRECTORY)
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("无法创建生成图片目录")
        }
        val name = "${UUID.randomUUID()}.jpg"
        val target = safeFile(context, name) ?: throw IOException("生成图片路径无效")
        val temporary = File(directory, ".$name.tmp")
        try {
            temporary.outputStream().use { it.write(bytes) }
            if (!temporary.renameTo(target)) throw IOException("无法保存生成图片")
        } finally {
            if (temporary.exists()) temporary.delete()
        }
        name
    }

    suspend fun decodePreview(context: Context, reference: String, maxDimension: Int = 1600): Bitmap? =
        withContext(Dispatchers.IO) {
            val file = resolve(context, reference) ?: return@withContext null
            if (!file.isFile || file.length() <= 0L || file.length() > MAX_IMAGE_BYTES) return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
            var sample = 1
            while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) sample *= 2
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        }

    suspend fun read(context: Context, reference: String): ByteArray = withContext(Dispatchers.IO) {
        val file = resolve(context, reference) ?: throw IOException("生成图片文件不存在")
        if (!file.isFile || file.length() !in 1..MAX_IMAGE_BYTES) throw IOException("生成图片文件无效或过大")
        file.readBytes().also { bytes ->
            if (bytes.size < 4 || bytes[0] != 0xFF.toByte() || bytes[1] != 0xD8.toByte() ||
                bytes[bytes.lastIndex - 1] != 0xFF.toByte() || bytes[bytes.lastIndex] != 0xD9.toByte()) {
                throw IOException("生成图片文件格式无效")
            }
        }
    }

    fun resolve(context: Context, reference: String): File? {
        if (reference.isBlank()) return null
        if (SAFE_NAME.matches(reference)) return safeFile(context, reference)?.takeIf { it.isFile }

        // Compatibility for histories written by the short-lived absolute-path implementation:
        // only accept a UUID JPEG that canonicalizes inside our own private generated-images directory.
        val legacy = runCatching { File(reference).canonicalFile }.getOrNull() ?: return null
        if (!legacy.isAbsolute || !SAFE_NAME.matches(legacy.name)) return null
        val expectedParent = runCatching { File(context.filesDir, DIRECTORY).canonicalFile }.getOrNull() ?: return null
        return legacy.takeIf { it.parentFile == expectedParent && it.isFile }
    }

    fun delete(context: Context, reference: String) {
        resolve(context, reference)?.delete()
    }

    private fun safeFile(context: Context, name: String): File? {
        if (!SAFE_NAME.matches(name)) return null
        val directory = runCatching { File(context.filesDir, DIRECTORY).canonicalFile }.getOrNull() ?: return null
        val candidate = runCatching { File(directory, name).canonicalFile }.getOrNull() ?: return null
        return candidate.takeIf { it.parentFile == directory }
    }
}
