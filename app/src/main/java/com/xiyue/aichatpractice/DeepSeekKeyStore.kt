package com.xiyue.aichatpractice

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class DeepSeekKeyStore(context: Context, imageGeneration: Boolean = false) {
    private val alias = if (imageGeneration) "seedream_api_key_v1" else "deepseek_api_key_v1"
    private val prefs = context.getSharedPreferences(
        if (imageGeneration) "seedream_credentials" else "deepseek_credentials", Context.MODE_PRIVATE
    )

    fun load(): String {
        val value = prefs.getString("encrypted_key", null) ?: return ""
        val payload = Base64.decode(value, Base64.NO_WRAP)
        require(payload.size >= IV_BYTES + 16)
        val key = keyStore().getKey(alias, null) as? SecretKey ?: throw IOException("Missing device key")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, payload, 0, IV_BYTES))
        return cipher.doFinal(payload, IV_BYTES, payload.size - IV_BYTES).toString(Charsets.UTF_8)
    }

    fun save(value: String) {
        require(value.isNotBlank() && value.none { it.isWhitespace() || it.isISOControl() })
        val key = keyStore().getKey(alias, null) as? SecretKey ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build())
            }.generateKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_BYTES)
        val encrypted = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        if (!prefs.edit().putString("encrypted_key", Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit()) {
            throw IOException("Credential write failed")
        }
    }

    fun delete() {
        if (!prefs.edit().remove("encrypted_key").commit()) throw IOException("Credential deletion failed")
    }

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private companion object {
        const val IV_BYTES = 12
    }
}
