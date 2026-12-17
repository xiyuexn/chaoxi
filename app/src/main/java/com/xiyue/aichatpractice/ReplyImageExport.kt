package com.xiyue.aichatpractice

import android.Manifest
import android.annotation.TargetApi
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal const val AI_REPLY_NOTICE = "本回答由AI生成，内容仅供参考，请注意甄别"

internal object ReplyImageExport {
    private const val WIDTH = 900
    private const val MARGIN = 72
    private const val MIN_HEIGHT = 536
    private const val MAX_HEIGHT = 8_192 // At 900 px wide, ARGB_8888 uses at most 28.125 MiB.
    private const val MAX_TEXT_LENGTH = 50_000 // Bound text shaping before checking the measured height.
    private const val TOO_LONG = "内容过长，无法保存为一张图片"
    private const val MIME_TYPE = "image/png"

    suspend fun saveBitmap(context: Context, bitmap: Bitmap): Unit = withContext(Dispatchers.IO) {
        require(bitmap.width > 0 && bitmap.height > 0) { "生成图片无效" }
        val filename = "AI-Generated-${UUID.randomUUID()}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveWithMediaStore(context, bitmap, filename)
        } else {
            saveToPictures(context, bitmap, filename)
        }
    }

    suspend fun saveJpeg(context: Context, bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
        require(bytes.size in 4..(16 * 1024 * 1024) && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() &&
            bytes[bytes.lastIndex - 1] == 0xFF.toByte() && bytes[bytes.lastIndex] == 0xD9.toByte()) { "生成图片无效或过大" }
        val filename = "AI-Generated-${UUID.randomUUID()}.jpg"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveJpegWithMediaStore(context, bytes, filename)
        } else {
            saveJpegToPictures(context, bytes, filename)
        }
    }

    suspend fun save(context: Context, question: String, answer: String): Unit = withContext(Dispatchers.IO) {
        require(question.length.toLong() + answer.length <= MAX_TEXT_LENGTH) { TOO_LONG }
        require(answer.isNotBlank()) { "没有可保存的回答" }
        val bitmap = render(context.getString(R.string.app_name), question, answer)
        try {
            ensureActive()
            val filename = "AI-Reply-${UUID.randomUUID()}.png"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveWithMediaStore(context, bitmap, filename)
            } else {
                saveToPictures(context, bitmap, filename)
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun render(appName: String, question: String, answer: String): Bitmap {
        val ink = Color.rgb(23, 22, 19)
        val questionLayout = textLayout(question, 36f, ink, Typeface.DEFAULT_BOLD, 8f)
        val answerLayout = textLayout(answer, 31f, ink, Typeface.DEFAULT, 10f)
        val footer = textLayout("$appName\n$AI_REPLY_NOTICE", 22f, Color.rgb(108, 104, 95), Typeface.DEFAULT, 5f)
        val questionY = 60
        val dividerY = questionY + questionLayout.height + 21
        val answerY = dividerY + 25
        val bottomPadding = 44
        val footerY = maxOf(answerY + answerLayout.height + 36, MIN_HEIGHT - bottomPadding - footer.height)
        val height = footerY + footer.height + bottomPadding
        require(height <= MAX_HEIGHT) { TOO_LONG }

        val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.rgb(249, 247, 241))
            canvas.drawLayout(questionLayout, questionY)
            val divider = Paint().apply { color = Color.rgb(215, 211, 201) }
            canvas.drawRect(MARGIN.toFloat(), dividerY.toFloat(), (WIDTH - MARGIN).toFloat(), dividerY + 1f, divider)
            canvas.drawLayout(answerLayout, answerY)
            canvas.drawLayout(footer, footerY)
            return bitmap
        } catch (failure: Throwable) {
            bitmap.recycle()
            throw failure
        }
    }

    private fun textLayout(text: String, size: Float, ink: Int, font: Typeface, spacing: Float): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = size
            color = ink
            typeface = font
        }
        val builder = StaticLayout.Builder.obtain(text, 0, text.length, paint, WIDTH - 2 * MARGIN)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.LTR)
            .setIncludePad(true)
            .setLineSpacing(spacing, 1f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) builder.setUseLineSpacingFromFallbacks(true)
        return builder.build()
    }

    private fun Canvas.drawLayout(layout: StaticLayout, y: Int) {
        val checkpoint = save()
        translate(MARGIN.toFloat(), y.toFloat())
        layout.draw(this)
        restoreToCount(checkpoint)
    }

    @TargetApi(Build.VERSION_CODES.Q)
    private suspend fun saveJpegWithMediaStore(context: Context, bytes: ByteArray, filename: String) {
        val resolver = context.contentResolver
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("无法创建相册图片")
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("无法打开相册图片")
            output.use { it.write(bytes) }
            currentCoroutineContext().ensureActive()
            val published = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            if (resolver.update(uri, published, null, null) != 1) throw IOException("无法发布相册图片")
        } catch (failure: Throwable) {
            try { resolver.delete(uri, null, null) } catch (cleanupFailure: Exception) { failure.addSuppressed(cleanupFailure) }
            throw failure
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun saveJpegToPictures(context: Context, bytes: ByteArray, filename: String) {
        if (context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("请先授予存储权限")
        }
        val pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        if (!pictures.isDirectory && !pictures.mkdirs() && !pictures.isDirectory) throw IOException("无法创建 Pictures 目录")
        val file = File(pictures, filename)
        val pending = File.createTempFile(".ai-generated-", ".tmp", pictures)
        try {
            pending.outputStream().use { it.write(bytes) }
            currentCoroutineContext().ensureActive()
            if (!pending.renameTo(file)) throw IOException("无法保存图片到 Pictures")
        } finally {
            if (pending.exists()) pending.delete()
        }
        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("image/jpeg"), null)
    }

    @TargetApi(Build.VERSION_CODES.Q)
    private suspend fun saveWithMediaStore(context: Context, bitmap: Bitmap, filename: String) {
        val resolver = context.contentResolver
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
            put(MediaStore.MediaColumns.MIME_TYPE, MIME_TYPE)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("无法创建相册图片")
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("无法打开相册图片")
            output.use { bitmap.writePng(it) }
            currentCoroutineContext().ensureActive()
            val published = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            if (resolver.update(uri, published, null, null) != 1) throw IOException("无法发布相册图片")
        } catch (failure: Throwable) {
            try {
                resolver.delete(uri, null, null)
            } catch (cleanupFailure: Exception) {
                failure.addSuppressed(cleanupFailure)
            }
            throw failure
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun saveToPictures(context: Context, bitmap: Bitmap, filename: String) {
        if (context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("请先授予存储权限")
        }
        val pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        if (!pictures.isDirectory && !pictures.mkdirs() && !pictures.isDirectory) {
            throw IOException("无法创建 Pictures 目录")
        }
        val file = File(pictures, filename)
        val pending = File.createTempFile(".ai-reply-", ".tmp", pictures)
        try {
            pending.outputStream().use { bitmap.writePng(it) }
            currentCoroutineContext().ensureActive()
            if (!pending.renameTo(file)) throw IOException("无法保存图片到 Pictures")
        } finally {
            if (pending.exists()) pending.delete()
        }
        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(MIME_TYPE), null)
    }

    private fun Bitmap.writePng(output: OutputStream) {
        if (!compress(Bitmap.CompressFormat.PNG, 100, output)) throw IOException("PNG 编码失败")
    }
}
