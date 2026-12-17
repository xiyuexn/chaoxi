package com.xiyue.aichatpractice

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.google.gson.Gson
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.Arrays
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class CustomProviderStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "custom_providers_v1"))
    private val gson = Gson()

    fun load(): CustomConfiguration {
        val encrypted = try {
            file.readFully()
        } catch (error: FileNotFoundException) {
            if (file.baseFile.exists()) throw error
            return CustomConfiguration()
        }
        require(encrypted.size >= IV_BYTES + 16)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deviceKey(create = false), GCMParameterSpec(128, encrypted, 0, IV_BYTES))
        val bytes = cipher.doFinal(encrypted, IV_BYTES, encrypted.size - IV_BYTES)
        try {
            val config = gson.fromJson(bytes.toString(Charsets.UTF_8), CustomConfiguration::class.java)
                ?: throw IOException("Invalid provider configuration")
            val videos = config.videoProviders.orEmpty()
            val selectedVideo = videos.firstOrNull { it.id == config.selectedVideoId }
            return config.copy(
                videoProviders = videos,
                selectedVideoId = selectedVideo?.id,
                videoEnabled = config.videoEnabled && selectedVideo != null &&
                    selectedVideo.model.isNotBlank() && selectedVideo.apiKey.isNotBlank() &&
                    VideoProvider.validRoot(selectedVideo.baseUrl, selectedVideo.ark, selectedVideo.dashscope)
            )
        } finally {
            Arrays.fill(bytes, 0.toByte())
        }
    }

    fun save(configuration: CustomConfiguration) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deviceKey(create = true))
        check(cipher.iv.size == IV_BYTES)
        val bytes = gson.toJson(configuration).toByteArray(Charsets.UTF_8)
        val encrypted = try {
            cipher.iv + cipher.doFinal(bytes)
        } finally {
            Arrays.fill(bytes, 0.toByte())
        }
        val stream = file.startWrite()
        try {
            stream.write(encrypted)
            stream.fd.sync()
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    private fun deviceKey(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) throw IOException("Missing provider encryption key")
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        return generator.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "custom_provider_config_v1"
        const val IV_BYTES = 12
    }
}
