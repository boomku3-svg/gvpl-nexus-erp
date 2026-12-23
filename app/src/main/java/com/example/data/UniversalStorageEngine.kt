package com.example.data

import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class StorageDomainCategory {
    DATABASE,
    FILES
}

enum class DatabaseProviderType(val label: String) {
    FIREBASE_PRIMARY("Firebase Primary"),
    FIREBASE_CUSTOM("Custom Backup Firebase"),
    PRIVATE_SERVER("Private Server (Self-Hosted)"),
    OTHER_CLOUD("Other Cloud (Supabase / Webhook)")
}

enum class FileProviderType(val label: String) {
    GOOGLE_DRIVE("Google Drive (5 TB)"),
    PRIVATE_SERVER("Private Server (Self-Hosted)"),
    OTHER_CLOUD("Other Cloud (Webhook / Bucket)")
}

enum class PrivateServerProtocol(val label: String) {
    REST_API("REST API / Custom Backend"),
    WEBDAV("WebDAV / Nextcloud / OwnCloud"),
    S3_COMPATIBLE("S3-Compatible (MinIO / R2 / AWS / B2)"),
    SFTP_FTP_GATEWAY("SFTP / FTP / LAN Gateway Bridge")
}

enum class OtherCloudProtocol(val label: String) {
    SUPABASE_REST("Supabase REST / Storage"),
    WEBHOOK_EXTERNAL_DB("Generic Cloud Webhook / External DB")
}

enum class StorageSyncMode(val label: String) {
    ACTIVE_PRIMARY("Active Primary"),
    LIVE_MIRROR("Live Mirror / Backup"),
    STANDBY("Standby")
}

enum class ConnectionProbeStatus(val label: String) {
    IDLE("Not Tested"),
    CONNECTED("Connected"),
    AUTH_ERROR("Auth Error"),
    LAN_BLOCKED("Blocked by LAN / TLS Policy"),
    FAILED("Connection Failed")
}

data class ConnectionTestResult(
    val status: ConnectionProbeStatus = ConnectionProbeStatus.IDLE,
    val latencyMs: Long = 0L,
    val canRead: Boolean = false,
    val canWrite: Boolean = false,
    val freeBytes: Long? = null,
    val totalBytes: Long? = null,
    val message: String = "",
    val testedAt: String = ""
)

data class StorageConnectionProfile(
    val id: String = "private_server",
    val category: StorageDomainCategory = StorageDomainCategory.FILES,
    val label: String = "Private Server",
    val protocol: PrivateServerProtocol = PrivateServerProtocol.REST_API,
    val otherCloudProtocol: OtherCloudProtocol = OtherCloudProtocol.SUPABASE_REST,
    val hostUrl: String = "",
    val port: String = "",
    val rootPath: String = StoragePathBuilder.DEFAULT_ROOT_FOLDER,
    val usernameOrClientId: String = "",
    val bucketOrContainer: String = "gvpl-erp",
    val region: String = "us-east-1",
    val useTls: Boolean = true,
    val allowLanHttp: Boolean = false,
    val syncMode: StorageSyncMode = StorageSyncMode.STANDBY
)

data class StorageProfileSecrets(
    val passwordOrToken: String = "",
    val secretAccessKey: String = "",
    val customHeadersJson: String = "{}"
)

data class UniversalStoragePublicConfig(
    val activeDatabaseProvider: DatabaseProviderType = DatabaseProviderType.FIREBASE_PRIMARY,
    val activeFileProvider: FileProviderType = FileProviderType.GOOGLE_DRIVE,
    val databaseSyncMode: StorageSyncMode = StorageSyncMode.ACTIVE_PRIMARY,
    val fileSyncMode: StorageSyncMode = StorageSyncMode.ACTIVE_PRIMARY,
    val liveMirrorTarget: String = "NONE", // NONE, PRIVATE_SERVER, OTHER_CLOUD
    val allowLanHttp: Boolean = false,
    val lanAllowlistHosts: List<String> = emptyList(),
    val privateDatabaseProfile: StorageConnectionProfile = StorageConnectionProfile(
        id = "private_db",
        category = StorageDomainCategory.DATABASE,
        label = "Private Server Database",
        protocol = PrivateServerProtocol.REST_API
    ),
    val privateFilesProfile: StorageConnectionProfile = StorageConnectionProfile(
        id = "private_files",
        category = StorageDomainCategory.FILES,
        label = "Private Server Files",
        protocol = PrivateServerProtocol.WEBDAV
    ),
    val otherCloudDatabaseProfile: StorageConnectionProfile = StorageConnectionProfile(
        id = "other_cloud_db",
        category = StorageDomainCategory.DATABASE,
        label = "Other Cloud Database",
        otherCloudProtocol = OtherCloudProtocol.SUPABASE_REST
    ),
    val otherCloudFilesProfile: StorageConnectionProfile = StorageConnectionProfile(
        id = "other_cloud_files",
        category = StorageDomainCategory.FILES,
        label = "Other Cloud Files",
        otherCloudProtocol = OtherCloudProtocol.SUPABASE_REST
    ),
    val updatedByName: String = ""
) {
    fun toFirestoreMap(uid: String, members: List<String>, existingCreatedBy: String? = null): Map<String, Any> {
        fun profileMap(p: StorageConnectionProfile): Map<String, Any> = mapOf(
            "id" to p.id,
            "category" to p.category.name,
            "label" to p.label,
            "protocol" to p.protocol.name,
            "otherCloudProtocol" to p.otherCloudProtocol.name,
            "hostUrl" to p.hostUrl.trim().take(400),
            "port" to p.port.trim().take(10),
            "rootPath" to StoragePathBuilder.sanitizeRootFolder(p.rootPath),
            "usernameOrClientId" to p.usernameOrClientId.trim().take(200),
            "bucketOrContainer" to p.bucketOrContainer.trim().take(120),
            "region" to p.region.trim().ifBlank { "us-east-1" }.take(64),
            "useTls" to p.useTls,
            "allowLanHttp" to p.allowLanHttp,
            "syncMode" to p.syncMode.name
        )
        val map = mutableMapOf<String, Any>(
            "activeDatabaseProvider" to activeDatabaseProvider.name,
            "activeFileProvider" to activeFileProvider.name,
            "databaseSyncMode" to databaseSyncMode.name,
            "fileSyncMode" to fileSyncMode.name,
            "liveMirrorTarget" to liveMirrorTarget,
            "allowLanHttp" to allowLanHttp,
            "lanAllowlistHosts" to lanAllowlistHosts.map { it.trim() }.filter { it.isNotBlank() }.take(30),
            "privateDatabaseProfile" to profileMap(privateDatabaseProfile),
            "privateFilesProfile" to profileMap(privateFilesProfile),
            "otherCloudDatabaseProfile" to profileMap(otherCloudDatabaseProfile),
            "otherCloudFilesProfile" to profileMap(otherCloudFilesProfile),
            "updatedByName" to updatedByName.trim().take(120),
            "memberUids" to members,
            "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
        )
        if (existingCreatedBy == null) {
            map["createdBy"] = uid
            map["createdAt"] = com.google.firebase.firestore.FieldValue.serverTimestamp()
        }
        return map
    }
}

