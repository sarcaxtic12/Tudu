package com.hyder.tudu.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.hyder.tudu.shared.SecureTokenStore
import com.hyder.tudu.shared.sync.MutableServerEndpointProvider
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore AES-256-GCM store for the Bearer API token
 * and configurable Tailscale Funnel :10000 endpoint URL.
 * Zero dependency on deprecated androidx.security:security-crypto.
 */
class AndroidKeystoreTokenStore(
    context: Context,
) : SecureTokenStore, MutableServerEndpointProvider {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getApiToken(): String? {
        val encoded = prefs.getString(KEY_API_TOKEN, null) ?: return null
        return runCatching { decrypt(encoded) }.getOrNull()
    }

    override fun setApiToken(token: String) {
        val clean = token.trim()
        if (clean.isEmpty()) {
            clearApiToken()
            return
        }
        prefs.edit().putString(KEY_API_TOKEN, encrypt(clean)).apply()
    }

    override fun clearApiToken() {
        prefs.edit().remove(KEY_API_TOKEN).apply()
    }

    override fun getBaseUrl(): String? =
        prefs.getString(KEY_BASE_URL, null)?.trim()?.takeIf { it.isNotEmpty() }

    override fun setBaseUrl(url: String) {
        val clean = url.trim().trimEnd('/')
        if (clean.isEmpty()) {
            prefs.edit().remove(KEY_BASE_URL).apply()
        } else {
            prefs.edit().putString(KEY_BASE_URL, clean).apply()
        }
    }

    private fun getOrCreateKey(forceRegenerate: Boolean = false): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (forceRegenerate) {
            runCatching { ks.deleteEntry(KEY_ALIAS) }
        } else {
            val existing = runCatching { ks.getKey(KEY_ALIAS, null) as? SecretKey }.getOrNull()
            if (existing != null) return existing
            runCatching { ks.deleteEntry(KEY_ALIAS) }
        }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        return try {
            encryptWithKey(plainText, getOrCreateKey(forceRegenerate = false))
        } catch (_: Exception) {
            // Recover gracefully if Keystore key was permanently invalidated (e.g., lockscreen reset)
            encryptWithKey(plainText, getOrCreateKey(forceRegenerate = true))
        }
    }

    private fun encryptWithKey(plainText: String, key: SecretKey): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + cipherBytes.size)
        combined[0] = iv.size.toByte()
        iv.copyInto(combined, destinationOffset = 1)
        cipherBytes.copyInto(combined, destinationOffset = 1 + iv.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }

    private companion object {
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "tudu_api_token_aes256_gcm"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val PREFS_NAME = "tudu_secure_prefs"
        const val KEY_API_TOKEN = "encrypted_api_token"
        const val KEY_BASE_URL = "server_base_url"
    }
}
