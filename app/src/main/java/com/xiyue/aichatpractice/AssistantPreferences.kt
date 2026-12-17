package com.xiyue.aichatpractice

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import java.io.ByteArrayOutputStream
import java.io.IOException

internal enum class ThemeMode { SYSTEM, LIGHT, DARK }

internal enum class ReplyLanguage { CHINESE, ENGLISH }

internal enum class ContextMode { AUTO_1M, PRIORITY_1M, COMPAT_32K }

internal enum class FontSize { SMALL, MEDIUM, LARGE, EXTRA_LARGE }

internal data class UserProfile(val name: String = "", val avatar: Bitmap? = null)

internal class AssistantPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("assistant_preferences", Context.MODE_PRIVATE)

    private companion object {
        const val MAX_BACKGROUND_BYTES = 1_500_000
    }

    fun loadReplyMode(): Boolean = preferences.getBoolean("use_deepseek", false)

    fun saveReplyMode(useDeepSeek: Boolean): Boolean = preferences.edit().putBoolean("use_deepseek", useDeepSeek).commit()

    fun loadThemeMode(): ThemeMode = runCatching {
        ThemeMode.valueOf(preferences.getString("theme_mode", null) ?: ThemeMode.SYSTEM.name)
    }.getOrDefault(ThemeMode.SYSTEM)

    fun saveThemeMode(mode: ThemeMode): Boolean = preferences.edit().putString("theme_mode", mode.name).commit()

    fun loadReplyLanguage(): ReplyLanguage = runCatching {
        ReplyLanguage.valueOf(preferences.getString("reply_language", null) ?: ReplyLanguage.CHINESE.name)
    }.getOrDefault(ReplyLanguage.CHINESE)

    fun saveReplyLanguage(language: ReplyLanguage): Boolean =
        preferences.edit().putString("reply_language", language.name).commit()

    fun loadContextMode(): ContextMode = runCatching {
        ContextMode.valueOf(preferences.getString("context_mode", null) ?: ContextMode.AUTO_1M.name)
    }.getOrDefault(ContextMode.AUTO_1M)

    fun saveContextMode(mode: ContextMode): Boolean =
        preferences.edit().putString("context_mode", mode.name).commit()

    fun loadFontSize(): FontSize = runCatching {
        FontSize.valueOf(preferences.getString("font_size", null) ?: FontSize.MEDIUM.name)
    }.getOrDefault(FontSize.MEDIUM)

    fun saveFontSize(size: FontSize): Boolean =
        preferences.edit().putString("font_size", size.name).commit()

    fun loadChatBackground(): Bitmap? = preferences.getString("custom_chat_background", null)?.let { encoded ->
        runCatching {
            val bytes = Base64.decode(encoded, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    fun saveChatBackground(bitmap: Bitmap?): Boolean {
        val editor = preferences.edit()
        if (bitmap == null) editor.remove("custom_chat_background")
        else {
            val output = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)) return false
            if (output.size() > MAX_BACKGROUND_BYTES) return false
            editor.putString("custom_chat_background", Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP))
        }
        return editor.commit()
    }

    fun loadProfile(): UserProfile {
        val avatar = preferences.getString("user_avatar", null)?.let { encoded ->
            runCatching {
                val bytes = Base64.decode(encoded, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
        return UserProfile(preferences.getString("user_name", "").orEmpty(), avatar)
    }

    fun saveProfile(profile: UserProfile): Boolean {
        val editor = preferences.edit().putString("user_name", profile.name)
        if (profile.avatar == null) editor.remove("user_avatar")
        else {
            val output = ByteArrayOutputStream()
            if (!profile.avatar.compress(Bitmap.CompressFormat.PNG, 100, output)) return false
            editor.putString("user_avatar", Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP))
        }
        return editor.commit()
    }
}

internal fun readUserAvatar(context: Context, uri: Uri): Bitmap {
    val edge = 192
    if (Build.VERSION.SDK_INT >= 28) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val size = info.size
            val factor = (edge.toFloat() / maxOf(size.width, size.height)).coerceAtMost(1f)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize((size.width * factor).toInt().coerceAtLeast(1), (size.height * factor).toInt().coerceAtLeast(1))
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Invalid avatar image")
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > edge * 2) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?: throw IOException("Cannot read avatar image")
}

@Composable
internal fun UserAvatar(avatar: Bitmap?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = modifier, shape = CircleShape, color = colors.surfaceVariant) {
        if (avatar != null) {
            Image(avatar.asImageBitmap(), contentDescription = "用户头像", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Canvas(Modifier.fillMaxSize()) {
                val unit = size.width / 36f
                drawCircle(colors.onSurfaceVariant, radius = 5 * unit, center = Offset(18 * unit, 12 * unit))
                drawRoundRect(colors.onSurfaceVariant, topLeft = Offset(8 * unit, 19 * unit),
                    size = Size(20 * unit, 11 * unit), cornerRadius = CornerRadius(6 * unit))
            }
        }
    }
}
