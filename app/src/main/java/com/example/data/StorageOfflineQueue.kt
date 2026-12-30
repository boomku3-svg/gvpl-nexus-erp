package com.example.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypted local store for:
 * 1) Offline Queue items (live-mirror JSON & unreachable file uploads cached safely for auto-sync)
 * 2) Resumable 2-Way Migration Checkpoints
 * 3) Local Storage Activity / Audit Log ring buffer (offline visibility + failover transitions)
 */
object StorageOfflineQueue {
    private const val KEYSTORE_ALIAS = "gvpl_offline_queue_aes_v1"
    private const val QUEUE_FILE_NAME = "gvpl_offline_storage_queue_v1.enc"
    private const val CACHE_CONFIG_FILE_NAME = "gvpl_storage_config_cache_v1.enc"
    private const val CACHE_SECRETS_FILE_NAME = "gvpl_storage_secrets_cache_v1.enc"
    private const val PREFS_NAME = "gvpl_universal_storage_local_v1"
    private const val PREF_FALLBACK_KEY = "queue_aes_seed_b64"
    private const val PREF_CHECKPOINT = "migration_checkpoint_v1"
    private const val PREF_ACTIVITY_LOG = "storage_activity_ring_v1"
    private const val PREF_MIRROR_FAIL_STREAK = "mirror_fail_streak_v1"
    private const val MAX_QUEUE_ITEMS = 60
    private const val MAX_QUEUE_TOTAL_BYTES = 40L * 1024L * 1024L
    private const val MAX_ACTIVITY_ENTRIES = 50

    private val lock = Any()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateAesKey(context: Context): SecretKey {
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
        // Fallback for unit-test/Robolectric environments without AndroidKeyStore provider
        val sp = prefs(context)
        val existingB64 = sp.getString(PREF_FALLBACK_KEY, null)
        val raw = if (!existingB64.isNullOrBlank()) {
            Base64.decode(existingB64, Base64.DEFAULT)
        } else {
            ByteArray(32).also { SecureRandom().nextBytes(it) }.also { keyBytes ->
                sp.edit().putString(PREF_FALLBACK_KEY, Base64.encodeToString(keyBytes, Base64.NO_WRAP)).apply()
            }
        }
        return SecretKeySpec(raw, "AES")
    }