data class UniversalStorageAdminSecrets(
    val privateDatabaseSecrets: StorageProfileSecrets = StorageProfileSecrets(),
    val privateFilesSecrets: StorageProfileSecrets = StorageProfileSecrets(),
    val otherCloudDatabaseSecrets: StorageProfileSecrets = StorageProfileSecrets(),
    val otherCloudFilesSecrets: StorageProfileSecrets = StorageProfileSecrets(),
    val updatedByName: String = ""
) {
    fun toFirestoreMap(uid: String, members: List<String>, existingCreatedBy: String? = null): Map<String, Any> {
        fun secMap(s: StorageProfileSecrets): Map<String, Any> = mapOf(
            "passwordOrToken" to s.passwordOrToken.trim().take(512),
            "secretAccessKey" to s.secretAccessKey.trim().take(512),
            "customHeadersJson" to s.customHeadersJson.trim().ifBlank { "{}" }.take(2000)
        )
        val map = mutableMapOf<String, Any>(
            "privateDatabaseSecrets" to secMap(privateDatabaseSecrets),
            "privateFilesSecrets" to secMap(privateFilesSecrets),
            "otherCloudDatabaseSecrets" to secMap(otherCloudDatabaseSecrets),
            "otherCloudFilesSecrets" to secMap(otherCloudFilesSecrets),
            "updatedByName" to updatedByName.trim().take(120),
            "memberUids" to members,
            "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
        )
        if (existingCreatedBy == null) {
            map["createdBy"] = uid
            map["createdAt"] = com.google.firebase.firestore.FieldValue.serverTimestamp()
        }
        return map
    }
}

data class LiveMirrorStatus(
    val pendingCount: Int = 0,
    val lastMirrorAt: String = "",
    val lastMirrorOk: Boolean = true,
    val lastMessage: String = "Live Mirror idle"
)

data class ParsedUniversalAttachment(
    val providerType: FileProviderType,
    val providerLabel: String,
    val fileId: String,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val viewUrl: String,
    val treePath: String
)

data class EndpointValidationResult(
    val valid: Boolean,
    val normalizedBaseUrl: String = "",
    val isLanHost: Boolean = false,
    val usesCleartextHttp: Boolean = false,
    val reason: String = ""
)

data class WebDavQuotaInfo(
    val availableBytes: Long? = null,
    val usedBytes: Long? = null
)

data class SignedAwsHeaders(
    val authorization: String,
    val amzDate: String,
    val contentSha256: String,
    val host: String
)

data class DecryptedStorageConfigBundle(
    val config: UniversalStoragePublicConfig,
    val secrets: UniversalStorageAdminSecrets,
    val exportedAt: String = "",
    val exportedBy: String = ""
)

enum class OfflineQueueKind {
    MIRROR_DOC,
    FILE_UPLOAD
}

data class OfflineStorageQueueItem(
    val id: String,
    val kind: OfflineQueueKind,
    val profileId: String,
    val isOtherCloud: Boolean,
    val collectionName: String = "",
    val docId: String = "",
    val payloadJson: String = "",
    val relativeTreePath: String = "",
    val fileName: String = "",
    val mimeType: String = "application/octet-stream",
    val sizeBytes: Long = 0L,
    val sha256Hex: String = "",
    val createdAtIso: String = "",
    val retryCount: Int = 0,
    val lastError: String = ""
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("kind", kind.name)
        put("profileId", profileId)
        put("isOtherCloud", isOtherCloud)
        put("collectionName", collectionName)
        put("docId", docId)
        put("payloadJson", payloadJson)
        put("relativeTreePath", relativeTreePath)
        put("fileName", fileName)
        put("mimeType", mimeType)
        put("sizeBytes", sizeBytes)
        put("sha256Hex", sha256Hex)
        put("createdAtIso", createdAtIso)
        put("retryCount", retryCount)
        put("lastError", lastError)
    }

    companion object {
        fun fromJsonObject(obj: JSONObject): OfflineStorageQueueItem? = runCatching {
            val id = obj.optString("id").trim()
            if (id.isBlank()) return@runCatching null
            OfflineStorageQueueItem(
                id = id,
                kind = runCatching { OfflineQueueKind.valueOf(obj.optString("kind")) }
                    .getOrDefault(OfflineQueueKind.MIRROR_DOC),
                profileId = obj.optString("profileId"),
                isOtherCloud = obj.optBoolean("isOtherCloud", false),
                collectionName = obj.optString("collectionName"),
                docId = obj.optString("docId"),
                payloadJson = obj.optString("payloadJson"),
                relativeTreePath = obj.optString("relativeTreePath"),
                fileName = obj.optString("fileName"),
                mimeType = obj.optString("mimeType").ifBlank { "application/octet-stream" },
                sizeBytes = obj.optLong("sizeBytes", 0L),
                sha256Hex = obj.optString("sha256Hex"),
                createdAtIso = obj.optString("createdAtIso"),
                retryCount = obj.optInt("retryCount", 0),
                lastError = obj.optString("lastError")
            )
        }.getOrNull()
    }
}

