package com.hulibuld.healthhub.core.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class LlmProvider(
    val id: String,
    val label: String,
    val defaultBaseUrl: String,
    val defaultModel: String
) {
    DEEPSEEK("deepseek", "DeepSeek", "https://api.deepseek.com", "deepseek-chat"),
    OPENAI("openai", "OpenAI 兼容", "https://api.openai.com/v1", "gpt-4o-mini"),
    ANTHROPIC("anthropic", "Claude", "https://api.anthropic.com", "claude-3-5-sonnet-latest"),
    GEMINI("gemini", "Gemini", "https://generativelanguage.googleapis.com", "gemini-2.0-flash");

    companion object {
        fun fromId(id: String?): LlmProvider =
            entries.firstOrNull { it.id == id } ?: DEEPSEEK
    }
}

class SecureVault(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    fun getMiUid(): String = getSecret(KEY_MI_UID).orEmpty()
    fun setMiUid(uid: String?) = putOrRemove(KEY_MI_UID, uid?.trim())

    fun getMiPass(): String = getSecret(KEY_MI_PASS).orEmpty()
    fun setMiPass(pass: String?) = putOrRemove(KEY_MI_PASS, pass?.trim())

    fun hasXiaomiCredentials(): Boolean = getMiUid().isNotBlank() && getMiPass().isNotBlank()

    fun clearXiaomiCredentials() {
        synchronized(lock) {
            prefs.edit().remove(KEY_MI_UID).remove(KEY_MI_PASS).apply()
        }
    }

    fun getLlmApiKey(provider: LlmProvider): String = getSecret("llm_key_${provider.id}").orEmpty()
    fun setLlmApiKey(provider: LlmProvider, apiKey: String?) = putOrRemove("llm_key_${provider.id}", apiKey?.trim())

    fun clearAll() {
        synchronized(lock) {
            prefs.edit().clear().apply()
        }
    }

    private fun putOrRemove(key: String, value: String?) {
        if (value.isNullOrEmpty()) {
            synchronized(lock) { prefs.edit().remove(key).apply() }
        } else {
            putSecret(key, value)
        }
    }

    private fun putSecret(key: String, plaintext: String) {
        synchronized(lock) {
            val secretKey = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            cipher.updateAAD(key.toByteArray(StandardCharsets.UTF_8))

            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
            val payload = Base64.encodeToString(iv, Base64.NO_WRAP) +
                SEPARATOR +
                Base64.encodeToString(ciphertext, Base64.NO_WRAP)

            prefs.edit().putString(key, payload).apply()
        }
    }

    private fun getSecret(key: String): String? {
        synchronized(lock) {
            val stored = prefs.getString(key, null) ?: return null
            val parts = stored.split(SEPARATOR)
            if (parts.size != 2) {
                prefs.edit().remove(key).apply()
                return null
            }
            return try {
                val iv = Base64.decode(parts[0], Base64.NO_WRAP)
                val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
                val secretKey = getOrCreateKey()
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.updateAAD(key.toByteArray(StandardCharsets.UTF_8))
                String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
            } catch (_: KeyPermanentlyInvalidatedException) {
                recreateKeyAndWipePrefs()
                null
            } catch (_: AEADBadTagException) {
                prefs.edit().remove(key).apply()
                null
            } catch (_: Exception) {
                prefs.edit().remove(key).apply()
                null
            }
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun recreateKeyAndWipePrefs() {
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
        }
        prefs.edit().clear().apply()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "life_v2_secure_vault_aes256_gcm"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val PREFS_NAME = "life_v2_vault_prefs"
        const val SEPARATOR = ":"
        const val KEY_MI_UID = "xiaomi_mi_uid"
        const val KEY_MI_PASS = "xiaomi_mi_pass"
    }
}
