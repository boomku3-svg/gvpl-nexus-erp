package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class DriveQuotaInfo(
    val email: String = "",
    val displayName: String = "",
    val limitBytes: Long = 0L,
    val usageBytes: Long = 0L,
    val usageInDriveBytes: Long = 0L
)

data class DriveFileItem(
    val id: String = "",
    val name: String = "",
    val mimeType: String = "application/pdf",
    val sizeBytes: Long = 0L,
    val webViewLink: String = "",
    val modifiedTime: String = ""
)

data class ParsedDriveAttachment(
    val fileId: String,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val viewUrl: String
)

data class DriveVaultState(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val uploading: Boolean = false,
    val loadingFiles: Boolean = false,
    val linkedEmail: String = "",
    val folderUrl: String = "",
    val needsReconnectPrompt: Boolean = false,
    val quota: DriveQuotaInfo? = null,
    val files: List<DriveFileItem> = emptyList(),
    val lastStatus: String = ""
)

object GoogleDriveService {
    const val GVPL_FOLDER_NAME = "GVPL_ERP_PDFs"
    private const val DRIVE_API_BASE = "https://www.googleapis.com/drive/v3"
    private const val DRIVE_UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    @Volatile
    private var cachedAccessToken: String? = null

    @Volatile
    private var cachedExpiresAtMs: Long = 0L

    @Volatile
    private var cachedFolderId: String? = null

    fun setAccessToken(token: String, expiresInSec: Long = 3300L) {
        cachedAccessToken = token.trim()
        cachedExpiresAtMs = System.currentTimeMillis() + (expiresInSec * 1000L)
    }

    fun getValidAccessToken(): String? {
        val tok = cachedAccessToken
        if (tok.isNullOrBlank()) return null
        if (System.currentTimeMillis() >= cachedExpiresAtMs - 30_000L) {
            cachedAccessToken = null
            return null
        }
        return tok
    }

    fun restorePersistedFolder(folderId: String) {
        if (folderId.isNotBlank() && cachedFolderId.isNullOrBlank()) {
            cachedFolderId = folderId.trim()
        }
    }

    fun getCachedFolderId(): String = cachedFolderId.orEmpty()

    fun clearTokenOnly() {
        cachedAccessToken = null
        cachedExpiresAtMs = 0L
    }

    fun clearSession() {
        cachedAccessToken = null
        cachedExpiresAtMs = 0L
        cachedFolderId = null
    }

