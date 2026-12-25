package jai.novel.explainer.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.secretStore by preferencesDataStore(name = "encrypted_secrets")

/**
 * Encrypts API keys using Android Keystore (AES-256-GCM) and stores only ciphertext + IV
 * in DataStore. Replaces deprecated androidx.security:security-crypto.
 */
class KeystoreSecretStore(private val context: Context) {

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "novel_explainer_master_aes"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_LENGTH_BITS = 128

        val KEY_GEMINI_API = "gemini_api_key"
        val KEY_CHIRP_API = "chirp_tts_api_key"
        val KEY_KOKORO_ENDPOINT = "kokoro_endpoint_url"
        val KEY_REMOTE_GPU_TOKEN = "remote_gpu_bearer_token"
    }

    suspend fun putSecret(name: String, plaintext: String) {
        val trimmed = plaintext.trim()
        val prefKey = stringPreferencesKey(name)
        if (trimmed.isEmpty()) {
            context.secretStore.edit { it.remove(prefKey) }
            return
        }
        val encrypted = encrypt(trimmed)
        context.secretStore.edit { it[prefKey] = encrypted }
    }

    suspend fun getSecret(name: String): String? {
        val prefKey = stringPreferencesKey(name)
        val encoded = context.secretStore.data.map { it[prefKey] }.first() ?: return null
        return runCatching { decrypt(encoded) }.getOrNull()
    }

    suspend fun hasSecret(name: String): Boolean = !getSecret(name).isNullOrBlank()

    suspend fun clearSecret(name: String) {
        val prefKey = stringPreferencesKey(name)
        context.secretStore.edit { it.remove(prefKey) }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val ctB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "$ivB64:$ctB64"
    }

    private fun decrypt(encoded: String): String {
        val parts = encoded.split(':')
        require(parts.size == 2) { "Malformed encrypted secret" }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
        val plainBytes = cipher.doFinal(ciphertext)
        return String(plainBytes, StandardCharsets.UTF_8)
    }
}