data class CollectionIntegrityCheck(
    val collection: String,
    val label: String,
    val docCount: Int,
    val byteSize: Long,
    val sourceSha256: String,
    val targetSha256: String = "",
    val verified: Boolean = false
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("collection", collection)
        put("label", label)
        put("docCount", docCount)
        put("byteSize", byteSize)
        put("sourceSha256", sourceSha256)
        put("targetSha256", targetSha256)
        put("verified", verified)
    }

    companion object {
        fun fromJsonObject(obj: JSONObject): CollectionIntegrityCheck = CollectionIntegrityCheck(
            collection = obj.optString("collection"),
            label = obj.optString("label"),
            docCount = obj.optInt("docCount", 0),
            byteSize = obj.optLong("byteSize", 0L),
            sourceSha256 = obj.optString("sourceSha256"),
            targetSha256 = obj.optString("targetSha256"),
            verified = obj.optBoolean("verified", false)
        )
    }
}

data class MigrationCheckpoint(
    val checkpointId: String,
    val direction: String,
    val profileId: String,
    val profileLabel: String,
    val isOtherCloud: Boolean,
    val completedCollections: List<String> = emptyList(),
    val copiedDocs: Int = 0,
    val totalCollections: Int = 36,
    val lastError: String = "",
    val updatedAtIso: String = "",
    val completedChecks: List<CollectionIntegrityCheck> = emptyList()
) {
    fun toJsonString(): String = JSONObject().apply {
        put("checkpointId", checkpointId)
        put("direction", direction)
        put("profileId", profileId)
        put("profileLabel", profileLabel)
        put("isOtherCloud", isOtherCloud)
        put("completedCollections", JSONArray(completedCollections))
        put("copiedDocs", copiedDocs)
        put("totalCollections", totalCollections)
        put("lastError", lastError)
        put("updatedAtIso", updatedAtIso)
        put("completedChecks", JSONArray().apply { completedChecks.forEach { put(it.toJsonObject()) } })
    }.toString()

    companion object {
        fun fromJsonString(raw: String?): MigrationCheckpoint? = runCatching {
            val text = raw?.trim().orEmpty()
            if (text.isBlank()) return@runCatching null
            val obj = JSONObject(text)
            val id = obj.optString("checkpointId").trim()
            if (id.isBlank()) return@runCatching null
            val cols = mutableListOf<String>()
            val arr = obj.optJSONArray("completedCollections")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotBlank()) cols.add(v)
                }
            }
            val checks = mutableListOf<CollectionIntegrityCheck>()
            val checksArr = obj.optJSONArray("completedChecks")
            if (checksArr != null) {
                for (i in 0 until checksArr.length()) {
                    checksArr.optJSONObject(i)?.let { checks.add(CollectionIntegrityCheck.fromJsonObject(it)) }
                }
            }
            MigrationCheckpoint(
                checkpointId = id,
                direction = obj.optString("direction", "PUSH"),
                profileId = obj.optString("profileId"),
                profileLabel = obj.optString("profileLabel"),
                isOtherCloud = obj.optBoolean("isOtherCloud", false),
                completedCollections = cols,
                copiedDocs = obj.optInt("copiedDocs", 0),
                totalCollections = obj.optInt("totalCollections", 36),
                lastError = obj.optString("lastError"),
                updatedAtIso = obj.optString("updatedAtIso"),
                completedChecks = checks
            )
        }.getOrNull()
    }
}

data class MigrationIntegrityReport(
    val direction: String,
    val profileLabel: String,
    val totalCollections: Int,
    val verifiedCollections: Int,
    val totalDocs: Int,
    val totalBytes: Long,
    val manifestSha256: String,
    val allChecksumsMatched: Boolean,
    val resumedFromCount: Int = 0,
    val sourceDataProtected: Boolean = true,
    val adminVerifiedSafetyUnlock: Boolean = false,
    val verifiedByAdmin: String = "",
    val verifiedAtIso: String = "",
    val collectionChecks: List<CollectionIntegrityCheck> = emptyList()
)

enum class StorageActivityTone {
    INFO,
    SUCCESS,
    WARNING,
    DANGER
}

data class StorageActivityEntry(
    val id: String,
    val timestamp: String,
    val actorName: String,
    val action: String,
    val targetLabel: String,
    val summary: String,
    val tone: StorageActivityTone = StorageActivityTone.INFO
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("timestamp", timestamp)
        put("actorName", actorName)
        put("action", action)
        put("targetLabel", targetLabel)
        put("summary", summary)
        put("tone", tone.name)
    }

    companion object {
        fun fromJsonObject(obj: JSONObject): StorageActivityEntry? = runCatching {
            val id = obj.optString("id").trim()
            if (id.isBlank()) return@runCatching null
            StorageActivityEntry(
                id = id,
                timestamp = obj.optString("timestamp"),
                actorName = obj.optString("actorName"),
                action = obj.optString("action"),
                targetLabel = obj.optString("targetLabel"),
                summary = obj.optString("summary"),
                tone = runCatching { StorageActivityTone.valueOf(obj.optString("tone")) }
                    .getOrDefault(StorageActivityTone.INFO)
            )
        }.getOrNull()
    }
}

object UniversalStorageEngine {
    const val COLLECTION_STORAGE_CONFIG = "storage_config"
    const val DOC_PUBLIC_MAIN = "main"
    const val DOC_ADMIN_SECRETS = "admin_secrets"
    const val CONFIG_ENC_FORMAT = "GVPL_STORAGE_CONFIG_ENC_V1"
    const val CONFIG_PBKDF2_ITERATIONS = 120000
    const val EMPTY_SHA256_HEX = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

    private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

