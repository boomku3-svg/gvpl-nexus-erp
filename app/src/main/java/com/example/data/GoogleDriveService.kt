package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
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
    val relayMode: Boolean = false,
    val relayOwnerEmail: String = "",
    val linkedEmail: String = "",
    val folderUrl: String = "",
    val needsReconnectPrompt: Boolean = false,
    val quota: DriveQuotaInfo? = null,
    val files: List<DriveFileItem> = emptyList(),
    val lastStatus: String = ""
)

data class RelayPingResult(
    val ownerEmail: String,
    val folderId: String,
    val folderUrl: String,
    val rootName: String
)

data class RelayListResult(
    val ownerEmail: String,
    val folderUrl: String,
    val files: List<DriveFileItem>
)

object GoogleDriveService {
    const val GVPL_FOLDER_NAME = "GVPL_ERP_PDFs"
    const val MAX_RELAY_FILE_BYTES = 20L * 1024L * 1024L
    private const val DRIVE_API_BASE = "https://www.googleapis.com/drive/v3"
    private const val DRIVE_UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3"
    private val RELAY_URL_REGEX = Regex("^https://script\\.(google|googleusercontent)\\.com/.+", RegexOption.IGNORE_CASE)

    private val client: OkHttpClient by lazy {
        NetworkResilience.sharedHttpClient.newBuilder()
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

    private fun ensureChildFolder(accessToken: String, parentId: String, folderName: String): String {
        val cleanName = StoragePathBuilder.sanitizeSegment(folderName, "General")
        val q = URLEncoder.encode(
            "name='${cleanName.replace("'", "\\'")}' and '$parentId' in parents and mimeType='application/vnd.google-apps.folder' and trashed=false",
            "UTF-8"
        )
        val searchReq = Request.Builder()
            .url("$DRIVE_API_BASE/files?q=$q&fields=files(id,name)&pageSize=5")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        client.newCall(searchReq).execute().use { resp ->
            if (resp.isSuccessful) {
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("files")
                if (arr != null && arr.length() > 0) {
                    return arr.getJSONObject(0).getString("id")
                }
            }
        }
        val createPayload = JSONObject().apply {
            put("name", cleanName)
            put("mimeType", "application/vnd.google-apps.folder")
            put("parents", org.json.JSONArray().put(parentId))
        }
        val createBody = okhttp3.RequestBody.create(
            "application/json; charset=UTF-8".toMediaTypeOrNull(),
            createPayload.toString()
        )
        val createReq = Request.Builder()
            .url("$DRIVE_API_BASE/files?fields=id")
            .header("Authorization", "Bearer $accessToken")
            .post(createBody)
            .build()
        client.newCall(createReq).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Failed creating Drive subfolder '$cleanName' (${resp.code}): ${body.take(180)}")
            return JSONObject(body).getString("id")
        }
    }

    private fun ensureTreeFolder(
        accessToken: String,
        rootFolderId: String,
        categoryPrefix: String,
        refNo: String
    ): String {
        val segments = StoragePathBuilder.folderSegmentsForFilePath(
            rootFolder = StoragePathBuilder.DEFAULT_ROOT_FOLDER,
            categoryPrefix = categoryPrefix,
            hint = refNo
        )
        var currentParent = rootFolderId
        for (segment in segments) {
            currentParent = ensureChildFolder(accessToken, currentParent, segment)
        }
        return currentParent
    }

    suspend fun uploadUriToDrive(
        context: Context,
        accessToken: String,
        uri: Uri,
        categoryPrefix: String = "",
        refNo: String = ""
    ): Result<DriveFileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val (rootFolderId, _) = ensureGvplFolder(accessToken).getOrThrow()
            val targetFolderId = runCatching {
                ensureTreeFolder(accessToken, rootFolderId, categoryPrefix, refNo)
            }.getOrDefault(rootFolderId)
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