    fun formatStorageBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var idx = 0
        while (value >= 1024.0 && idx < units.size - 1) {
            value /= 1024.0
            idx++
        }
        val decimals = when {
            idx >= 3 -> "%.2f"
            idx >= 1 -> "%.1f"
            else -> "%.0f"
        }
        return "${String.format(Locale.US, decimals, value)} ${units[idx]}"
    }

    fun buildDriveAttachmentUrl(file: DriveFileItem): String {
        val base = if (file.webViewLink.startsWith("https://")) {
            file.webViewLink
        } else {
            "https://drive.google.com/file/d/${URLEncoder.encode(file.id, "UTF-8")}/view?usp=drivesdk"
        }
        val sep = if (base.contains("?")) "&" else "?"
        val params = listOf(
            "gvpl_id=${URLEncoder.encode(file.id, "UTF-8")}",
            "gvpl_name=${URLEncoder.encode(file.name.take(120), "UTF-8")}",
            "gvpl_size=${file.sizeBytes.coerceAtLeast(0L)}",
            "gvpl_mime=${URLEncoder.encode(file.mimeType.ifBlank { "application/pdf" }.take(80), "UTF-8")}"
        ).joinToString("&")
        return "$base$sep$params"
    }

    fun parseDriveAttachment(rawValue: String?): ParsedDriveAttachment? {
        val raw = rawValue?.trim().orEmpty()
        if (!raw.startsWith("https://drive.google.com/")) return null
        return try {
            val uri = Uri.parse(raw)
            val idParam = uri.getQueryParameter("gvpl_id").orEmpty()
            val pathId = Regex("/file/d/([^/]+)").find(uri.path.orEmpty())?.groupValues?.getOrNull(1).orEmpty()
            val fileId = idParam.ifBlank { pathId }
            val name = uri.getQueryParameter("gvpl_name")?.let {
                runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
            }?.ifBlank { "ERP_Document.pdf" } ?: "ERP_Document.pdf"
            val size = uri.getQueryParameter("gvpl_size")?.toLongOrNull() ?: 0L
            val mime = uri.getQueryParameter("gvpl_mime")?.ifBlank { "application/pdf" } ?: "application/pdf"
            ParsedDriveAttachment(
                fileId = fileId,
                name = name,
                sizeBytes = size,
                mimeType = mime,
                viewUrl = raw
            )
        } catch (_: Exception) {
            ParsedDriveAttachment(
                fileId = "",
                name = "Google Drive Document",
                sizeBytes = 0L,
                mimeType = "application/pdf",
                viewUrl = raw
            )
        }
    }

    fun openDriveUrl(context: Context, url: String): Result<Unit> {
        return try {
            val uri = Uri.parse(url.trim())
            require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()) {
                "Only verified HTTPS Google Drive links can be opened."
            }
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchQuotaAndUser(accessToken: String): Result<DriveQuotaInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$DRIVE_API_BASE/about?fields=user(emailAddress,displayName),storageQuota(limit,usage,usageInDrive)"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 401) {
                    clearTokenOnly()
                    error("Google Drive session expired. Tap Reconnect Google Drive.")
                }
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("Drive quota error (${resp.code}): ${bodyStr.take(200)}")
                }
                val json = JSONObject(bodyStr)
                val user = json.optJSONObject("user")
                val quota = json.optJSONObject("storageQuota")
                DriveQuotaInfo(
                    email = user?.optString("emailAddress").orEmpty(),
                    displayName = user?.optString("displayName").orEmpty().ifBlank { "Google Drive" },
                    limitBytes = quota?.optString("limit")?.toLongOrNull() ?: 0L,
                    usageBytes = quota?.optString("usage")?.toLongOrNull() ?: 0L,
                    usageInDriveBytes = quota?.optString("usageInDrive")?.toLongOrNull() ?: 0L
                )
            }
        }
    }

    suspend fun ensureGvplFolder(accessToken: String): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val existingCached = cachedFolderId
            if (!existingCached.isNullOrBlank()) {
                val probeReq = Request.Builder()
                    .url("$DRIVE_API_BASE/files/${URLEncoder.encode(existingCached, "UTF-8")}?fields=id,trashed,webViewLink")
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()
                val found = runCatching {
                    client.newCall(probeReq).execute().use { r ->
                        if (!r.isSuccessful) return@use null
                        val obj = JSONObject(r.body?.string().orEmpty())
                        if (!obj.optBoolean("trashed", false)) {
                            val id = obj.optString("id")
                            val link = obj.optString("webViewLink").ifBlank { "https://drive.google.com/drive/folders/$id" }
                            id to link
                        } else null
                    }
                }.getOrNull()
                if (found != null && found.first.isNotBlank()) return@runCatching found
                cachedFolderId = null
            }

            val q = URLEncoder.encode(
                "name='$GVPL_FOLDER_NAME' and mimeType='application/vnd.google-apps.folder' and trashed=false",
                "UTF-8"
            )
            val searchReq = Request.Builder()
                .url("$DRIVE_API_BASE/files?q=$q&fields=files(id,name,webViewLink)&pageSize=5")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            client.newCall(searchReq).execute().use { resp ->
                if (resp.code == 401) {
                    clearTokenOnly()
                    error("Google Drive session expired. Tap Reconnect Google Drive.")
                }
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Drive folder lookup failed (${resp.code}): ${body.take(200)}")
                val files = JSONObject(body).optJSONArray("files")
                if (files != null && files.length() > 0) {
                    val f = files.getJSONObject(0)
                    val id = f.getString("id")
                    val link = f.optString("webViewLink").ifBlank { "https://drive.google.com/drive/folders/$id" }
                    cachedFolderId = id
                    return@runCatching id to link
                }
            }

            val createPayload = JSONObject().apply {
                put("name", GVPL_FOLDER_NAME)
                put("mimeType", "application/vnd.google-apps.folder")
            }
            val createBody = okhttp3.RequestBody.create(
                "application/json; charset=UTF-8".toMediaTypeOrNull(),
                createPayload.toString()
            )
            val createReq = Request.Builder()
                .url("$DRIVE_API_BASE/files?fields=id,webViewLink")
                .header("Authorization", "Bearer $accessToken")
                .post(createBody)
                .build()
            client.newCall(createReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Failed creating $GVPL_FOLDER_NAME folder (${resp.code}): ${body.take(200)}")
                val obj = JSONObject(body)
                val id = obj.getString("id")
                val link = obj.optString("webViewLink").ifBlank { "https://drive.google.com/drive/folders/$id" }
                cachedFolderId = id
                id to link
            }
        }
    }

    suspend fun uploadUriToDrive(
        context: Context,
        accessToken: String,
        uri: Uri,
        categoryPrefix: String = "",
        refNo: String = ""
    ): Result<DriveFileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val (folderId, _) = ensureGvplFolder(accessToken).getOrThrow()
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
            val mimeType = context.contentResolver.getType(uri)
                ?: if (origName.endsWith(".pdf", ignoreCase = true)) "application/pdf" else "application/octet-stream"

            val prefix = listOf(categoryPrefix, refNo)
                .map { it.trim().replace(Regex("[^a-zA-Z0-9._-]+"), "_") }
                .filter { it.isNotBlank() }
                .joinToString("_")
            val finalName = if (prefix.isNotBlank() && !origName.startsWith(prefix)) {
                "${prefix}_$origName"
            } else {
                origName
            }

            val metaJson = JSONObject().apply {
                put("name", finalName)
                put("parents", org.json.JSONArray().put(folderId))
                put("description", "Uploaded from GVPL Nexus ERP Android")
            }.toString()

            val boundary = "gvpl_android_${System.currentTimeMillis()}"
            val metaPart = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metaJson\r\n".toByteArray(Charsets.UTF_8)
            val fileHeader = "--$boundary\r\nContent-Type: $mimeType\r\n\r\n".toByteArray(Charsets.UTF_8)
            val closing = "\r\n--$boundary--".toByteArray(Charsets.UTF_8)

            val streamingBody = object : RequestBody() {
                override fun contentType() = "multipart/related; boundary=$boundary".toMediaTypeOrNull()

                override fun writeTo(sink: BufferedSink) {
                    sink.write(metaPart)
                    sink.write(fileHeader)
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: error("Unable to open selected file from device.")
                    stream.use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            sink.write(buffer, 0, read)
                        }
                    }
                    sink.write(closing)
                }
            }

            val req = Request.Builder()
                .url("$DRIVE_UPLOAD_BASE/files?uploadType=multipart&fields=id,name,mimeType,size,webViewLink,modifiedTime")
                .header("Authorization", "Bearer $accessToken")
                .post(streamingBody)
                .build()

            client.newCall(req).execute().use { resp ->
                if (resp.code == 401) {
                    clearSession()
                    error("Google Drive session expired. Please reconnect Google Drive.")
                }
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("Drive upload failed (${resp.code}): ${body.take(220)}")
                }
                val obj = JSONObject(body)
                val id = obj.getString("id")
                DriveFileItem(
                    id = id,
                    name = obj.optString("name").ifBlank { finalName },
                    mimeType = obj.optString("mimeType").ifBlank { mimeType },
                    sizeBytes = obj.optString("size").toLongOrNull() ?: queriedSize,
                    webViewLink = obj.optString("webViewLink").ifBlank { "https://drive.google.com/file/d/$id/view" },
                    modifiedTime = obj.optString("modifiedTime")
                )
            }
        }
    }

    suspend fun listGvplFiles(accessToken: String): Result<Pair<String, List<DriveFileItem>>> = withContext(Dispatchers.IO) {
        runCatching {
            val (folderId, folderUrl) = ensureGvplFolder(accessToken).getOrThrow()
            val q = URLEncoder.encode("'$folderId' in parents and trashed=false", "UTF-8")
            val req = Request.Builder()
                .url("$DRIVE_API_BASE/files?q=$q&orderBy=modifiedTime%20desc&pageSize=100&fields=files(id,name,mimeType,size,webViewLink,modifiedTime)")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 401) {
                    clearTokenOnly()
                    error("Google Drive session expired. Tap Reconnect Google Drive.")
                }
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Failed listing Drive files (${resp.code}): ${body.take(200)}")
                val arr = JSONObject(body).optJSONArray("files")
                val list = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            val id = o.getString("id")
                            add(
                                DriveFileItem(
                                    id = id,
                                    name = o.optString("name"),
                                    mimeType = o.optString("mimeType").ifBlank { "application/pdf" },
                                    sizeBytes = o.optString("size").toLongOrNull() ?: 0L,
                                    webViewLink = o.optString("webViewLink").ifBlank { "https://drive.google.com/file/d/$id/view" },
                                    modifiedTime = o.optString("modifiedTime")
                                )
                            )
                        }
                    }
                }
                folderUrl to list
            }
        }
    }

    suspend fun deleteFile(accessToken: String, fileId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("$DRIVE_API_BASE/files/${URLEncoder.encode(fileId, "UTF-8")}")
                .header("Authorization", "Bearer $accessToken")
                .delete()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 401) {
                    clearSession()
                    error("Google Drive session expired. Please reconnect Google Drive.")
                }
                if (!resp.isSuccessful && resp.code != 204) {
                    val body = resp.body?.string().orEmpty()
                    error("Failed deleting Drive file (${resp.code}): ${body.take(200)}")
                }
            }
        }
    }
}