    internal fun encryptText(context: Context, plainText: String): String {
        val key = getOrCreateAesKey(context)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ct = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return JSONObject().apply {
            put("v", 1)
            put("ivB64", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("ctB64", Base64.encodeToString(ct, Base64.NO_WRAP))
        }.toString()
    }

    internal fun decryptText(context: Context, envelopeJson: String): String? = runCatching {
        val obj = JSONObject(envelopeJson)
        val iv = Base64.decode(obj.getString("ivB64"), Base64.DEFAULT)
        val ct = Base64.decode(obj.getString("ctB64"), Base64.DEFAULT)
        val key = getOrCreateAesKey(context)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }.getOrNull()

    fun getItems(context: Context): List<OfflineStorageQueueItem> = synchronized(lock) {
        val file = File(context.applicationContext.filesDir, QUEUE_FILE_NAME)
        if (!file.exists()) return emptyList()
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        val plain = decryptText(context, raw) ?: return emptyList()
        val arr = runCatching { JSONArray(plain) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<OfflineStorageQueueItem>()
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { OfflineStorageQueueItem.fromJsonObject(it) }?.let { out.add(it) }
        }
        out
    }

    private fun saveItemsLocked(context: Context, items: List<OfflineStorageQueueItem>) {
        val file = File(context.applicationContext.filesDir, QUEUE_FILE_NAME)
        if (items.isEmpty()) {
            if (file.exists()) file.delete()
            return
        }
        val arr = JSONArray().apply {
            items.forEach { put(it.toJsonObject()) }
        }
        val encrypted = encryptText(context, arr.toString())
        file.writeText(encrypted, Charsets.UTF_8)
    }

    fun enqueueItem(context: Context, item: OfflineStorageQueueItem): List<OfflineStorageQueueItem> = synchronized(lock) {
        val current = getItems(context).toMutableList()
        val incomingKey = computeOutboxIdempotencyKey(item)
        // Deduplicate MIRROR_DOC updates on same collection/docId so latest payload wins,
        // and suppress exact duplicate non-mirror outbox entries using deterministic idempotency key.
        if (item.kind == OfflineQueueKind.MIRROR_DOC) {
            current.removeAll {
                it.kind == OfflineQueueKind.MIRROR_DOC &&
                    it.collectionName == item.collectionName &&
                    it.docId == item.docId
            }
        } else if (current.any { computeOutboxIdempotencyKey(it) == incomingKey }) {
            return sortOutboxCausally(current)
        }
        current.add(item)
        while (current.size > MAX_QUEUE_ITEMS) {
            current.removeAt(0)
        }
        while (current.sumOf { it.payloadJson.length.toLong() } > MAX_QUEUE_TOTAL_BYTES && current.size > 1) {
            current.removeAt(0)
        }
        val ordered = sortOutboxCausally(current)
        saveItemsLocked(context, ordered)
        ordered
    }

    fun getOrderedOutboxItems(context: Context): List<OfflineStorageQueueItem> =
        sortOutboxCausally(getItems(context))

    fun computeOutboxIdempotencyKey(item: OfflineStorageQueueItem): String {
        val base = listOf(
            item.kind.name,
            item.profileId.trim(),
            item.collectionName.trim(),
            item.docId.trim(),
            item.relativeTreePath.trim(),
            item.fileName.trim(),
            item.sha256Hex.trim().ifEmpty { item.payloadJson.hashCode().toUInt().toString(16) }
        ).joinToString("|")
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return md.digest(base.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(24)
    }

    fun sortOutboxCausally(items: List<OfflineStorageQueueItem>): List<OfflineStorageQueueItem> {
        return items.sortedWith(
            compareBy<OfflineStorageQueueItem>(
                { it.createdAtIso.ifBlank { "9999-12-31T23:59:59Z" } },
                { if (it.kind == OfflineQueueKind.MIRROR_DOC) 0 else 1 },
                { it.id }
            )
        )
    }

    fun removeItem(context: Context, id: String): List<OfflineStorageQueueItem> = synchronized(lock) {
        val updated = getItems(context).filterNot { it.id == id }
        saveItemsLocked(context, updated)
        updated
    }

    fun markRetryFailed(context: Context, id: String, errorMsg: String): List<OfflineStorageQueueItem> = synchronized(lock) {
        val updated = getItems(context).map { item ->
            if (item.id == id) {
                item.copy(retryCount = item.retryCount + 1, lastError = errorMsg.take(220))
            } else item
        }
        saveItemsLocked(context, updated)
        updated
    }

    fun clearQueue(context: Context): List<OfflineStorageQueueItem> = synchronized(lock) {
        saveItemsLocked(context, emptyList())
        emptyList()
    }

    // -------------------------------------------------------------------------
    // Migration Checkpoint Persistence (Resumable Push / Pull)
    // -------------------------------------------------------------------------
    fun saveCheckpoint(context: Context, checkpoint: MigrationCheckpoint) {
        prefs(context).edit().putString(PREF_CHECKPOINT, checkpoint.toJsonString()).apply()
    }

    fun getCheckpoint(context: Context): MigrationCheckpoint? =
        MigrationCheckpoint.fromJsonString(prefs(context).getString(PREF_CHECKPOINT, null))

    fun clearCheckpoint(context: Context) {
        prefs(context).edit().remove(PREF_CHECKPOINT).apply()
    }

    // -------------------------------------------------------------------------
    // Mirror Failover Streak & Local Storage Activity Log
    // -------------------------------------------------------------------------
    fun isMirrorInFailureState(context: Context): Boolean =
        prefs(context).getBoolean(PREF_MIRROR_FAIL_STREAK, false)

    fun setMirrorInFailureState(context: Context, failing: Boolean) {
        prefs(context).edit().putBoolean(PREF_MIRROR_FAIL_STREAK, failing).apply()
    }

    fun appendLocalActivity(context: Context, entry: StorageActivityEntry): List<StorageActivityEntry> = synchronized(lock) {
        val existing = getLocalActivities(context).toMutableList()
        existing.add(0, entry)
        val trimmed = existing.take(MAX_ACTIVITY_ENTRIES)
        val arr = JSONArray().apply { trimmed.forEach { put(it.toJsonObject()) } }
        prefs(context).edit().putString(PREF_ACTIVITY_LOG, arr.toString()).apply()
        trimmed
    }

    fun getLocalActivities(context: Context): List<StorageActivityEntry> = synchronized(lock) {
        val raw = prefs(context).getString(PREF_ACTIVITY_LOG, null) ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<StorageActivityEntry>()
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { StorageActivityEntry.fromJsonObject(it) }?.let { out.add(it) }
        }
        out
    }

    fun nowTimestamp(): String =
        SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.US).format(Date())

    // -------------------------------------------------------------------------
    // Encrypted Local Cache for Storage Config & Admin Secrets Vault
    // -------------------------------------------------------------------------
    fun saveCachedStorageConfig(context: Context, config: UniversalStoragePublicConfig) = synchronized(lock) {
        val file = File(context.applicationContext.filesDir, CACHE_CONFIG_FILE_NAME)
        val encrypted = encryptText(context, UniversalStorageEngine.publicConfigToJson(config).toString())
        file.writeText(encrypted, Charsets.UTF_8)
    }

    fun loadCachedStorageConfig(context: Context): UniversalStoragePublicConfig? = synchronized(lock) {
        val file = File(context.applicationContext.filesDir, CACHE_CONFIG_FILE_NAME)
        if (!file.exists()) return@synchronized null
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return@synchronized null
        val plain = decryptText(context, raw) ?: return@synchronized null
        val obj = runCatching { JSONObject(plain) }.getOrNull() ?: return@synchronized null
        UniversalStorageEngine.publicConfigFromJson(obj)
    }

    fun saveCachedStorageSecrets(context: Context, secrets: UniversalStorageAdminSecrets) = synchronized(lock) {
        val file = File(context.applicationContext.filesDir, CACHE_SECRETS_FILE_NAME)
        val encrypted = encryptText(context, UniversalStorageEngine.adminSecretsToJson(secrets).toString())
        file.writeText(encrypted, Charsets.UTF_8)
    }

    fun loadCachedStorageSecrets(context: Context): UniversalStorageAdminSecrets? = synchronized(lock) {
        val file = File(context.applicationContext.filesDir, CACHE_SECRETS_FILE_NAME)
        if (!file.exists()) return@synchronized null
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return@synchronized null
        val plain = decryptText(context, raw) ?: return@synchronized null
        val obj = runCatching { JSONObject(plain) }.getOrNull() ?: return@synchronized null
        UniversalStorageEngine.adminSecretsFromJson(obj)
    }

    fun clearCachedStorageSecrets(context: Context) = synchronized(lock) {
        val file = File(context.applicationContext.filesDir, CACHE_SECRETS_FILE_NAME)
        if (file.exists()) file.delete()
    }
}