            val maxUploadBytes = 25L * 1024L * 1024L
            if (queriedSize > maxUploadBytes) {
                error("File exceeds max allowed size (25 MB).")
            }
            val headerBytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(512)
                val read = stream.read(buf)
                if (read > 0) buf.copyOf(read) else ByteArray(0)
            } ?: ByteArray(0)
            val uploadCheck = EnterpriseSecurityGuards.validateUploadFile(
                fileName = origName,
                mimeType = mimeType,
                bytes = headerBytes,
                allowedKinds = setOf(
                    UploadFileKind.PDF,
                    UploadFileKind.PNG,
                    UploadFileKind.JPEG,
                    UploadFileKind.WEBP,
                    UploadFileKind.JSON
                ),
                maxBytes = maxUploadBytes
            )
            if (!uploadCheck.valid) {
                error(uploadCheck.reason)
            }

            val finalName = StoragePathBuilder.buildFileName(origName, categoryPrefix, refNo)

            val metaJson = JSONObject().apply {
                put("name", finalName)
                put("parents", org.json.JSONArray().put(targetFolderId))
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
            val out = mutableListOf<DriveFileItem>()
            val queue = ArrayDeque<Pair<String, String>>()
            queue.add(folderId to "")
            var visitedFolders = 0
            while (queue.isNotEmpty() && out.size < 120 && visitedFolders < 40) {
                val (currentId, pathLabel) = queue.removeFirst()
                visitedFolders += 1
                val q = URLEncoder.encode("'$currentId' in parents and trashed=false", "UTF-8")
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
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            val id = o.getString("id")
                            val name = o.optString("name")
                            val mime = o.optString("mimeType").ifBlank { "application/pdf" }
                            if (mime == "application/vnd.google-apps.folder") {
                                val nextLabel = if (pathLabel.isBlank()) name else "$pathLabel/$name"
                                queue.add(id to nextLabel)
                            } else if (out.size < 120) {
                                out.add(
                                    DriveFileItem(
                                        id = id,
                                        name = if (pathLabel.isBlank()) name else "[$pathLabel] $name",
                                        mimeType = mime,
                                        sizeBytes = o.optString("size").toLongOrNull() ?: 0L,
                                        webViewLink = o.optString("webViewLink").ifBlank { "https://drive.google.com/file/d/$id/view" },
                                        modifiedTime = o.optString("modifiedTime")
                                    )
                                )
                            }
                        }
                    }
                }
            }
            out.sortByDescending { it.modifiedTime }
            folderUrl to out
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

    // --- CENTRAL COMPANY 5 TB GOOGLE DRIVE RELAY (GOOGLE APPS SCRIPT) ---

    fun isValidRelayUrl(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        return trimmed.isNotEmpty() && RELAY_URL_REGEX.matches(trimmed)
    }

    fun hasActiveRelay(companyInfo: CompanyInfo?): Boolean {
        return companyInfo != null &&
            isValidRelayUrl(companyInfo.driveRelayUrl) &&
            companyInfo.driveRelaySecret.isNotBlank()
    }

    fun generateRelaySecret(): String {
        val bytes = ByteArray(18)
        SecureRandom().nextBytes(bytes)
        val hex = bytes.joinToString("") { "%02x".format(Locale.US, it) }
        return "gvpl_relay_$hex"
    }

    fun buildAppsScriptTemplate(secret: String): String {
        val safeSecret = secret.ifBlank { "CHANGE_ME_GVPL_SECRET" }
            .replace("\\", "\\\\")
            .replace("'", "\\'")
        return """
            /**
             * GVPL Nexus ERP - Central 5 TB Google Drive Relay
             * Deploy as: Web App | Execute as: Me (Owner) | Who has access: Anyone
             */
            const ROOT_FOLDER_NAME = '$GVPL_FOLDER_NAME';
            const RELAY_SECRET = '$safeSecret';

            function jsonOut_(obj) {
              return ContentService
                .createTextOutput(JSON.stringify(obj))
                .setMimeType(ContentService.MimeType.JSON);
            }

            function getOrCreateFolder_(name, parentFolder) {
              const cleanName = String(name || 'General').trim() || 'General';
              const queryParent = parentFolder || DriveApp;
              const it = queryParent.getFoldersByName(cleanName);
              if (it.hasNext()) {
                return it.next();
              }
              return parentFolder
                ? parentFolder.createFolder(cleanName)
                : DriveApp.createFolder(cleanName);
            }

            function resolveTreeSegments_(categoryPrefix, treeRelativePath) {
              const rawTree = String(treeRelativePath || '').trim().replace(/^\/+|\/+$/g, '');
              if (rawTree) {
                return ['GVPL_ERP'].concat(rawTree.split('/').filter(Boolean));
              }
              const p = String(categoryPrefix || '').toUpperCase();
              if (/(SNAPSHOT|BACKUP|JSON_EXPORT)/.test(p)) return ['GVPL_ERP', 'System_Backups', 'Database_JSON_Snapshots'];
              if (/(IBR|FORM_III|III_G)/.test(p)) return ['GVPL_ERP', 'Quality_Control', 'IBR_Form_III_G'];
              if (/(MTC|3_1|EN_10204|VALVE_SERIAL)/.test(p)) return ['GVPL_ERP', 'Quality_Control', 'MTC_EN_10204_3_1'];
              if (/(NDT|QC|NABL|TPI|CALIBRATION|PDI|FIR|CAPA|COMPLAINT|8D)/.test(p)) return ['GVPL_ERP', 'Quality_Control', 'NDT_Reports'];
              if (/(JOB_WORK|JOBWORK|OUTSOURCE)/.test(p)) return ['GVPL_ERP', 'Store', 'Job_Work'];
              if (/(REJECTION|SCRAP)/.test(p)) return ['GVPL_ERP', 'Store', 'Main_Storage', 'Rejection'];
              if (/(OUTWARD|ISSUE)/.test(p)) return ['GVPL_ERP', 'Store', 'Main_Storage', 'Outward'];
              if (/(INWARD|GRN)/.test(p)) return ['GVPL_ERP', 'Store', 'Main_Storage', 'Inward'];
              if (/(CASTING|FOUNDRY)/.test(p)) return ['GVPL_ERP', 'Production', 'Casting'];
              if (/(FORGING|FORGE)/.test(p)) return ['GVPL_ERP', 'Production', 'Forging'];
              if (/(TESTING|HYDRO|PNEUMATIC|ASSEMBLY)/.test(p)) return ['GVPL_ERP', 'Production', 'Testing'];
              if (/(PRODUCTION|PRC|MACHIN|VMC)/.test(p)) return ['GVPL_ERP', 'Production', 'Machining'];
              if (/(PURCHASE|PO|BILL|SALES|INVOICE|CHALLAN|DISPATCH|ENQUIRY|QUOTATION)/.test(p)) return ['GVPL_ERP', 'Dispatch', 'Invoices_and_POs'];
              return ['GVPL_ERP', 'Store', 'Main_Storage', 'Total_Stock'];
            }

            function ensureNestedFolder_(segments, rootFolder) {
              let current = rootFolder;
              for (let i = 0; i < segments.length; i++) {
                current = getOrCreateFolder_(segments[i], current);
              }
              return current;
            }

            function isDescendantOfRoot_(file, rootId) {
              const visited = {};
              const queue = [];
              const parents = file.getParents();
              while (parents.hasNext()) {
                queue.push(parents.next());
              }
              while (queue.length > 0) {
                const folder = queue.shift();
                const fid = folder.getId();
                if (fid === rootId) return true;
                if (visited[fid]) continue;
                visited[fid] = true;
                const up = folder.getParents();
                while (up.hasNext()) {
                  queue.push(up.next());
                }
              }
              return false;
            }

            function collectFilesRecursive_(folder, folderLabel, out, maxItems) {
              const files = folder.getFiles();
              while (files.hasNext() && out.length < maxItems) {
                const f = files.next();
                if (f.isTrashed()) continue;
                out.push({
                  id: f.getId(),
                  name: folderLabel ? '[' + folderLabel + '] ' + f.getName() : f.getName(),
                  mimeType: f.getMimeType() || 'application/pdf',
                  sizeBytes: f.getSize() || 0,
                  webViewLink: f.getUrl(),
                  modifiedTime: f.getLastUpdated() ? f.getLastUpdated().toISOString() : '',
                });
              }
              const subs = folder.getFolders();
              while (subs.hasNext() && out.length < maxItems) {
                const sub = subs.next();
                if (!sub.isTrashed()) {
                  const nextLabel = folderLabel ? folderLabel + '/' + sub.getName() : sub.getName();
                  collectFilesRecursive_(sub, nextLabel, out, maxItems);
                }
              }
            }

            function doGet() {
              const root = getOrCreateFolder_(ROOT_FOLDER_NAME, null);
              return jsonOut_({
                ok: true,
                service: 'GVPL_5TB_DRIVE_RELAY',
                rootName: ROOT_FOLDER_NAME,
                folderId: root.getId(),
                folderUrl: root.getUrl(),
                ownerEmail: Session.getEffectiveUser().getEmail() || '',
              });
            }

            function doPost(e) {
              try {
                const raw = (e && e.postData && e.postData.contents) ? e.postData.contents : '{}';
                const req = JSON.parse(raw);
                if (!RELAY_SECRET || String(req.secret || '') !== RELAY_SECRET) {
                  return jsonOut_({ ok: false, error: 'Invalid Drive Relay secret key.' });
                }

                const root = getOrCreateFolder_(ROOT_FOLDER_NAME, null);
                const ownerEmail = Session.getEffectiveUser().getEmail() || '';
                const action = String(req.action || 'ping');

                if (action === 'ping') {
                  return jsonOut_({
                    ok: true,
                    rootName: ROOT_FOLDER_NAME,
                    folderId: root.getId(),
                    folderUrl: root.getUrl(),
                    ownerEmail: ownerEmail,
                  });
                }

                if (action === 'upload') {
                  const segments = resolveTreeSegments_(req.categoryPrefix, req.treeRelativePath);
                  const subName = segments.join('/');
                  const targetFolder = ensureNestedFolder_(segments, root);
                  const fileName = String(req.fileName || 'ERP_Document.pdf').slice(0, 180);
                  const mimeType = String(req.mimeType || 'application/pdf');
                  const bytes = Utilities.base64Decode(String(req.base64Data || ''));
                  const blob = Utilities.newBlob(bytes, mimeType, fileName);
                  const created = targetFolder.createFile(blob);
                  try {
                    created.setSharing(DriveApp.Access.ANYONE_WITH_LINK, DriveApp.Permission.VIEW);
                  } catch (shareErr) {
                    // Workspace policy fallback
                  }
                  return jsonOut_({
                    ok: true,
                    ownerEmail: ownerEmail,
                    folderUrl: root.getUrl(),
                    subfolder: subName,
                    file: {
                      id: created.getId(),
                      name: created.getName(),
                      mimeType: created.getMimeType() || mimeType,
                      sizeBytes: created.getSize() || bytes.length,
                      webViewLink: created.getUrl(),
                      modifiedTime: created.getLastUpdated() ? created.getLastUpdated().toISOString() : new Date().toISOString(),
                    },
                  });
                }

                if (action === 'list') {
                  const items = [];
                  collectFilesRecursive_(root, '', items, 120);
                  items.sort(function(a, b) {
                    return String(b.modifiedTime || '').localeCompare(String(a.modifiedTime || ''));
                  });
                  return jsonOut_({
                    ok: true,
                    ownerEmail: ownerEmail,
                    folderUrl: root.getUrl(),
                    files: items,
                  });
                }

                if (action === 'delete') {
                  const fileId = String(req.fileId || '').trim();
                  if (!fileId) {
                    return jsonOut_({ ok: false, error: 'Missing fileId.' });
                  }
                  const target = DriveApp.getFileById(fileId);
                  if (!isDescendantOfRoot_(target, root.getId())) {
                    return jsonOut_({ ok: false, error: 'File does not belong to ' + ROOT_FOLDER_NAME + '.' });
                  }
                  target.setTrashed(true);
                  return jsonOut_({ ok: true });
                }

                return jsonOut_({ ok: false, error: 'Unsupported relay action: ' + action });
              } catch (err) {
                return jsonOut_({ ok: false, error: err && err.message ? err.message : String(err) });
              }
            }
        """.trimIndent()
    }

    private fun postRelayJson(relayUrl: String, payload: JSONObject): JSONObject {
        val cleanUrl = relayUrl.trim()
        require(isValidRelayUrl(cleanUrl)) {
            "Company 5 TB Drive Relay URL must start with https://script.google.com/ or https://script.googleusercontent.com/."
        }
        NetworkResilience.circuitBreaker.assertCanRequest("google_drive_relay", cooldownMs = 30_000L)
        val body = okhttp3.RequestBody.create(
            "text/plain; charset=utf-8".toMediaTypeOrNull(),
            payload.toString()
        )
        val req = Request.Builder()
            .url(cleanUrl)
            .post(body)
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                val rawText = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    if (resp.code >= 500 || resp.code == 429) {
                        NetworkResilience.circuitBreaker.recordFailure("google_drive_relay", "HTTP ${resp.code}")
                    }
                    error("Company Drive Relay HTTP ${resp.code}: ${rawText.take(200)}")
                }
                val parsed = runCatching { JSONObject(rawText) }.getOrNull()
                    ?: error("Invalid response from Company Drive Relay. Ensure Apps Script deployment has access set to 'Anyone'.")
                if (!parsed.optBoolean("ok", false)) {
                    error(parsed.optString("error").ifBlank { "Company 5 TB Drive Relay rejected the request." })
                }
                NetworkResilience.circuitBreaker.recordSuccess("google_drive_relay")
                parsed
            }
        } catch (e: java.io.IOException) {
            NetworkResilience.circuitBreaker.recordFailure("google_drive_relay", e.localizedMessage ?: "Relay I/O error")
            throw e
        }
    }

    suspend fun pingRelay(relayUrl: String, secret: String): Result<RelayPingResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanSecret = secret.trim()
            require(cleanSecret.isNotEmpty()) { "Drive Relay secret key is required." }
            val payload = JSONObject().apply {
                put("action", "ping")
                put("secret", cleanSecret)
            }
            val json = postRelayJson(relayUrl, payload)
            RelayPingResult(
                ownerEmail = json.optString("ownerEmail"),
                folderId = json.optString("folderId"),
                folderUrl = json.optString("folderUrl"),
                rootName = json.optString("rootName", GVPL_FOLDER_NAME)
            )
        }
    }

    suspend fun uploadUriViaRelay(
        context: Context,
        relayUrl: String,
        secret: String,
        uri: Uri,
        categoryPrefix: String = "",
        refNo: String = ""
    ): Result<Pair<DriveFileItem, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanSecret = secret.trim()
            require(cleanSecret.isNotEmpty()) { "Drive Relay secret key is missing." }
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
            if (queriedSize > MAX_RELAY_FILE_BYTES) {
                error("File (${formatStorageBytes(queriedSize)}) exceeds the 20 MB Company Relay limit.")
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

            val baos = ByteArrayOutputStream()
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Unable to open selected file from device.")
            stream.use { input ->
                val buffer = ByteArray(16 * 1024)
                var totalRead = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    totalRead += read
                    if (totalRead > MAX_RELAY_FILE_BYTES) {
                        error("File exceeds the 20 MB Company Relay limit.")
                    }
                    baos.write(buffer, 0, read)
                }
            }
            val base64Data = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            val payload = JSONObject().apply {
                put("action", "upload")
                put("secret", cleanSecret)
                put("fileName", finalName)
                put("mimeType", mimeType)
                put("base64Data", base64Data)
                put("categoryPrefix", categoryPrefix)
                put("refNo", refNo)
                put("treeRelativePath", StoragePathBuilder.resolveTreeFolder(categoryPrefix, refNo).relativePath)
            }
            val json = postRelayJson(relayUrl, payload)
            val f = json.getJSONObject("file")
            val id = f.getString("id")
            val item = DriveFileItem(
                id = id,
                name = f.optString("name").ifBlank { finalName },
                mimeType = f.optString("mimeType").ifBlank { mimeType },
                sizeBytes = f.optLong("sizeBytes", queriedSize),
                webViewLink = f.optString("webViewLink").ifBlank { "https://drive.google.com/file/d/$id/view" },
                modifiedTime = f.optString("modifiedTime")
            )
            item to json.optString("folderUrl")
        }
    }

    suspend fun listViaRelay(relayUrl: String, secret: String): Result<RelayListResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanSecret = secret.trim()
            require(cleanSecret.isNotEmpty()) { "Drive Relay secret key is missing." }
            val payload = JSONObject().apply {
                put("action", "list")
                put("secret", cleanSecret)
            }
            val json = postRelayJson(relayUrl, payload)
            val arr = json.optJSONArray("files")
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
                                sizeBytes = o.optLong("sizeBytes", 0L),
                                webViewLink = o.optString("webViewLink").ifBlank { "https://drive.google.com/file/d/$id/view" },
                                modifiedTime = o.optString("modifiedTime")
                            )
                        )
                    }
                }
            }
            RelayListResult(
                ownerEmail = json.optString("ownerEmail"),
                folderUrl = json.optString("folderUrl"),
                files = list
            )
        }
    }

    suspend fun deleteViaRelay(relayUrl: String, secret: String, fileId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanSecret = secret.trim()
            require(cleanSecret.isNotEmpty()) { "Drive Relay secret key is missing." }
            val payload = JSONObject().apply {
                put("action", "delete")
                put("secret", cleanSecret)
                put("fileId", fileId)
            }
            postRelayJson(relayUrl, payload)
            Unit
        }
    }
}