    fun isPrivateLanHost(rawHost: String): Boolean {
        val host = rawHost.trim().lowercase(Locale.US).removeSurrounding("[", "]")
        if (host.isBlank()) return false
        if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "10.0.2.2") return true
        if (host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".internal") || host.endsWith(".ts.net")) return true
        val match = IPV4_REGEX.matchEntire(host) ?: return false
        val octets = match.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
        if (octets.size != 4 || octets.any { it < 0 || it > 255 }) return false
        val (a, b) = octets[0] to octets[1]
        return a == 10 ||
            a == 127 ||
            (a == 192 && b == 168) ||
            (a == 172 && b in 16..31) ||
            (a == 100 && b in 64..127)
    }

    fun buildNormalizedBaseUrl(
        rawHostUrl: String,
        port: String = "",
        useTls: Boolean = true
    ): String {
        val trimmed = rawHostUrl.trim()
        if (trimmed.isBlank()) return ""
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else {
            val scheme = if (useTls) "https" else "http"
            "$scheme://$trimmed"
        }
        val parsed = runCatching { URI(withScheme) }.getOrNull() ?: return ""
        val scheme = parsed.scheme?.lowercase(Locale.US) ?: return ""
        val host = parsed.host ?: return ""
        val cleanPort = port.trim().toIntOrNull()?.takeIf { it in 1..65535 }
        val finalPort = parsed.port.takeIf { it > 0 } ?: cleanPort
        val portSuffix = when {
            finalPort == null -> ""
            scheme == "https" && finalPort == 443 -> ""
            scheme == "http" && finalPort == 80 -> ""
            else -> ":$finalPort"
        }
        val basePath = parsed.path.orEmpty().trimEnd('/')
        return "$scheme://$host$portSuffix$basePath"
    }

    fun validateEndpoint(
        profile: StorageConnectionProfile,
        globalAllowLanHttp: Boolean,
        allowlistHosts: List<String> = emptyList()
    ): EndpointValidationResult {
        val normalized = buildNormalizedBaseUrl(profile.hostUrl, profile.port, profile.useTls)
        if (normalized.isBlank()) {
            return EndpointValidationResult(
                valid = false,
                reason = "Enter a valid server host or URL (for example https://nas.gvpl.in or http://raspberrypi.local:8080)."
            )
        }
        val parsed = runCatching { URI(normalized) }.getOrNull()
            ?: return EndpointValidationResult(valid = false, reason = "Malformed endpoint URI.")
        val scheme = parsed.scheme.orEmpty().lowercase(Locale.US)
        val host = parsed.host.orEmpty().lowercase(Locale.US)
        if (scheme != "https" && scheme != "http") {
            return EndpointValidationResult(valid = false, reason = "Only HTTP or HTTPS endpoints are supported.")
        }
        val isLan = isPrivateLanHost(host)
        val isHttp = scheme == "http"
        if (isHttp) {
            if (!isLan) {
                return EndpointValidationResult(
                    valid = false,
                    normalizedBaseUrl = normalized,
                    isLanHost = false,
                    usesCleartextHttp = true,
                    reason = "Public internet servers must use HTTPS (TLS). Use Cloudflare Tunnel or Let's Encrypt for https://."
                )
            }
            val allowLan = globalAllowLanHttp || profile.allowLanHttp
            if (!allowLan) {
                return EndpointValidationResult(
                    valid = false,
                    normalizedBaseUrl = normalized,
                    isLanHost = true,
                    usesCleartextHttp = true,
                    reason = "Enable 'Allow LAN HTTP (Local Server)' to connect over unencrypted local HTTP."
                )
            }
            if (allowlistHosts.isNotEmpty() && allowlistHosts.none { it.equals(host, ignoreCase = true) }) {
                return EndpointValidationResult(
                    valid = false,
                    normalizedBaseUrl = normalized,
                    isLanHost = true,
                    usesCleartextHttp = true,
                    reason = "Host '$host' is not in your Admin LAN HTTP Allowlist."
                )
            }
        }
        return EndpointValidationResult(
            valid = true,
            normalizedBaseUrl = normalized,
            isLanHost = isLan,
            usesCleartextHttp = isHttp,
            reason = "Valid endpoint"
        )
    }

    fun parseCustomHeaders(rawJson: String?): Map<String, String> {
        val text = rawJson?.trim().orEmpty()
        if (text.isBlank() || text == "{}") return emptyMap()
        return runCatching {
            val obj = JSONObject(text)
            val out = linkedMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next().trim()
                if (key.isBlank() || key.contains('\r') || key.contains('\n')) continue
                val value = obj.opt(key)?.toString()?.replace("\r", "")?.replace("\n", "") ?: continue
                out[key] = value
            }
            out
        }.getOrDefault(emptyMap())
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(Locale.US, it) }
    }

    fun hmacSha256(key: ByteArray, data: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8))
    }

    fun signS3Request(
        method: String,
        endpointBaseUrl: String,
        bucket: String,
        objectKey: String,
        queryString: String = "",
        region: String = "us-east-1",
        accessKeyId: String,
        secretAccessKey: String,
        payloadBytes: ByteArray = ByteArray(0),
        timestampUtc: Date = Date()
    ): SignedAwsHeaders {
        val parsed = URI(endpointBaseUrl.trimEnd('/'))
        val hostHeader = buildString {
            append(parsed.host)
            if (parsed.port > 0 && !((parsed.scheme == "https" && parsed.port == 443) || (parsed.scheme == "http" && parsed.port == 80))) {
                append(":${parsed.port}")
            }
        }
        val dateFmt = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val amzFmt = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val dateStamp = dateFmt.format(timestampUtc)
        val amzDate = amzFmt.format(timestampUtc)
        val cleanRegion = region.trim().ifBlank { "us-east-1" }
        val payloadHash = if (payloadBytes.isEmpty()) EMPTY_SHA256_HEX else sha256Hex(payloadBytes)

        val basePath = parsed.path.orEmpty().trimEnd('/')
        val cleanBucket = bucket.trim().trim('/')
        val cleanKey = objectKey.trim().trimStart('/')
        val rawSegments = (listOf(basePath, cleanBucket) + cleanKey.split('/'))
            .filter { it.isNotBlank() }
        val canonicalUri = "/" + rawSegments.joinToString("/") { encodeRfc3986(it) }
        val canonicalQuery = canonicalizeQuery(queryString)
        val canonicalHeaders = "host:$hostHeader\nx-amz-content-sha256:$payloadHash\nx-amz-date:$amzDate\n"
        val signedHeaders = "host;x-amz-content-sha256;x-amz-date"
        val canonicalRequest = listOf(
            method.uppercase(Locale.US),
            canonicalUri,
            canonicalQuery,
            canonicalHeaders,
            signedHeaders,
            payloadHash
        ).joinToString("\n")

        val credentialScope = "$dateStamp/$cleanRegion/s3/aws4_request"
        val stringToSign = listOf(
            "AWS4-HMAC-SHA256",
            amzDate,
            credentialScope,
            sha256Hex(canonicalRequest.toByteArray(Charsets.UTF_8))
        ).joinToString("\n")

        val kSecret = ("AWS4${secretAccessKey.trim()}").toByteArray(Charsets.UTF_8)
        val kDate = hmacSha256(kSecret, dateStamp)
        val kRegion = hmacSha256(kDate, cleanRegion)
        val kService = hmacSha256(kRegion, "s3")
        val kSigning = hmacSha256(kService, "aws4_request")
        val signature = hmacSha256(kSigning, stringToSign).joinToString("") { "%02x".format(Locale.US, it) }

        return SignedAwsHeaders(
            authorization = "AWS4-HMAC-SHA256 Credential=${accessKeyId.trim()}/$credentialScope, SignedHeaders=$signedHeaders, Signature=$signature",
            amzDate = amzDate,
            contentSha256 = payloadHash,
            host = hostHeader
        )
    }

    private fun canonicalizeQuery(queryString: String): String {
        val clean = queryString.trim().trimStart('?')
        if (clean.isBlank()) return ""
        return clean.split('&')
            .filter { it.isNotBlank() }
            .map { pair ->
                val idx = pair.indexOf('=')
                if (idx >= 0) {
                    encodeRfc3986(pair.substring(0, idx)) to encodeRfc3986(pair.substring(idx + 1))
                } else {
                    encodeRfc3986(pair) to ""
                }
            }
            .sortedWith(compareBy({ it.first }, { it.second }))
            .joinToString("&") { "${it.first}=${it.second}" }
    }

    private fun encodeRfc3986(value: String): String =
        URLEncoder.encode(value, "UTF-8")
            .replace("+", "%20")
            .replace("*", "%2A")
            .replace("%7E", "~")

    fun parseWebDavQuotaXml(xmlBody: String): WebDavQuotaInfo {
        val availMatch = Regex("<(?:[a-zA-Z0-9_-]+:)?quota-available-bytes>\\s*(\\d+)\\s*</(?:[a-zA-Z0-9_-]+:)?quota-available-bytes>", RegexOption.IGNORE_CASE)
            .find(xmlBody)
        val usedMatch = Regex("<(?:[a-zA-Z0-9_-]+:)?quota-used-bytes>\\s*(\\d+)\\s*</(?:[a-zA-Z0-9_-]+:)?quota-used-bytes>", RegexOption.IGNORE_CASE)
            .find(xmlBody)
        return WebDavQuotaInfo(
            availableBytes = availMatch?.groupValues?.getOrNull(1)?.toLongOrNull(),
            usedBytes = usedMatch?.groupValues?.getOrNull(1)?.toLongOrNull()
        )
    }

    fun buildUniversalAttachmentString(
        providerType: FileProviderType,
        providerLabel: String,
        fileId: String,
        name: String,
        sizeBytes: Long,
        mimeType: String,
        viewUrl: String,
        treePath: String
    ): String {
        if (providerType == FileProviderType.GOOGLE_DRIVE && viewUrl.startsWith("https://drive.google.com/")) {
            return GoogleDriveService.buildDriveAttachmentUrl(
                DriveFileItem(
                    id = fileId,
                    name = name,
                    mimeType = mimeType,
                    sizeBytes = sizeBytes,
                    webViewLink = viewUrl
                )
            )
        }
        val params = listOf(
            "name=${URLEncoder.encode(name.take(140), "UTF-8")}",
            "size=${sizeBytes.coerceAtLeast(0L)}",
            "mime=${URLEncoder.encode(mimeType.ifBlank { "application/pdf" }.take(80), "UTF-8")}",
            "provider=${URLEncoder.encode(providerType.name, "UTF-8")}",
            "label=${URLEncoder.encode(providerLabel.take(60), "UTF-8")}",
            "path=${URLEncoder.encode(treePath.take(260), "UTF-8")}",
            "url=${URLEncoder.encode(viewUrl.take(500), "UTF-8")}"
        ).joinToString("&")
        val safeId = URLEncoder.encode(fileId.ifBlank { name }, "UTF-8")
        return "gvpl-storage://${providerType.name.lowercase(Locale.US)}/$safeId?$params"
    }

    fun parseUniversalAttachment(rawValue: String?): ParsedUniversalAttachment? {
        val raw = rawValue?.trim().orEmpty()
        if (raw.isBlank() || raw.startsWith("data:image/")) return null

        val legacyDrive = GoogleDriveService.parseDriveAttachment(raw)
        if (legacyDrive != null) {
            return ParsedUniversalAttachment(
                providerType = FileProviderType.GOOGLE_DRIVE,
                providerLabel = "5 TB Google Drive",
                fileId = legacyDrive.fileId,
                name = legacyDrive.name,
                sizeBytes = legacyDrive.sizeBytes,
                mimeType = legacyDrive.mimeType,
                viewUrl = legacyDrive.viewUrl,
                treePath = StoragePathBuilder.buildFilePath(originalFileName = legacyDrive.name)
            )
        }

        if (raw.startsWith("gvpl-storage://")) {
            return runCatching {
                val uri = Uri.parse(raw)
                val decode: (String?) -> String = { s ->
                    if (s.isNullOrBlank()) "" else runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
                }
                val providerEnum = runCatching {
                    FileProviderType.valueOf(decode(uri.getQueryParameter("provider")))
                }.getOrDefault(FileProviderType.PRIVATE_SERVER)
                ParsedUniversalAttachment(
                    providerType = providerEnum,
                    providerLabel = decode(uri.getQueryParameter("label")).ifBlank { providerEnum.label },
                    fileId = uri.lastPathSegment.orEmpty(),
                    name = decode(uri.getQueryParameter("name")).ifBlank { "ERP_Document.pdf" },
                    sizeBytes = uri.getQueryParameter("size")?.toLongOrNull() ?: 0L,
                    mimeType = decode(uri.getQueryParameter("mime")).ifBlank { "application/pdf" },
                    viewUrl = decode(uri.getQueryParameter("url")),
                    treePath = decode(uri.getQueryParameter("path"))
                )
            }.getOrNull()
        }

        if (raw.startsWith("https://") || raw.startsWith("http://")) {
            val uri = runCatching { URI(raw) }.getOrNull()
            val fileName = uri?.path?.substringAfterLast('/')?.ifBlank { "ERP_Document" } ?: "ERP_Document"
            return ParsedUniversalAttachment(
                providerType = FileProviderType.PRIVATE_SERVER,
                providerLabel = "External Server",
                fileId = fileName,
                name = fileName,
                sizeBytes = 0L,
                mimeType = if (fileName.endsWith(".pdf", true)) "application/pdf" else "application/octet-stream",
                viewUrl = raw,
                treePath = fileName
            )
        }
        return null
    }

    fun formatPublicConfigSnapshot(config: UniversalStoragePublicConfig): JSONObject =
        publicConfigToJson(config)

    fun publicConfigToJson(config: UniversalStoragePublicConfig): JSONObject {
        fun profileObj(p: StorageConnectionProfile): JSONObject = JSONObject().apply {
            put("id", p.id)
            put("category", p.category.name)
            put("label", p.label)
            put("protocol", p.protocol.name)
            put("otherCloudProtocol", p.otherCloudProtocol.name)
            put("hostUrl", p.hostUrl.trim())
            put("port", p.port.trim())
            put("rootPath", StoragePathBuilder.sanitizeRootFolder(p.rootPath))
            put("usernameOrClientId", p.usernameOrClientId.trim())
            put("bucketOrContainer", p.bucketOrContainer.trim())
            put("region", p.region.trim().ifBlank { "us-east-1" })
            put("useTls", p.useTls)
            put("allowLanHttp", p.allowLanHttp)
            put("syncMode", p.syncMode.name)
        }
        return JSONObject().apply {
            put("activeDatabaseProvider", config.activeDatabaseProvider.name)
            put("activeFileProvider", config.activeFileProvider.name)
            put("databaseSyncMode", config.databaseSyncMode.name)
            put("fileSyncMode", config.fileSyncMode.name)
            put("liveMirrorTarget", config.liveMirrorTarget)
            put("allowLanHttp", config.allowLanHttp)
            put("lanAllowlistHosts", JSONArray(config.lanAllowlistHosts))
            put("privateDatabaseProfile", profileObj(config.privateDatabaseProfile))
            put("privateFilesProfile", profileObj(config.privateFilesProfile))
            put("otherCloudDatabaseProfile", profileObj(config.otherCloudDatabaseProfile))
            put("otherCloudFilesProfile", profileObj(config.otherCloudFilesProfile))
            put("updatedByName", config.updatedByName)
        }
    }

    fun publicConfigFromJson(obj: JSONObject?): UniversalStoragePublicConfig {
        val defaults = UniversalStoragePublicConfig()
        if (obj == null) return defaults
        fun parseProfile(src: JSONObject?, fallback: StorageConnectionProfile): StorageConnectionProfile {
            if (src == null) return fallback
            return StorageConnectionProfile(
                id = src.optString("id").ifBlank { fallback.id },
                category = runCatching { StorageDomainCategory.valueOf(src.optString("category")) }.getOrDefault(fallback.category),
                label = src.optString("label").ifBlank { fallback.label },
                protocol = runCatching { PrivateServerProtocol.valueOf(src.optString("protocol")) }.getOrDefault(fallback.protocol),
                otherCloudProtocol = runCatching { OtherCloudProtocol.valueOf(src.optString("otherCloudProtocol")) }.getOrDefault(fallback.otherCloudProtocol),
                hostUrl = src.optString("hostUrl").trim(),
                port = src.optString("port").trim(),
                rootPath = StoragePathBuilder.sanitizeRootFolder(src.optString("rootPath").ifBlank { fallback.rootPath }),
                usernameOrClientId = src.optString("usernameOrClientId").trim(),
                bucketOrContainer = src.optString("bucketOrContainer").ifBlank { fallback.bucketOrContainer },
                region = src.optString("region").ifBlank { fallback.region },
                useTls = src.optBoolean("useTls", fallback.useTls),
                allowLanHttp = src.optBoolean("allowLanHttp", fallback.allowLanHttp),
                syncMode = runCatching { StorageSyncMode.valueOf(src.optString("syncMode")) }.getOrDefault(fallback.syncMode)
            )
        }
        val allowList = mutableListOf<String>()
        val allowArr = obj.optJSONArray("lanAllowlistHosts")
        if (allowArr != null) {
            for (i in 0 until allowArr.length()) {
                val h = allowArr.optString(i).trim()
                if (h.isNotBlank()) allowList.add(h)
            }
        }
        val mirrorRaw = obj.optString("liveMirrorTarget", "NONE")
        val cleanMirror = if (mirrorRaw == "PRIVATE_SERVER" || mirrorRaw == "OTHER_CLOUD") mirrorRaw else "NONE"
        return UniversalStoragePublicConfig(
            activeDatabaseProvider = runCatching { DatabaseProviderType.valueOf(obj.optString("activeDatabaseProvider")) }.getOrDefault(defaults.activeDatabaseProvider),
            activeFileProvider = runCatching { FileProviderType.valueOf(obj.optString("activeFileProvider")) }.getOrDefault(defaults.activeFileProvider),
            databaseSyncMode = runCatching { StorageSyncMode.valueOf(obj.optString("databaseSyncMode")) }.getOrDefault(defaults.databaseSyncMode),
            fileSyncMode = runCatching { StorageSyncMode.valueOf(obj.optString("fileSyncMode")) }.getOrDefault(defaults.fileSyncMode),
            liveMirrorTarget = cleanMirror,
            allowLanHttp = obj.optBoolean("allowLanHttp", false),
            lanAllowlistHosts = allowList.distinct(),
            privateDatabaseProfile = parseProfile(obj.optJSONObject("privateDatabaseProfile"), defaults.privateDatabaseProfile),
            privateFilesProfile = parseProfile(obj.optJSONObject("privateFilesProfile"), defaults.privateFilesProfile),
            otherCloudDatabaseProfile = parseProfile(obj.optJSONObject("otherCloudDatabaseProfile"), defaults.otherCloudDatabaseProfile),
            otherCloudFilesProfile = parseProfile(obj.optJSONObject("otherCloudFilesProfile"), defaults.otherCloudFilesProfile),
            updatedByName = obj.optString("updatedByName")
        )
    }

    fun adminSecretsToJson(secrets: UniversalStorageAdminSecrets): JSONObject {
        fun secObj(s: StorageProfileSecrets): JSONObject = JSONObject().apply {
            put("passwordOrToken", s.passwordOrToken)
            put("secretAccessKey", s.secretAccessKey)
            put("customHeadersJson", s.customHeadersJson.ifBlank { "{}" })
        }
        return JSONObject().apply {
            put("privateDatabaseSecrets", secObj(secrets.privateDatabaseSecrets))
            put("privateFilesSecrets", secObj(secrets.privateFilesSecrets))
            put("otherCloudDatabaseSecrets", secObj(secrets.otherCloudDatabaseSecrets))
            put("otherCloudFilesSecrets", secObj(secrets.otherCloudFilesSecrets))
            put("updatedByName", secrets.updatedByName)
        }
    }

    fun adminSecretsFromJson(obj: JSONObject?): UniversalStorageAdminSecrets {
        val defaults = UniversalStorageAdminSecrets()
        if (obj == null) return defaults
        fun parseSec(src: JSONObject?): StorageProfileSecrets {
            if (src == null) return StorageProfileSecrets()
            return StorageProfileSecrets(
                passwordOrToken = src.optString("passwordOrToken"),
                secretAccessKey = src.optString("secretAccessKey"),
                customHeadersJson = src.optString("customHeadersJson").ifBlank { "{}" }
            )
        }
        return UniversalStorageAdminSecrets(
            privateDatabaseSecrets = parseSec(obj.optJSONObject("privateDatabaseSecrets")),
            privateFilesSecrets = parseSec(obj.optJSONObject("privateFilesSecrets")),
            otherCloudDatabaseSecrets = parseSec(obj.optJSONObject("otherCloudDatabaseSecrets")),
            otherCloudFilesSecrets = parseSec(obj.optJSONObject("otherCloudFilesSecrets")),
            updatedByName = obj.optString("updatedByName")
        )
    }

    fun encryptStorageConfigBundle(
        config: UniversalStoragePublicConfig,
        secrets: UniversalStorageAdminSecrets,
        passphrase: String,
        exportedBy: String = "GVPL Admin"
    ): Result<String> = runCatching {
        val cleanPass = passphrase.trim()
        require(cleanPass.length >= 6) { "Use an export password of at least 6 characters." }
        val rng = SecureRandom()
        val salt = ByteArray(16).also { rng.nextBytes(it) }
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val keyFactory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = keyFactory.generateSecret(PBEKeySpec(cleanPass.toCharArray(), salt, CONFIG_PBKDF2_ITERATIONS, 256)).encoded
        val secretKey = SecretKeySpec(keyBytes, "AES")

        val plainPayload = JSONObject().apply {
            put("publicConfig", publicConfigToJson(config))
            put("adminSecrets", adminSecretsToJson(secrets))
        }.toString().toByteArray(Charsets.UTF_8)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal(plainPayload)

        val exportedAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

        JSONObject().apply {
            put("format", CONFIG_ENC_FORMAT)
            put("version", 1)
            put("kdf", "PBKDF2-HMAC-SHA256")
            put("iterations", CONFIG_PBKDF2_ITERATIONS)
            put("cipher", "AES-256-GCM")
            put("exportedAt", exportedAt)
            put("exportedBy", exportedBy.trim().ifBlank { "GVPL Admin" })
            put("saltB64", Base64.encodeToString(salt, Base64.NO_WRAP))
            put("ivB64", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("ciphertextB64", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
        }.toString(2)
    }

    fun decryptStorageConfigBundle(
        encryptedJsonText: String,
        passphrase: String
    ): Result<DecryptedStorageConfigBundle> = runCatching {
        val cleanPass = passphrase.trim()
        require(cleanPass.isNotEmpty()) { "Enter the password used to encrypt this config file." }
        val envelope = JSONObject(encryptedJsonText.trim())
        require(envelope.optString("format") == CONFIG_ENC_FORMAT) {
            "Unsupported config format. Expected a GVPL encrypted storage config (.gvplcfg.json)."
        }
        val iterations = envelope.optInt("iterations", CONFIG_PBKDF2_ITERATIONS).coerceIn(10_000, 1_000_000)
        val salt = Base64.decode(envelope.getString("saltB64"), Base64.DEFAULT)
        val iv = Base64.decode(envelope.getString("ivB64"), Base64.DEFAULT)
        val ciphertext = Base64.decode(envelope.getString("ciphertextB64"), Base64.DEFAULT)

        val keyFactory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = keyFactory.generateSecret(PBEKeySpec(cleanPass.toCharArray(), salt, iterations, 256)).encoded
        val secretKey = SecretKeySpec(keyBytes, "AES")

        val plainBytes = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            cipher.doFinal(ciphertext)
        } catch (_: Exception) {
            error("Incorrect passphrase or corrupted encrypted configuration file.")
        }

        val payload = JSONObject(String(plainBytes, Charsets.UTF_8))
        val cfg = publicConfigFromJson(payload.optJSONObject("publicConfig"))
        val sec = adminSecretsFromJson(payload.optJSONObject("adminSecrets"))
        DecryptedStorageConfigBundle(
            config = cfg,
            secrets = sec,
            exportedAt = envelope.optString("exportedAt"),
            exportedBy = envelope.optString("exportedBy")
        )
    }

    fun computeCollectionManifestSha256(checks: List<CollectionIntegrityCheck>): String {
        val canonical = checks
            .sortedBy { it.collection }
            .joinToString("\n") { "${it.collection}:${it.docCount}:${it.byteSize}:${it.sourceSha256}:${it.targetSha256}:${it.verified}" }
        return sha256Hex(canonical.toByteArray(Charsets.UTF_8))
    }

    fun buildSelfHostedGatewayStarterKit(
        rootFolder: String = StoragePathBuilder.DEFAULT_ROOT_FOLDER
    ): String {
        val cleanRoot = StoragePathBuilder.sanitizeRootFolder(rootFolder)
        return """
            # ==============================================================================
            # GVPL NEXUS ERP — SELF-HOSTED PRIVATE SERVER & SFTP/LAN GATEWAY STARTER KIT
            # Works on Raspberry Pi 5 + 1 TB NVMe SSD, Office PC/NAS, Docker, or Termux
            # Zero code changes needed inside the Android or Desktop Web ERP apps.
            # ==============================================================================
            
            # 1) Node.js Express Gateway (server.js) — supports REST DB + Tree File Vault + SHA-256 Integrity
            # Run: mkdir gvpl-server && cd gvpl-server && npm init -y && npm i express cors ssh2-sftp-client
            # Env: GVPL_TOKEN=change_me_strong_token GVPL_DATA_DIR=/mnt/nvme/$cleanRoot PORT=8787
            
            const express = require('express');
            const fs = require('fs');
            const path = require('path');
            const crypto = require('crypto');
            const cors = require('cors');
            const { execFileSync } = require('child_process');
            
            const app = express();
            const PORT = Number(process.env.PORT || 8787);
            const TOKEN = process.env.GVPL_TOKEN || 'change_me_strong_token';
            const DATA_DIR = path.resolve(process.env.GVPL_DATA_DIR || './$cleanRoot');
            fs.mkdirSync(DATA_DIR, { recursive: true });
            
            app.use(cors());
            app.use(express.json({ limit: '50mb' }));
            app.use((req, res, next) => {
              const auth = (req.headers.authorization || '').replace(/^Bearer\s+/i, '').trim();
              const apiKey = String(req.headers['x-api-key'] || '').trim();
              if (auth !== TOKEN && apiKey !== TOKEN) return res.status(401).json({ ok: false, error: 'Unauthorized' });
              next();
            });
            
            function safeJoin(rel) {
              const clean = String(rel || '').replace(/\\/g, '/').replace(/^\/+/, '');
              const target = path.resolve(DATA_DIR, clean);
              if (!target.startsWith(DATA_DIR)) throw new Error('Path traversal rejected');
              return target;
            }
            
            function sha256(buf) {
              return crypto.createHash('sha256').update(buf).digest('hex');
            }
            
            app.get('/api/health', (req, res) => {
              let freeBytes = null;
              try {
                const out = execFileSync('df', ['-B1', DATA_DIR]).toString().trim().split('\n')[1].split(/\s+/);
                freeBytes = Number(out[3]) || null;
              } catch (_) {}
              res.json({ ok: true, service: 'GVPL_PRIVATE_SERVER', canRead: true, canWrite: true, freeBytes });
            });
            
            app.post('/api/files/upload', express.raw({ type: '*/*', limit: '100mb' }), (req, res) => {
              const treePath = String(req.query.path || 'Store/Main_Storage/Total_Stock/file.bin');
              const dest = safeJoin(treePath);
              fs.mkdirSync(path.dirname(dest), { recursive: true });
              const buf = Buffer.isBuffer(req.body) ? req.body : Buffer.from(JSON.stringify(req.body || {}));
              fs.writeFileSync(dest, buf);
              res.json({ ok: true, path: treePath, sizeBytes: buf.length, sha256: sha256(buf) });
            });
            
            app.get('/api/files/download', (req, res) => {
              const target = safeJoin(String(req.query.path || ''));
              if (!fs.existsSync(target)) return res.status(404).json({ ok: false, error: 'Not found' });
              res.sendFile(target);
            });
            
            app.post('/api/db/collections/:name', express.raw({ type: '*/*', limit: '50mb' }), (req, res) => {
              const colFile = safeJoin('System_Backups/Database_JSON_Snapshots/collections/' + req.params.name + '.json');
              fs.mkdirSync(path.dirname(colFile), { recursive: true });
              const buf = Buffer.isBuffer(req.body) ? req.body : Buffer.from(JSON.stringify(req.body || {}, null, 2));
              fs.writeFileSync(colFile, buf);
              res.json({ ok: true, collection: req.params.name, sizeBytes: buf.length, sha256: sha256(buf) });
            });
            
            app.get('/api/db/collections/:name', (req, res) => {
              const colFile = safeJoin('System_Backups/Database_JSON_Snapshots/collections/' + req.params.name + '.json');
              if (!fs.existsSync(colFile)) return res.json({ ok: true, docs: {} });
              res.type('application/json').send(fs.readFileSync(colFile, 'utf8'));
            });
            
            app.listen(PORT, '0.0.0.0', () => console.log('GVPL Private Gateway listening on :' + PORT));
            
            # 2) Recommended Public HTTPS Without Port Forwarding (Raspberry Pi / Office PC):
            #    cloudflared tunnel --url http://localhost:8787
            #    OR tailscale serve https / http://localhost:8787
        """.trimIndent()
    }
}
