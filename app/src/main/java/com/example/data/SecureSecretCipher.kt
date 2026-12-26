package com.example.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Hardware-backed AES-256-GCM encryption for local device API keys and tokens
 * (Gemini, NVIDIA, OpenRouter, GST Lookup) with transparent fallback for JVM/Robolectric tests
 * and seamless backward-compatible decryption of legacy plaintext values.
 */
object SecureSecretCipher {
    private const val KEYSTORE_ALIAS = "gvpl_secret_vault_aes_v1"
    private const val FALLBACK_PREFS = "gvpl_secret_vault_meta_v1"
    private const val FALLBACK_SEED_KEY = "secret_aes_seed_b64"
    private const val PREFIX = "enc_v1:"

    private val lock = Any()

    private fun getOrCreateAesKey(context: Context): SecretKey {
        synchronized(lock) {
            runCatching {
                val ks = KeyStore.getInstance("AndroidKeyStore")
                ks.load(null)
                val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
                if (existing != null) return existing
                val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                gen.init(
                    KeyGenParameterSpec.Builder(
                        KEYSTORE_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
                )
                return gen.generateKey()
            }
            val sp = context.applicationContext.getSharedPreferences(FALLBACK_PREFS, Context.MODE_PRIVATE)
            val existingB64 = sp.getString(FALLBACK_SEED_KEY, null)
            val raw = if (!existingB64.isNullOrBlank()) {
                Base64.decode(existingB64, Base64.DEFAULT)
            } else {
                ByteArray(32).also { SecureRandom().nextBytes(it) }.also { keyBytes ->
                    sp.edit().putString(FALLBACK_SEED_KEY, Base64.encodeToString(keyBytes, Base64.NO_WRAP)).apply()
                }
            }
            return SecretKeySpec(raw, "AES")
        }
    }

    fun isEncrypted(value: String?): Boolean = !value.isNullOrBlank() && value.startsWith(PREFIX)

    fun encryptSecret(context: Context, plainText: String): String {
        val clean = plainText.trim()
        if (clean.isEmpty()) return ""
        if (clean.startsWith(PREFIX)) return clean
        return runCatching {
            val key = getOrCreateAesKey(context)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val ct = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
            val envelope = JSONObject().apply {
                put("v", 1)
                put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                put("ct", Base64.encodeToString(ct, Base64.NO_WRAP))
            }.toString()
            PREFIX + Base64.encodeToString(envelope.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }.getOrElse { "" }
    }

    fun decryptSecret(context: Context, storedValue: String?): String {
        val raw = storedValue?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        if (!raw.startsWith(PREFIX)) {
            // Backward compatibility: legacy unencrypted value
            return raw
        }
        return runCatching {
            val payloadB64 = raw.removePrefix(PREFIX)
            val jsonText = String(Base64.decode(payloadB64, Base64.DEFAULT), Charsets.UTF_8)
            val obj = JSONObject(jsonText)
            val iv = Base64.decode(obj.getString("iv"), Base64.DEFAULT)
            val ct = Base64.decode(obj.getString("ct"), Base64.DEFAULT)
            val key = getOrCreateAesKey(context)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrElse { "" }
    }
}
