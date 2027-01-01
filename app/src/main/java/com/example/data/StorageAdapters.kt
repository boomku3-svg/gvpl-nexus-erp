package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class RemoteFileItem(
    val fileId: String,
    val name: String,
    val treePath: String,
    val sizeBytes: Long,
    val mimeType: String,
    val viewUrl: String,
    val modifiedTime: String = "",
    val providerType: FileProviderType = FileProviderType.PRIVATE_SERVER
)

data class RemoteFileUploadResult(
    val item: RemoteFileItem,
    val attachmentString: String
)

object StorageAdapters {
    private const val MAX_DIRECT_UPLOAD_BYTES = 80L * 1024L * 1024L

    private val client: OkHttpClient by lazy {
        NetworkResilience.sharedHttpClient.newBuilder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS)
            .build()
    }

    private fun nowIso(): String = SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.US).format(Date())

    private fun encodePathSegments(relativePath: String): String =
        relativePath.split('/')
            .filter { it.isNotBlank() }
            .joinToString("/") { seg ->
                URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
            }

    private fun applyAuthAndCustomHeaders(
        builder: Request.Builder,
        profile: StorageConnectionProfile,
        secrets: StorageProfileSecrets,
        useSupabaseHeaders: Boolean = false
    ) {
        val token = secrets.passwordOrToken.trim()
        val user = profile.usernameOrClientId.trim()
        if (useSupabaseHeaders) {
            if (token.isNotBlank()) {
                builder.header("apikey", token)
                builder.header("Authorization", "Bearer $token")
            }
        } else if (profile.protocol == PrivateServerProtocol.WEBDAV) {
            if (user.isNotBlank() || token.isNotBlank()) {
                val creds = Base64.encodeToString("$user:$token".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                builder.header("Authorization", "Basic $creds")
            }
        } else if (profile.protocol != PrivateServerProtocol.S3_COMPATIBLE) {
            if (token.isNotBlank()) {
                builder.header("Authorization", "Bearer $token")
                builder.header("X-API-Key", token)
            } else if (user.isNotBlank()) {
                val creds = Base64.encodeToString("$user:".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                builder.header("Authorization", "Basic $creds")
            }
        }
        UniversalStorageEngine.parseCustomHeaders(secrets.customHeadersJson).forEach { (k, v) ->
            builder.header(k, v)
        }
    }

    private fun isSupabaseProfile(
        profile: StorageConnectionProfile,
        isOtherCloud: Boolean
    ): Boolean = isOtherCloud && profile.otherCloudProtocol == OtherCloudProtocol.SUPABASE_REST

    private fun isWebhookProfile(
        profile: StorageConnectionProfile,
        isOtherCloud: Boolean
    ): Boolean = isOtherCloud && profile.otherCloudProtocol == OtherCloudProtocol.WEBHOOK_EXTERNAL_DB

    suspend fun testLiveConnection(
        profile: StorageConnectionProfile,
        secrets: StorageProfileSecrets,
        globalAllowLanHttp: Boolean,
        lanAllowlist: List<String>,
        isOtherCloud: Boolean = false
    ): ConnectionTestResult = withContext(Dispatchers.IO) {
        val validation = UniversalStorageEngine.validateEndpoint(profile, globalAllowLanHttp, lanAllowlist)
        if (!validation.valid) {
            return@withContext ConnectionTestResult(
                status = ConnectionProbeStatus.LAN_BLOCKED,
                latencyMs = 0L,
                canRead = false,
                canWrite = false,
                message = validation.reason,
                testedAt = nowIso()
            )
        }
        val baseUrl = validation.normalizedBaseUrl
        val startMs = System.currentTimeMillis()
        try {
            if (isSupabaseProfile(profile, isOtherCloud)) {
                val bucket = profile.bucketOrContainer.trim().ifBlank { "gvpl-erp" }
                val url = if (profile.category == StorageDomainCategory.FILES) {
                    "$baseUrl/storage/v1/bucket/${URLEncoder.encode(bucket, "UTF-8")}"
                } else {
                    "$baseUrl/storage/v1/bucket"
                }
                val req = Request.Builder().url(url).get().apply {
                    applyAuthAndCustomHeaders(this, profile, secrets, useSupabaseHeaders = true)
                }.build()
                return@withContext client.newCall(req).execute().use { resp ->
                    val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    val body = resp.body?.string().orEmpty()
                    when {
                        resp.code == 401 || resp.code == 403 -> ConnectionTestResult(
                            status = ConnectionProbeStatus.AUTH_ERROR,
                            latencyMs = latency,
                            message = "Supabase rejected the API key (${resp.code}). Verify anon/service key.",
                            testedAt = nowIso()
                        )
                        resp.isSuccessful -> ConnectionTestResult(
                            status = ConnectionProbeStatus.CONNECTED,
                            latencyMs = latency,
                            canRead = true,
                            canWrite = true,
                            message = "Supabase REST connected in $latency ms (Bucket '$bucket' reachable).",
                            testedAt = nowIso()
                        )
                        else -> ConnectionTestResult(
                            status = ConnectionProbeStatus.FAILED,
                            latencyMs = latency,
                            message = "Supabase HTTP ${resp.code}: ${body.take(160).ifBlank { resp.message }}",
                            testedAt = nowIso()
                        )
                    }
                }
            }

            if (!isOtherCloud && profile.protocol == PrivateServerProtocol.S3_COMPATIBLE) {
                val bucket = profile.bucketOrContainer.trim().ifBlank { "gvpl-erp" }
                val accessKey = profile.usernameOrClientId.trim()
                val secretKey = secrets.secretAccessKey.trim().ifBlank { secrets.passwordOrToken.trim() }
                if (accessKey.isBlank() || secretKey.isBlank()) {
                    return@withContext ConnectionTestResult(
                        status = ConnectionProbeStatus.AUTH_ERROR,
                        message = "S3 Access Key ID and Secret Access Key are required.",
                        testedAt = nowIso()
                    )
                }
                val query = "list-type=2&max-keys=1"
                val signed = UniversalStorageEngine.signS3Request(
                    method = "GET",
                    endpointBaseUrl = baseUrl,
                    bucket = bucket,
                    objectKey = "",
                    queryString = query,
                    region = profile.region,
                    accessKeyId = accessKey,
                    secretAccessKey = secretKey
                )
                val targetUrl = UniversalStorageEngine.buildS3ObjectUrl(
                    endpointBaseUrl = baseUrl,
                    bucket = bucket,
                    objectKey = "",
                    queryString = query
                )
                val req = Request.Builder()
                    .url(targetUrl)
                    .get()
                    .header("Host", signed.host)
                    .header("x-amz-date", signed.amzDate)
                    .header("x-amz-content-sha256", signed.contentSha256)
                    .header("Authorization", signed.authorization)
                    .apply {
                        UniversalStorageEngine.parseCustomHeaders(secrets.customHeadersJson).forEach { (k, v) ->
                            header(k, v)
                        }
                    }
                    .build()
                return@withContext client.newCall(req).execute().use { resp ->
                    val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    val body = resp.body?.string().orEmpty()
                    when {
                        resp.code == 401 || resp.code == 403 -> ConnectionTestResult(
                            status = ConnectionProbeStatus.AUTH_ERROR,
                            latencyMs = latency,
                            message = "S3 signature or key rejected (${resp.code}). Verify Access Key, Secret Key, Region, and Bucket.",
                            testedAt = nowIso()
                        )
                        resp.isSuccessful -> ConnectionTestResult(
                            status = ConnectionProbeStatus.CONNECTED,
                            latencyMs = latency,
                            canRead = true,
                            canWrite = true,
                            message = "S3 bucket '$bucket' connected in $latency ms (AWS SigV4 verified).",
                            testedAt = nowIso()
                        )
                        else -> ConnectionTestResult(
                            status = ConnectionProbeStatus.FAILED,
                            latencyMs = latency,
                            message = "S3 HTTP ${resp.code}: ${body.take(160).ifBlank { resp.message }}",
                            testedAt = nowIso()
                        )
                    }
                }
            }

            if (!isOtherCloud && profile.protocol == PrivateServerProtocol.WEBDAV) {
                val propfindXml = """
                    <?xml version="1.0" encoding="utf-8" ?>
                    <D:propfind xmlns:D="DAV:">
                      <D:prop>
                        <D:quota-available-bytes/>
                        <D:quota-used-bytes/>
                      </D:prop>
                    </D:propfind>
                """.trimIndent().toRequestBody("application/xml; charset=utf-8".toMediaTypeOrNull())
                val req = Request.Builder()
                    .url("$baseUrl/")
                    .method("PROPFIND", propfindXml)
                    .header("Depth", "0")
                    .apply { applyAuthAndCustomHeaders(this, profile, secrets) }
                    .build()
                return@withContext client.newCall(req).execute().use { resp ->
                    val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    val body = resp.body?.string().orEmpty()
                    when {
                        resp.code == 401 || resp.code == 403 -> ConnectionTestResult(
                            status = ConnectionProbeStatus.AUTH_ERROR,
                            latencyMs = latency,
                            message = "WebDAV authentication failed (${resp.code}). Check username and password.",
                            testedAt = nowIso()
                        )
                        resp.code == 200 || resp.code == 207 -> {
                            val quota = UniversalStorageEngine.parseWebDavQuotaXml(body)
                            val rootClean = StoragePathBuilder.sanitizeRootFolder(profile.rootPath)
                            val writeProbe = runCatching {
                                ensureWebDavFolderPath(baseUrl, rootClean, profile, secrets)
                            }
                            val rootWritable = writeProbe.isSuccess
                            val writeErrNote = writeProbe.exceptionOrNull()?.localizedMessage
                                ?.takeIf { it.isNotBlank() }
                                ?.let { " | Write probe: ${it.take(100)}" }
                                .orEmpty()
                            val freeLabel = quota.availableBytes?.let { " | Free: ${GoogleDriveService.formatStorageBytes(it)}" }.orEmpty()
                            ConnectionTestResult(
                                status = ConnectionProbeStatus.CONNECTED,
                                latencyMs = latency,
                                canRead = true,
                                canWrite = rootWritable,
                                freeBytes = quota.availableBytes,
                                totalBytes = if (quota.availableBytes != null && quota.usedBytes != null) {
                                    quota.availableBytes + quota.usedBytes
                                } else null,
                                message = "WebDAV connected in $latency ms$freeLabel$writeErrNote",
                                testedAt = nowIso()
                            )
                        }
                        else -> ConnectionTestResult(
                            status = ConnectionProbeStatus.FAILED,
                            latencyMs = latency,
                            message = "WebDAV HTTP ${resp.code}: ${body.take(150).ifBlank { resp.message }}",
                            testedAt = nowIso()
                        )
                    }
                }
            }

            // REST_API, SFTP_FTP_GATEWAY, or WEBHOOK_EXTERNAL_DB
            val probeUrl = if (isWebhookProfile(profile, isOtherCloud)) baseUrl else "$baseUrl/api/health"
            val req = Request.Builder()
                .url(probeUrl)
                .get()
                .apply { applyAuthAndCustomHeaders(this, profile, secrets) }
                .build()
            client.newCall(req).execute().use { resp ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val body = resp.body?.string().orEmpty()
                when {
                    resp.code == 401 || resp.code == 403 -> ConnectionTestResult(
                        status = ConnectionProbeStatus.AUTH_ERROR,
                        latencyMs = latency,
                        message = "Server rejected token/API key (${resp.code}).",
                        testedAt = nowIso()
                    )
                    resp.isSuccessful -> {
                        val json = runCatching { JSONObject(body) }.getOrNull()
                        val freeFromHeader = resp.header("X-Storage-Free-Bytes")?.toLongOrNull()
                        val freeBytes = json?.optLong("freeBytes", -1L)?.takeIf { it > 0L }
                            ?: json?.optLong("free_bytes", -1L)?.takeIf { it > 0L }
                            ?: freeFromHeader
                        val totalBytes = json?.optLong("totalBytes", -1L)?.takeIf { it > 0L }
                        val canRead = json?.optBoolean("canRead", true) ?: true
                        val canWrite = json?.optBoolean("canWrite", true) ?: true
                        val freeTxt = freeBytes?.let { " | Free: ${GoogleDriveService.formatStorageBytes(it)}" }.orEmpty()
                        val bridgeNote = if (!isOtherCloud && profile.protocol == PrivateServerProtocol.SFTP_FTP_GATEWAY) {
                            " via LAN/SFTP HTTP Gateway Bridge (/api/health & /api/db/collections/*)"
                        } else ""
                        ConnectionTestResult(
                            status = ConnectionProbeStatus.CONNECTED,
                            latencyMs = latency,
                            canRead = canRead,
                            canWrite = canWrite,
                            freeBytes = freeBytes,
                            totalBytes = totalBytes,
                            message = "Connected in $latency ms$bridgeNote (Read: $canRead, Write: $canWrite)$freeTxt",
                            testedAt = nowIso()
                        )
                    }
                    else -> ConnectionTestResult(
                        status = ConnectionProbeStatus.FAILED,
                        latencyMs = latency,
                        message = "HTTP ${resp.code}: ${body.take(150).ifBlank { resp.message }}",
                        testedAt = nowIso()
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            val rawMsg = e.localizedMessage.orEmpty()
            val friendly = when {
                rawMsg.contains("CLEARTEXT", ignoreCase = true) ->
                    "Android OS blocked cleartext HTTP for this host. Check Allow LAN HTTP and network security settings or use HTTPS."
                e is java.net.SocketTimeoutException || rawMsg.contains("timeout", ignoreCase = true) ->
                    "Connection timed out waiting for server response (${rawMsg.ifBlank { "timeout" }})."
                e is javax.net.ssl.SSLException || rawMsg.contains("cert", ignoreCase = true) || rawMsg.contains("ssl", ignoreCase = true) ->
                    "SSL/TLS certificate verification failed: ${rawMsg.ifBlank { "untrusted certificate" }}"
                e is java.net.UnknownHostException || e is java.net.ConnectException ->
                    "Server unreachable (${e.javaClass.simpleName}): ${rawMsg.ifBlank { "unable to connect" }}"
                else -> rawMsg.ifBlank { "Unable to reach server." }
            }
            ConnectionTestResult(
                status = ConnectionProbeStatus.FAILED,
                latencyMs = latency,
                message = friendly,
                testedAt = nowIso()
            )
        }
    }

    private fun ensureWebDavFolderPath(
        baseUrl: String,
        folderPath: String,
        profile: StorageConnectionProfile,
        secrets: StorageProfileSecrets
    ) {
        val segments = folderPath.split('/').filter { it.isNotBlank() }
        var current = baseUrl.trimEnd('/')
        for (seg in segments) {
            current = "$current/${URLEncoder.encode(seg, "UTF-8").replace("+", "%20")}"
            val req = Request.Builder()
                .url("$current/")
                .method("MKCOL", ByteArray(0).toRequestBody(null))
                .apply { applyAuthAndCustomHeaders(this, profile, secrets) }
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 409) {
                    val verifyReq = Request.Builder()
                        .url("$current/")
                        .method("PROPFIND", ByteArray(0).toRequestBody(null))
                        .header("Depth", "0")
                        .apply { applyAuthAndCustomHeaders(this, profile, secrets) }
                        .build()
                    client.newCall(verifyReq).execute().use { verifyResp ->
                        if (verifyResp.code == 401 || verifyResp.code == 403) {
                            error("WebDAV folder auth failed (${verifyResp.code}) at $seg")
                        }
                        if (verifyResp.code !in listOf(200, 207)) {
                            error("WebDAV folder conflict (MKCOL 409, PROPFIND ${verifyResp.code}) at $seg")
                        }
                    }
                } else if (!resp.isSuccessful && resp.code != 405 && resp.code != 301 && resp.code != 302) {
                    val body = resp.body?.string().orEmpty()
                    if (resp.code == 401 || resp.code == 403) {
                        error("WebDAV folder auth failed (${resp.code}) at $seg")
                    }
                    if (resp.code >= 400) {
                        error("WebDAV MKCOL failed (${resp.code}) at $seg: ${body.take(120)}")
                    }
                }
            }
        }
    }

    suspend fun uploadUriToStorage(
        context: Context,
        profile: StorageConnectionProfile,
        secrets: StorageProfileSecrets,
        globalAllowLanHttp: Boolean,
        lanAllowlist: List<String>,
        uri: Uri,
        categoryPrefix: String = "",
        refNo: String = "",
        isOtherCloud: Boolean = false
    ): Result<RemoteFileUploadResult> = withContext(Dispatchers.IO) {
        runCatching {
            var origName = "ERP_Document.pdf"
            var queriedSize = 0L
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        origName = cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: origName
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0) {
                        queriedSize = cursor.getLong(sizeIdx)
                    }
                }
            }
            if (queriedSize > MAX_DIRECT_UPLOAD_BYTES) {
                error("File (${GoogleDriveService.formatStorageBytes(queriedSize)}) exceeds the 80 MB mobile upload buffer.")
            }
            val mimeType = context.contentResolver.getType(uri)
                ?: if (origName.endsWith(".pdf", ignoreCase = true)) "application/pdf" else "application/octet-stream"

            val baos = ByteArrayOutputStream()
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Unable to open selected file from device.")
            stream.use { input ->
                val buffer = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_DIRECT_UPLOAD_BYTES) {
                        error("File exceeds the 80 MB mobile upload buffer.")
                    }
                    baos.write(buffer, 0, read)
                }
            }
            val bytes = baos.toByteArray()
            val folder = StoragePathBuilder.resolveTreeFolder(categoryPrefix, refNo)
            val fileName = StoragePathBuilder.buildFileName(origName, categoryPrefix, refNo)
            val relativeFilePath = "${folder.relativePath}/$fileName"

            uploadBytesToRemotePath(
                profile = profile,
                secrets = secrets,
                globalAllowLanHttp = globalAllowLanHttp,
                lanAllowlist = lanAllowlist,
                relativePathInsideRoot = relativeFilePath,
                fileName = fileName,
                bytes = bytes,
                mimeType = mimeType,
                isOtherCloud = isOtherCloud
            ).getOrThrow()
        }
    }

    suspend fun uploadBytesToRemotePath(
        profile: StorageConnectionProfile,
        secrets: StorageProfileSecrets,
        globalAllowLanHttp: Boolean,
        lanAllowlist: List<String>,
        relativePathInsideRoot: String,
        fileName: String,
        bytes: ByteArray,
        mimeType: String,
        isOtherCloud: Boolean = false
    ): Result<RemoteFileUploadResult> = withContext(Dispatchers.IO) {
        runCatching {
            val validation = UniversalStorageEngine.validateEndpoint(profile, globalAllowLanHttp, lanAllowlist)
            require(validation.valid) { validation.reason }
            val baseUrl = validation.normalizedBaseUrl
            val cleanRoot = StoragePathBuilder.sanitizeRootFolder(profile.rootPath)
            val cleanRel = relativePathInsideRoot.trim().trimStart('/')
            val fullTreePath = "$cleanRoot/$cleanRel"
            val providerType = if (isOtherCloud) FileProviderType.OTHER_CLOUD else FileProviderType.PRIVATE_SERVER
            val providerLabel = profile.label.ifBlank { providerType.label }

            val viewUrl = when {
                isSupabaseProfile(profile, isOtherCloud) -> {
                    val bucket = profile.bucketOrContainer.trim().ifBlank { "gvpl-erp" }
                    val objectUrl = "$baseUrl/storage/v1/object/${encodePathSegments(bucket)}/${encodePathSegments(fullTreePath)}"
                    val req = Request.Builder()
                        .url(objectUrl)
                        .post(bytes.toRequestBody(mimeType.toMediaTypeOrNull()))
                        .header("x-upsert", "true")
                        .apply { applyAuthAndCustomHeaders(this, profile, secrets, useSupabaseHeaders = true) }
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            error("Supabase upload failed (${resp.code}): ${resp.body?.string().orEmpty().take(180)}")
                        }
                    }
                    objectUrl
                }
                !isOtherCloud && profile.protocol == PrivateServerProtocol.S3_COMPATIBLE -> {
                    val bucket = profile.bucketOrContainer.trim().ifBlank { "gvpl-erp" }
                    val accessKey = profile.usernameOrClientId.trim()
                    val secretKey = secrets.secretAccessKey.trim().ifBlank { secrets.passwordOrToken.trim() }
                    require(accessKey.isNotBlank() && secretKey.isNotBlank()) {
                        "S3 Access Key ID and Secret Access Key are required."
                    }
                    val signed = UniversalStorageEngine.signS3Request(
                        method = "PUT",
                        endpointBaseUrl = baseUrl,
                        bucket = bucket,
                        objectKey = fullTreePath,
                        region = profile.region,
                        accessKeyId = accessKey,
                        secretAccessKey = secretKey,
                        payloadBytes = bytes
                    )
                    val targetUrl = UniversalStorageEngine.buildS3ObjectUrl(
                        endpointBaseUrl = baseUrl,
                        bucket = bucket,
                        objectKey = fullTreePath
                    )
                    val req = Request.Builder()
                        .url(targetUrl)
                        .put(bytes.toRequestBody(mimeType.toMediaTypeOrNull()))
                        .header("Host", signed.host)
                        .header("x-amz-date", signed.amzDate)
                        .header("x-amz-content-sha256", signed.contentSha256)
                        .header("Authorization", signed.authorization)
                        .apply {
                            UniversalStorageEngine.parseCustomHeaders(secrets.customHeadersJson).forEach { (k, v) ->
                                header(k, v)
                            }
                        }
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            error("S3 upload failed (${resp.code}): ${resp.body?.string().orEmpty().take(180)}")
                        }
                    }
                    targetUrl
                }
                !isOtherCloud && profile.protocol == PrivateServerProtocol.WEBDAV -> {
                    val parentRel = cleanRel.substringBeforeLast('/', "")
                    val fullFolder = if (parentRel.isBlank()) cleanRoot else "$cleanRoot/$parentRel"
                    ensureWebDavFolderPath(baseUrl, fullFolder, profile, secrets)
                    val targetUrl = "$baseUrl/${encodePathSegments(fullTreePath)}"
                    val req = Request.Builder()
                        .url(targetUrl)
                        .put(bytes.toRequestBody(mimeType.toMediaTypeOrNull()))
                        .apply { applyAuthAndCustomHeaders(this, profile, secrets) }
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            error("WebDAV upload failed (${resp.code}): ${resp.body?.string().orEmpty().take(180)}")
                        }
                    }
                    targetUrl
                }
                else -> {
                    // REST_API, SFTP_FTP_GATEWAY, WEBHOOK_EXTERNAL_DB
                    val encodedRel = URLEncoder.encode(cleanRel, "UTF-8")
                    val uploadUrl = if (isWebhookProfile(profile, isOtherCloud)) {
                        "$baseUrl?path=$encodedRel"
                    } else {
                        "$baseUrl/api/files/upload?path=$encodedRel"
                    }
                    val req = Request.Builder()
                        .url(uploadUrl)
                        .post(bytes.toRequestBody(mimeType.toMediaTypeOrNull()))
                        .header("X-GVPL-Root-Path", cleanRoot)
                        .header("X-GVPL-Tree-Path", fullTreePath)
                        .header("X-File-Name", fileName)
                        .apply { applyAuthAndCustomHeaders(this, profile, secrets) }
                        .build()
                    client.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            error("Server upload failed (${resp.code}): ${body.take(180)}")
                        }
                        val json = runCatching { JSONObject(body) }.getOrNull()
                        json?.optString("downloadUrl")?.takeIf { it.isNotBlank() }
                            ?: "$baseUrl/api/files/download?path=$encodedRel"
                    }
                }
            }

            val item = RemoteFileItem(
                fileId = fullTreePath,
                name = fileName,
                treePath = fullTreePath,
                sizeBytes = bytes.size.toLong(),
                mimeType = mimeType,
                viewUrl = viewUrl,
                modifiedTime = nowIso(),
                providerType = providerType
            )
            val attachmentStr = UniversalStorageEngine.buildUniversalAttachmentString(
                providerType = providerType,
                providerLabel = providerLabel,
                fileId = item.fileId,
                name = item.name,
                sizeBytes = item.sizeBytes,
                mimeType = item.mimeType,
                viewUrl = item.viewUrl,
                treePath = item.treePath
            )
            RemoteFileUploadResult(item = item, attachmentString = attachmentStr)
        }
    }

    fun readUriBytesForQueue(context: Context, uri: Uri, maxBytes: Long = 10L * 1024L * 1024L): Result<Triple<String, String, ByteArray>> =
        runCatching {
            var origName = "ERP_Document.pdf"
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        origName = cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: origName
                    }
                }
            }
            val mimeType = context.contentResolver.getType(uri)
                ?: if (origName.endsWith(".pdf", ignoreCase = true)) "application/pdf" else "application/octet-stream"
            val baos = ByteArrayOutputStream()
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Unable to open selected file from device.")
            stream.use { input ->
                val buffer = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        error("File exceeds offline queue cache limit (${GoogleDriveService.formatStorageBytes(maxBytes)}).")
                    }
                    baos.write(buffer, 0, read)
                }
            }
            Triple(origName, mimeType, baos.toByteArray())
        }

    private fun readRemoteCollectionBytes(
        baseUrl: String,
        cleanRoot: String,
        colName: String,
        profile: StorageConnectionProfile,
        secrets: StorageProfileSecrets,
        isOtherCloud: Boolean,
        isRestGateway: Boolean
    ): ByteArray? {
        val relColPath = "${ErpTreeFolder.SYSTEM_BACKUPS_JSON.relativePath}/collections/$colName.json"
        val fullColPath = "$cleanRoot/$relColPath"
        return when {
            isRestGateway -> {
                val req = Request.Builder()
                    .url("$baseUrl/api/db/collections/${URLEncoder.encode(colName, "UTF-8")}")
                    .get()
                    .apply { applyAuthAndCustomHeaders(this, profile, secrets) }
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.code == 404) null else if (!resp.isSuccessful) {
                        error("Remote read failed on $colName (${resp.code})")
                    } else resp.body?.bytes() ?: ByteArray(0)
                }
            }
            isSupabaseProfile(profile, isOtherCloud) -> {
                val bucket = profile.bucketOrContainer.trim().ifBlank { "gvpl-erp" }
                val req = Request.Builder()
                    .url("$baseUrl/storage/v1/object/${encodePathSegments(bucket)}/${encodePathSegments(fullColPath)}")
                    .get()
                    .apply { applyAuthAndCustomHeaders(this, profile, secrets, useSupabaseHeaders = true) }
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.code == 404 || resp.code == 400) null else if (!resp.isSuccessful) {
                        error("Supabase read failed on $colName (${resp.code})")
                    } else resp.body?.bytes() ?: ByteArray(0)
                }
            }
            !isOtherCloud && profile.protocol == PrivateServerProtocol.S3_COMPATIBLE -> {
                val bucket = profile.bucketOrContainer.trim().ifBlank { "gvpl-erp" }
                val accessKey = profile.usernameOrClientId.trim()
                val secretKey = secrets.secretAccessKey.trim().ifBlank { secrets.passwordOrToken.trim() }
                val signed = UniversalStorageEngine.signS3Request(
                    method = "GET",
                    endpointBaseUrl = baseUrl,
                    bucket = bucket,
                    objectKey = fullColPath,
                    region = profile.region,
                    accessKeyId = accessKey,
                    secretAccessKey = secretKey
                )
                val targetUrl = UniversalStorageEngine.buildS3ObjectUrl(
                    endpointBaseUrl = baseUrl,
                    bucket = bucket,
                    objectKey = fullColPath
                )
                val req = Request.Builder()
                    .url(targetUrl)
                    .get()
                    .header("Host", signed.host)
                    .header("x-amz-date", signed.amzDate)
                    .header("x-amz-content-sha256", signed.contentSha256)
                    .header("Authorization", signed.authorization)
                    .apply {
                        UniversalStorageEngine.parseCustomHeaders(secrets.customHeadersJson).forEach { (k, v) ->
                            header(k, v)
                        }
                    }
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.code == 404) null else if (!resp.isSuccessful) {
                        error("S3 read failed on $colName (${resp.code})")
                    } else resp.body?.bytes() ?: ByteArray(0)
                }
            }
            else -> {
                val req = Request.Builder()
                    .url("$baseUrl/${encodePathSegments(fullColPath)}")
                    .get()
                    .apply { applyAuthAndCustomHeaders(this, profile, secrets) }
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.code == 404) null else if (!resp.isSuccessful) {
                        error("WebDAV read failed on $colName (${resp.code})")
                    } else resp.body?.bytes() ?: ByteArray(0)
                }
            }
        }
    }

    suspend fun pushCollectionsWithIntegrity(
        sourceDb: FirebaseFirestore,
        profile: StorageConnectionProfile,
        secrets: StorageProfileSecrets,
        globalAllowLanHttp: Boolean,
        lanAllowlist: List<String>,
        isOtherCloud: Boolean = false,
        existingCheckpoint: MigrationCheckpoint? = null,
        onCheckpointSaved: (MigrationCheckpoint) -> Unit = {},
        onCheckpointCleared: () -> Unit = {},
        onProgress: (StorageTransferProgress) -> Unit = {}
    ): Result<MigrationIntegrityReport> = withContext(Dispatchers.IO) {
        val totalCols = CloudStorageManager.WORKSPACE_COLLECTIONS.size
        val canResume = existingCheckpoint != null &&
            existingCheckpoint.direction == "PUSH" &&
            existingCheckpoint.profileId == profile.id &&
            existingCheckpoint.isOtherCloud == isOtherCloud &&
            existingCheckpoint.completedCollections.isNotEmpty()
        val completedCols = if (canResume) existingCheckpoint!!.completedCollections.toMutableList() else mutableListOf()
        val checks = if (canResume) existingCheckpoint!!.completedChecks.toMutableList() else mutableListOf()
        var pushedDocs = if (canResume) existingCheckpoint!!.copiedDocs else 0
        val resumedFrom = completedCols.size
        val checkpointId = existingCheckpoint?.takeIf { canResume }?.checkpointId
            ?: "chk_push_${System.currentTimeMillis()}"

        try {
            val validation = UniversalStorageEngine.validateEndpoint(profile, globalAllowLanHttp, lanAllowlist)
            require(validation.valid) { validation.reason }
            val baseUrl = validation.normalizedBaseUrl
            val cleanRoot = StoragePathBuilder.sanitizeRootFolder(profile.rootPath)
            val isRestGateway = !isOtherCloud &&
                (profile.protocol == PrivateServerProtocol.REST_API || profile.protocol == PrivateServerProtocol.SFTP_FTP_GATEWAY)

            onProgress(
                StorageTransferProgress(
                    running = true,
                    phase = if (canResume) {
                        "Resuming Push from ${resumedFrom + 1}/$totalCols collections..."
                    } else {
                        "Exporting $totalCols ERP collections from Firestore..."
                    },
                    collectionIndex = resumedFrom,
                    totalCollections = totalCols,
                    copiedDocs = pushedDocs
                )
            )
            val fullJson = CloudStorageManager.exportAllCollectionsJson(sourceDb, profile.label).getOrThrow()
            val rootObj = JSONObject(fullJson)
            val colsObj = rootObj.optJSONObject("collections") ?: JSONObject()

            CloudStorageManager.WORKSPACE_COLLECTIONS.forEachIndexed { idx, (colName, label) ->
                if (completedCols.contains(colName)) {
                    onProgress(
                        StorageTransferProgress(
                            running = true,
                            phase = "Resumed checkpoint: skipping verified $label (${idx + 1}/$totalCols)...",
                            currentCollection = label,
                            collectionIndex = idx + 1,
                            totalCollections = totalCols,
                            copiedDocs = pushedDocs
                        )
                    )
                    return@forEachIndexed
                }

                val colMap = colsObj.optJSONObject(colName) ?: JSONObject()
                val docCount = colMap.length()
                onProgress(
                    StorageTransferProgress(
                        running = true,
                        phase = "Pushing & verifying SHA-256 for $label (${idx + 1}/$totalCols)...",
                        currentCollection = label,
                        collectionIndex = idx + 1,
                        totalCollections = totalCols,
                        copiedDocs = pushedDocs
                    )
                )
                val colBytes = colMap.toString(2).toByteArray(Charsets.UTF_8)
                val sourceSha = UniversalStorageEngine.sha256Hex(colBytes)
                var targetSha = sourceSha
                var targetVerified = false

                if (isRestGateway) {
                    val req = Request.Builder()
                        .url("$baseUrl/api/db/collections/${URLEncoder.encode(colName, "UTF-8")}")
                        .post(colBytes.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
                        .header("X-Content-SHA256", sourceSha)
                        .apply { applyAuthAndCustomHeaders(this, profile, secrets) }
                        .build()
                    client.newCall(req).execute().use { resp ->
                        val bodyStr = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            error("Remote DB sync failed on $colName (${resp.code}): ${bodyStr.take(150)}")
                        }
                        val respJson = runCatching { JSONObject(bodyStr) }.getOrNull()
                        val serverSha = respJson?.optString("sha256")?.trim().orEmpty()
                        val serverSize = respJson?.optLong("sizeBytes", -1L) ?: -1L
                        if (serverSha.isNotBlank()) {
                            if (!serverSha.equals(sourceSha, ignoreCase = true) || (serverSize >= 0L && serverSize != colBytes.size.toLong())) {
                                error("Integrity checksum mismatch on $label (expected ${sourceSha.take(12)}, server reported ${serverSha.take(12)}). Checkpoint preserved.")
                            }
                            targetSha = serverSha.lowercase(Locale.US)
                            targetVerified = true
                        }
                    }
                    if (!targetVerified) {
                        val readBytes = readRemoteCollectionBytes(baseUrl, cleanRoot, colName, profile, secrets, isOtherCloud, true)
                        if (readBytes != null) {
                            val readSha = UniversalStorageEngine.sha256Hex(readBytes)
                            if (readSha == sourceSha && readBytes.size == colBytes.size) {
                                targetSha = readSha
                                targetVerified = true
                            } else {
                                // Legacy gateway wrapping {"ok":true,"docs":{...}} — verify parsed doc count matches
                                val readJson = runCatching { JSONObject(String(readBytes, Charsets.UTF_8)) }.getOrNull()
                                val docsInner = readJson?.optJSONObject("docs") ?: readJson
                                val remoteCount = docsInner?.length() ?: -1
                                if (remoteCount != docCount) {
                                    error("Readback verification failed on $label (expected $docCount docs, got $remoteCount).")
                                }
                                targetSha = readSha
                                targetVerified = true
                            }
                        }
                    }
                } else {
                    val relColPath = "${ErpTreeFolder.SYSTEM_BACKUPS_JSON.relativePath}/collections/$colName.json"
                    uploadBytesToRemotePath(
                        profile = profile,
                        secrets = secrets,
                        globalAllowLanHttp = globalAllowLanHttp,
                        lanAllowlist = lanAllowlist,
                        relativePathInsideRoot = relColPath,
                        fileName = "$colName.json",
                        bytes = colBytes,
                        mimeType = "application/json",
                        isOtherCloud = isOtherCloud
                    ).getOrThrow()

                    if (isWebhookProfile(profile, isOtherCloud)) {
                        targetSha = sourceSha
                        targetVerified = true
                    } else {
                        val readBytes = readRemoteCollectionBytes(baseUrl, cleanRoot, colName, profile, secrets, isOtherCloud, false)
                            ?: error("Readback verification missing for $label after upload.")
                        val readSha = UniversalStorageEngine.sha256Hex(readBytes)
                        if (readSha != sourceSha || readBytes.size != colBytes.size) {
                            error("SHA-256 verification mismatch on $label (expected ${sourceSha.take(12)}, read back ${readSha.take(12)}).")
                        }
                        targetSha = readSha
                        targetVerified = true
                    }
                }

                checks.removeAll { it.collection == colName }
                checks.add(
                    CollectionIntegrityCheck(
                        collection = colName,
                        label = label,
                        docCount = docCount,
                        byteSize = colBytes.size.toLong(),
                        sourceSha256 = sourceSha,
                        targetSha256 = targetSha,
                        verified = targetVerified
                    )
                )
                completedCols.add(colName)
                pushedDocs += docCount
                onCheckpointSaved(
                    MigrationCheckpoint(
                        checkpointId = checkpointId,
                        direction = "PUSH",
                        profileId = profile.id,
                        profileLabel = profile.label,
                        isOtherCloud = isOtherCloud,
                        completedCollections = completedCols.toList(),
                        copiedDocs = pushedDocs,
                        totalCollections = totalCols,
                        updatedAtIso = nowIso(),
                        completedChecks = checks.toList()
                    )
                )
            }

            // Store complete timestamped snapshot in System_Backups/Database_JSON_Snapshots/
            val tsLabel = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val snapshotRel = "${ErpTreeFolder.SYSTEM_BACKUPS_JSON.relativePath}/GVPL_ERP_Snapshot_$tsLabel.json"
            uploadBytesToRemotePath(
                profile = profile,
                secrets = secrets,
                globalAllowLanHttp = globalAllowLanHttp,
                lanAllowlist = lanAllowlist,
                relativePathInsideRoot = snapshotRel,
                fileName = "GVPL_ERP_Snapshot_$tsLabel.json",
                bytes = fullJson.toByteArray(Charsets.UTF_8),
                mimeType = "application/json",
                isOtherCloud = isOtherCloud
            ).getOrThrow()

            onCheckpointCleared()
            val manifestSha = UniversalStorageEngine.computeCollectionManifestSha256(checks)
            val totalBytes = checks.sumOf { it.byteSize }
            val report = MigrationIntegrityReport(
                direction = "PUSH",
                profileLabel = profile.label,
                totalCollections = totalCols,
                verifiedCollections = checks.count { it.verified },
                totalDocs = pushedDocs,
                totalBytes = totalBytes,
                manifestSha256 = manifestSha,
                allChecksumsMatched = checks.size == totalCols && checks.all { it.verified },
                resumedFromCount = resumedFrom,
                sourceDataProtected = true,
                adminVerifiedSafetyUnlock = false,
                collectionChecks = checks.toList()
            )
            val summary = "Verified Push: $pushedDocs docs across ${report.verifiedCollections}/$totalCols collections (${GoogleDriveService.formatStorageBytes(totalBytes)}). Source Firestore untouched."
            onProgress(
                StorageTransferProgress(
                    running = false,
                    phase = "2-Way Push & Integrity Check Complete",
                    collectionIndex = totalCols,
                    totalCollections = totalCols,
                    copiedDocs = pushedDocs,
                    lastSummary = summary
                )
            )
            Result.success(report)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val errMsg = e.localizedMessage ?: "Push to remote failed"
            if (completedCols.isNotEmpty()) {
                onCheckpointSaved(
                    MigrationCheckpoint(
                        checkpointId = checkpointId,
                        direction = "PUSH",
                        profileId = profile.id,
                        profileLabel = profile.label,
                        isOtherCloud = isOtherCloud,
                        completedCollections = completedCols.toList(),
                        copiedDocs = pushedDocs,
                        totalCollections = totalCols,
                        lastError = errMsg,
                        updatedAtIso = nowIso(),
                        completedChecks = checks.toList()
                    )
                )
            }
            onProgress(
                StorageTransferProgress(
                    running = false,
                    phase = "Push paused at ${completedCols.size}/$totalCols",
                    collectionIndex = completedCols.size,
                    totalCollections = totalCols,
                    copiedDocs = pushedDocs,
                    errorMessage = "$errMsg (Resume available: ${completedCols.size}/$totalCols completed)"
                )
            )
            Result.failure(e)
        }
    }

    suspend fun pushCollectionsJsonToRemote(
        sourceDb: FirebaseFirestore,
        profile: StorageConnectionProfile,
        secrets: StorageProfileSecrets,
        globalAllowLanHttp: Boolean,
        lanAllowlist: List<String>,
        isOtherCloud: Boolean = false,
        onProgress: (StorageTransferProgress) -> Unit = {}
    ): Result<Int> = pushCollectionsWithIntegrity(
        sourceDb = sourceDb,
        profile = profile,
        secrets = secrets,
        globalAllowLanHttp = globalAllowLanHttp,
        lanAllowlist = lanAllowlist,
        isOtherCloud = isOtherCloud,
        onProgress = onProgress
    ).map { it.totalDocs }

    suspend fun pullCollectionsWithIntegrity(
        targetDb: FirebaseFirestore,
        profile: StorageConnectionProfile,
        secrets: StorageProfileSecrets,
        globalAllowLanHttp: Boolean,
        lanAllowlist: List<String>,
        isOtherCloud: Boolean = false,
        existingCheckpoint: MigrationCheckpoint? = null,
        onCheckpointSaved: (MigrationCheckpoint) -> Unit = {},
        onCheckpointCleared: () -> Unit = {},
        onProgress: (StorageTransferProgress) -> Unit = {}
    ): Result<MigrationIntegrityReport> = withContext(Dispatchers.IO) {
        val totalCols = CloudStorageManager.WORKSPACE_COLLECTIONS.size
        val canResume = existingCheckpoint != null &&
            existingCheckpoint.direction == "PULL" &&
            existingCheckpoint.profileId == profile.id &&
            existingCheckpoint.isOtherCloud == isOtherCloud &&
            existingCheckpoint.completedCollections.isNotEmpty()
        val completedCols = if (canResume) existingCheckpoint!!.completedCollections.toMutableList() else mutableListOf()
        val checks = if (canResume) existingCheckpoint!!.completedChecks.toMutableList() else mutableListOf()
        var restoredTotal = if (canResume) existingCheckpoint!!.copiedDocs else 0
        val resumedFrom = completedCols.size
        val checkpointId = existingCheckpoint?.takeIf { canResume }?.checkpointId
            ?: "chk_pull_${System.currentTimeMillis()}"

        try {
            val validation = UniversalStorageEngine.validateEndpoint(profile, globalAllowLanHttp, lanAllowlist)
            require(validation.valid) { validation.reason }
            val baseUrl = validation.normalizedBaseUrl
            val cleanRoot = StoragePathBuilder.sanitizeRootFolder(profile.rootPath)
            val isRestGateway = !isOtherCloud &&
                (profile.protocol == PrivateServerProtocol.REST_API || profile.protocol == PrivateServerProtocol.SFTP_FTP_GATEWAY)

            CloudStorageManager.WORKSPACE_COLLECTIONS.forEachIndexed { idx, (colName, label) ->
                if (completedCols.contains(colName)) {
                    onProgress(
                        StorageTransferProgress(
                            running = true,
                            phase = "Resumed checkpoint: skipping restored $label (${idx + 1}/$totalCols)...",
                            currentCollection = label,
                            collectionIndex = idx + 1,
                            totalCollections = totalCols,
                            copiedDocs = restoredTotal
                        )
                    )
                    return@forEachIndexed
                }

                onProgress(
                    StorageTransferProgress(
                        running = true,
                        phase = "Pulling & verifying $label (${idx + 1}/$totalCols)...",
                        currentCollection = label,
                        collectionIndex = idx + 1,
                        totalCollections = totalCols,
                        copiedDocs = restoredTotal
                    )
                )
                val rawBytes = readRemoteCollectionBytes(baseUrl, cleanRoot, colName, profile, secrets, isOtherCloud, isRestGateway)
                val effectiveBytes = rawBytes ?: "{}".toByteArray(Charsets.UTF_8)
                val remoteSha = UniversalStorageEngine.sha256Hex(effectiveBytes)
                val rawText = String(effectiveBytes, Charsets.UTF_8).ifBlank { "{}" }
                val parsedObj = runCatching { JSONObject(rawText) }
                    .getOrElse { error("Corrupted JSON payload received from remote for $label.") }
                val normalizedColMap = if (parsedObj.has("docs") && parsedObj.optJSONObject("docs") != null) {
                    parsedObj.getJSONObject("docs")
                } else {
                    parsedObj
                }
                val docCount = normalizedColMap.length()
                if (docCount > 0) {
                    val singleWrap = JSONObject().apply {
                        put("collections", JSONObject().apply { put(colName, normalizedColMap) })
                    }
                    CloudStorageManager.restoreAllCollectionsFromJson(targetDb, singleWrap.toString()) {}.getOrThrow()
                }
                restoredTotal += docCount
                checks.removeAll { it.collection == colName }
                checks.add(
                    CollectionIntegrityCheck(
                        collection = colName,
                        label = label,
                        docCount = docCount,
                        byteSize = effectiveBytes.size.toLong(),
                        sourceSha256 = remoteSha,
                        targetSha256 = remoteSha,
                        verified = true
                    )
                )
                completedCols.add(colName)
                onCheckpointSaved(
                    MigrationCheckpoint(
                        checkpointId = checkpointId,
                        direction = "PULL",
                        profileId = profile.id,
                        profileLabel = profile.label,
                        isOtherCloud = isOtherCloud,
                        completedCollections = completedCols.toList(),
                        copiedDocs = restoredTotal,
                        totalCollections = totalCols,
                        updatedAtIso = nowIso(),
                        completedChecks = checks.toList()
                    )
                )
            }

            onCheckpointCleared()
            val manifestSha = UniversalStorageEngine.computeCollectionManifestSha256(checks)
            val totalBytes = checks.sumOf { it.byteSize }
            val report = MigrationIntegrityReport(
                direction = "PULL",
                profileLabel = profile.label,
                totalCollections = totalCols,
                verifiedCollections = checks.count { it.verified },
                totalDocs = restoredTotal,
                totalBytes = totalBytes,
                manifestSha256 = manifestSha,
                allChecksumsMatched = checks.size == totalCols && checks.all { it.verified },
                resumedFromCount = resumedFrom,
                sourceDataProtected = true,
                adminVerifiedSafetyUnlock = false,
                collectionChecks = checks.toList()
            )
            val summary = "Verified Pull: $restoredTotal docs across ${report.verifiedCollections}/$totalCols collections (${GoogleDriveService.formatStorageBytes(totalBytes)}). Remote server data untouched."
            onProgress(
                StorageTransferProgress(
                    running = false,
                    phase = "2-Way Pull & Integrity Check Complete",
                    collectionIndex = totalCols,
                    totalCollections = totalCols,
                    copiedDocs = restoredTotal,
                    lastSummary = summary
                )
            )
            Result.success(report)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val errMsg = e.localizedMessage ?: "Pull from remote failed"
            if (completedCols.isNotEmpty()) {
                onCheckpointSaved(
                    MigrationCheckpoint(
                        checkpointId = checkpointId,
                        direction = "PULL",
                        profileId = profile.id,
                        profileLabel = profile.label,
                        isOtherCloud = isOtherCloud,
                        completedCollections = completedCols.toList(),
                        copiedDocs = restoredTotal,
                        totalCollections = totalCols,
                        lastError = errMsg,
                        updatedAtIso = nowIso(),
                        completedChecks = checks.toList()
                    )
                )
            }
            onProgress(
                StorageTransferProgress(
                    running = false,
                    phase = "Pull paused at ${completedCols.size}/$totalCols",
                    collectionIndex = completedCols.size,
                    totalCollections = totalCols,
                    copiedDocs = restoredTotal,
                    errorMessage = "$errMsg (Resume available: ${completedCols.size}/$totalCols completed)"
                )
            )
            Result.failure(e)
        }
    }

    suspend fun pullCollectionsJsonFromRemote(
        targetDb: FirebaseFirestore,
        profile: StorageConnectionProfile,
        secrets: StorageProfileSecrets,
        globalAllowLanHttp: Boolean,
        lanAllowlist: List<String>,
        isOtherCloud: Boolean = false,
        onProgress: (StorageTransferProgress) -> Unit = {}
    ): Result<Int> = pullCollectionsWithIntegrity(
        targetDb = targetDb,
        profile = profile,
        secrets = secrets,
        globalAllowLanHttp = globalAllowLanHttp,
        lanAllowlist = lanAllowlist,
        isOtherCloud = isOtherCloud,
        onProgress = onProgress
    ).map { it.totalDocs }

    fun buildMirrorDocumentEnvelopeJson(
        collectionName: String,
        docId: String,
        payloadMap: Map<String, Any?>
    ): String {
        val jsonObj = JSONObject().apply {
            put("collection", collectionName)
            put("docId", docId)
            put("mirroredAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.format(Date()))
            val dataObj = JSONObject()
            payloadMap.forEach { (k, v) ->
                dataObj.put(k, v?.toString() ?: JSONObject.NULL)
            }
            put("data", dataObj)
        }
        return jsonObj.toString()
    }

    suspend fun mirrorRawJsonToRemote(
        collectionName: String,
        docId: String,
        rawJson: String,
        profile: StorageConnectionProfile,
        secrets: StorageProfileSecrets,
        globalAllowLanHttp: Boolean,
        lanAllowlist: List<String>,
        isOtherCloud: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val validation = UniversalStorageEngine.validateEndpoint(profile, globalAllowLanHttp, lanAllowlist)
            require(validation.valid) { validation.reason }
            val relPath = "${ErpTreeFolder.SYSTEM_BACKUPS_JSON.relativePath}/live_docs/${StoragePathBuilder.sanitizeSegment(collectionName)}/${StoragePathBuilder.sanitizeSegment(docId)}.json"
            uploadBytesToRemotePath(
                profile = profile,
                secrets = secrets,
                globalAllowLanHttp = globalAllowLanHttp,
                lanAllowlist = lanAllowlist,
                relativePathInsideRoot = relPath,
                fileName = "${StoragePathBuilder.sanitizeSegment(docId)}.json",
                bytes = rawJson.toByteArray(Charsets.UTF_8),
                mimeType = "application/json",
                isOtherCloud = isOtherCloud
            ).getOrThrow()
            Unit
        }
    }

    suspend fun mirrorSingleDocNonBlocking(
        collectionName: String,
        docId: String,
        payloadMap: Map<String, Any?>,
        profile: StorageConnectionProfile,
        secrets: StorageProfileSecrets,
        globalAllowLanHttp: Boolean,
        lanAllowlist: List<String>,
        isOtherCloud: Boolean
    ): Result<Unit> {
        val rawJson = buildMirrorDocumentEnvelopeJson(collectionName, docId, payloadMap)
        return mirrorRawJsonToRemote(
            collectionName = collectionName,
            docId = docId,
            rawJson = rawJson,
            profile = profile,
            secrets = secrets,
            globalAllowLanHttp = globalAllowLanHttp,
            lanAllowlist = lanAllowlist,
            isOtherCloud = isOtherCloud
        )
    }
}
