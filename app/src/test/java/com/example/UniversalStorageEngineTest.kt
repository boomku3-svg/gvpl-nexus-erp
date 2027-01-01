package com.example

import com.example.data.CloudStorageManager
import com.example.data.CollectionIntegrityCheck
import com.example.data.ConnectionProbeStatus
import com.example.data.DatabaseProviderType
import com.example.data.ErpTreeFolder
import com.example.data.FileProviderType
import com.example.data.MigrationCheckpoint
import com.example.data.OfflineQueueKind
import com.example.data.OfflineStorageQueueItem
import com.example.data.PrivateServerProtocol
import com.example.data.StorageActivityEntry
import com.example.data.StorageActivityTone
import com.example.data.StorageAdapters
import com.example.data.StorageConnectionProfile
import com.example.data.StorageDiagnosticCategory
import com.example.data.StorageOfflineQueue
import com.example.data.StoragePathBuilder
import com.example.data.StorageProfileSecrets
import com.example.data.UniversalStorageAdminSecrets
import com.example.data.UniversalStorageEngine
import com.example.data.UniversalStoragePublicConfig
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UniversalStorageEngineTest {

    @Test
    fun storagePathBuilder_exposesAll14CanonicalFoldersAndSanitizesPaths() {
        assertEquals(14, StoragePathBuilder.CANONICAL_FOLDERS.size)
        assertEquals("Store/Main_Storage/Inward", ErpTreeFolder.STORE_INWARD.relativePath)
        assertEquals("Store/Main_Storage/Outward", ErpTreeFolder.STORE_OUTWARD.relativePath)
        assertEquals("Store/Main_Storage/Rejection", ErpTreeFolder.STORE_REJECTION.relativePath)
        assertEquals("Store/Main_Storage/Total_Stock", ErpTreeFolder.STORE_TOTAL_STOCK.relativePath)
        assertEquals("Store/Job_Work", ErpTreeFolder.STORE_JOB_WORK.relativePath)
        assertEquals("Quality_Control/MTC_EN_10204_3_1", ErpTreeFolder.QC_MTC_3_1.relativePath)
        assertEquals("Quality_Control/IBR_Form_III_G", ErpTreeFolder.QC_IBR_III_G.relativePath)
        assertEquals("Quality_Control/NDT_Reports", ErpTreeFolder.QC_NDT_REPORTS.relativePath)
        assertEquals("Production/Casting", ErpTreeFolder.PROD_CASTING.relativePath)
        assertEquals("Production/Forging", ErpTreeFolder.PROD_FORGING.relativePath)
        assertEquals("Production/Machining", ErpTreeFolder.PROD_MACHINING.relativePath)
        assertEquals("Production/Testing", ErpTreeFolder.PROD_TESTING.relativePath)
        assertEquals("Dispatch/Invoices_and_POs", ErpTreeFolder.DISPATCH_INVOICES_POS.relativePath)
        assertEquals("System_Backups/Database_JSON_Snapshots", ErpTreeFolder.SYSTEM_BACKUPS_JSON.relativePath)

        assertEquals("GVPL_ERP", StoragePathBuilder.sanitizeRootFolder("  ///  "))
        assertEquals("Plant_1/GVPL_ERP", StoragePathBuilder.sanitizeRootFolder("/Plant 1/GVPL_ERP/"))

        val mtcPath = StoragePathBuilder.buildFilePath(
            rootFolder = "GVPL_ERP",
            categoryPrefix = "MTC",
            refNo = "HEAT-402",
            originalFileName = "mill cert final.pdf"
        )
        assertEquals(
            "GVPL_ERP/Quality_Control/MTC_EN_10204_3_1/MTC_HEAT-402_mill_cert_final.pdf",
            mtcPath
        )

        val ibrPath = StoragePathBuilder.buildFilePath(
            rootFolder = "GVPL_ERP",
            categoryPrefix = "IBR",
            refNo = "FORM-3G-11",
            originalFileName = "certificate.pdf"
        )
        assertEquals(
            "GVPL_ERP/Quality_Control/IBR_Form_III_G/IBR_FORM-3G-11_certificate.pdf",
            ibrPath
        )

        val poPath = StoragePathBuilder.buildFilePath(
            rootFolder = "GVPL_ERP",
            categoryPrefix = "PURCHASE_PO",
            refNo = "PO-2026-09",
            originalFileName = "vendor quote.pdf"
        )
        assertEquals(
            "GVPL_ERP/Dispatch/Invoices_and_POs/PURCHASE_PO_PO-2026-09_vendor_quote.pdf",
            poPath
        )
    }

    @Test
    fun validateEndpoint_enforcesHttpsOnPublicHostsAndAllowlistOnLanHttp() {
        assertTrue(UniversalStorageEngine.isPrivateLanHost("192.168.1.50"))
        assertTrue(UniversalStorageEngine.isPrivateLanHost("10.0.0.12"))
        assertTrue(UniversalStorageEngine.isPrivateLanHost("172.16.4.8"))
        assertTrue(UniversalStorageEngine.isPrivateLanHost("100.80.12.5"))
        assertTrue(UniversalStorageEngine.isPrivateLanHost("raspberrypi.local"))
        assertTrue(UniversalStorageEngine.isPrivateLanHost("gvpl-pi.tail123.ts.net"))
        assertTrue(UniversalStorageEngine.isPrivateLanHost("[::1]"))
        assertFalse(UniversalStorageEngine.isPrivateLanHost("storage.gvpl.in"))
        assertFalse(UniversalStorageEngine.isPrivateLanHost("8.8.8.8"))

        val publicHttp = StorageConnectionProfile(
            hostUrl = "http://storage.gvpl.in",
            port = "8787",
            useTls = false,
            allowLanHttp = true
        )
        val publicHttpRes = UniversalStorageEngine.validateEndpoint(publicHttp, globalAllowLanHttp = true)
        assertFalse(publicHttpRes.valid)
        assertTrue(publicHttpRes.reason.contains("HTTPS", ignoreCase = true))

        val lanHttpBlocked = StorageConnectionProfile(
            hostUrl = "http://192.168.1.50",
            port = "8787",
            useTls = false,
            allowLanHttp = false
        )
        assertFalse(UniversalStorageEngine.validateEndpoint(lanHttpBlocked, globalAllowLanHttp = false).valid)

        val lanHttpAllowed = UniversalStorageEngine.validateEndpoint(
            lanHttpBlocked,
            globalAllowLanHttp = true,
            allowlistHosts = listOf("192.168.1.50", "raspberrypi.local")
        )
        assertTrue(lanHttpAllowed.valid)
        assertTrue(lanHttpAllowed.isLanHost)
        assertEquals("http://192.168.1.50:8787", lanHttpAllowed.normalizedBaseUrl)

        val lanHttpNotInAllowlist = UniversalStorageEngine.validateEndpoint(
            lanHttpBlocked,
            globalAllowLanHttp = true,
            allowlistHosts = listOf("192.168.1.99")
        )
        assertFalse(lanHttpNotInAllowlist.valid)
        assertTrue(lanHttpNotInAllowlist.reason.contains("Allowlist", ignoreCase = true))

        val publicHttps = StorageConnectionProfile(
            hostUrl = "nas.gvpl.in",
            port = "443",
            useTls = true
        )
        val publicHttpsRes = UniversalStorageEngine.validateEndpoint(publicHttps, globalAllowLanHttp = false)
        assertTrue(publicHttpsRes.valid)
        assertEquals("https://nas.gvpl.in", publicHttpsRes.normalizedBaseUrl)

        val defaultConfig = UniversalStoragePublicConfig()
        assertEquals(listOf("127.0.0.1", "localhost"), defaultConfig.lanAllowlistHosts)
        val localhostAllowed = UniversalStorageEngine.validateEndpoint(
            StorageConnectionProfile(hostUrl = "http://127.0.0.1", port = "8787", useTls = false, allowLanHttp = true),
            globalAllowLanHttp = true,
            allowlistHosts = defaultConfig.lanAllowlistHosts
        )
        assertTrue(localhostAllowed.valid)
        assertEquals("http://127.0.0.1:8787", localhostAllowed.normalizedBaseUrl)

        // Smart LAN HTTP inference + quote stripping + IPv6 bracket allowlist matching
        val quotedLan = StorageConnectionProfile(
            hostUrl = " \"192.168.1.60\" ",
            port = "8787",
            useTls = true,
            allowLanHttp = true
        )
        val quotedLanRes = UniversalStorageEngine.validateEndpoint(
            quotedLan,
            globalAllowLanHttp = true,
            allowlistHosts = listOf("http://192.168.1.60:8787/dav")
        )
        assertTrue(quotedLanRes.valid)
        assertEquals("http://192.168.1.60:8787", quotedLanRes.normalizedBaseUrl)

        assertEquals("::1", UniversalStorageEngine.normalizeAllowlistHost("http://[::1]:8787/api"))
        val ipv6LoopbackRes = UniversalStorageEngine.validateEndpoint(
            StorageConnectionProfile(hostUrl = "http://[::1]", port = "8787", useTls = false, allowLanHttp = true),
            globalAllowLanHttp = true,
            allowlistHosts = listOf("[::1]")
        )
        assertTrue(ipv6LoopbackRes.valid)
        assertEquals("http://[::1]:8787", ipv6LoopbackRes.normalizedBaseUrl)

        val blankProfileConfig = UniversalStoragePublicConfig(
            privateDatabaseProfile = StorageConnectionProfile(id = "", label = "   ", bucketOrContainer = "")
        )
        val blankConfigMap = blankProfileConfig.toFirestoreMap("uid_1", listOf("uid_1"))
        @Suppress("UNCHECKED_CAST")
        val blankProfileMap = blankConfigMap["privateDatabaseProfile"] as Map<String, Any>
        assertEquals("private_server", blankProfileMap["id"])
        assertEquals("Private Server", blankProfileMap["label"])
        assertEquals("gvpl-erp", blankProfileMap["bucketOrContainer"])

        // Legacy JSON missing lanAllowlistHosts keeps defaults
        val legacyJson = JSONObject().put("activeDatabaseProvider", "FIREBASE_PRIMARY")
        assertEquals(
            listOf("127.0.0.1", "localhost"),
            UniversalStorageEngine.publicConfigFromJson(legacyJson).lanAllowlistHosts
        )

        // SFTP_FTP_GATEWAY rejects raw sftp:// or SSH port 22 with HTTP bridge guidance
        val rawSftpRes = UniversalStorageEngine.validateEndpoint(
            StorageConnectionProfile(
                protocol = com.example.data.PrivateServerProtocol.SFTP_FTP_GATEWAY,
                hostUrl = "sftp://192.168.1.50",
                port = "22",
                useTls = false,
                allowLanHttp = true
            ),
            globalAllowLanHttp = true
        )
        assertFalse(rawSftpRes.valid)
        assertTrue(rawSftpRes.reason.contains("8787"))

        val port22Res = UniversalStorageEngine.validateEndpoint(
            StorageConnectionProfile(
                protocol = com.example.data.PrivateServerProtocol.SFTP_FTP_GATEWAY,
                hostUrl = "http://192.168.1.50",
                port = "22",
                useTls = false,
                allowLanHttp = true
            ),
            globalAllowLanHttp = true
        )
        assertFalse(port22Res.valid)
        assertTrue(port22Res.reason.contains("raw SFTP/FTP", ignoreCase = true))
    }

    @Test
    fun signS3Request_producesDeterministicAwsSigV4HeadersAndHandlesVirtualHostedUrls() {
        val fixedDate = Date(1766448000000L) // Fixed UTC timestamp
        val payload = "{\"ok\":true}".toByteArray(Charsets.UTF_8)
        val signed1 = UniversalStorageEngine.signS3Request(
            method = "PUT",
            endpointBaseUrl = "https://minio.gvpl.in:9000",
            bucket = "gvpl-erp",
            objectKey = "GVPL_ERP/Quality_Control/MTC_EN_10204_3_1/test.pdf",
            region = "us-east-1",
            accessKeyId = "AKIAEXAMPLE",
            secretAccessKey = "SECRETKEYEXAMPLE",
            payloadBytes = payload,
            timestampUtc = fixedDate
        )
        val signed2 = UniversalStorageEngine.signS3Request(
            method = "PUT",
            endpointBaseUrl = "https://minio.gvpl.in:9000",
            bucket = "gvpl-erp",
            objectKey = "GVPL_ERP/Quality_Control/MTC_EN_10204_3_1/test.pdf",
            region = "us-east-1",
            accessKeyId = "AKIAEXAMPLE",
            secretAccessKey = "SECRETKEYEXAMPLE",
            payloadBytes = payload,
            timestampUtc = fixedDate
        )
        assertEquals(signed1, signed2)
        assertTrue(signed1.authorization.startsWith("AWS4-HMAC-SHA256 Credential=AKIAEXAMPLE/"))
        assertTrue(signed1.authorization.contains("SignedHeaders=host;x-amz-content-sha256;x-amz-date"))
        assertEquals("minio.gvpl.in:9000", signed1.host)
        assertEquals(64, signed1.contentSha256.length)

        // Path-style URL builder
        assertFalse(UniversalStorageEngine.isVirtualHostedS3Url("https://minio.gvpl.in:9000", "gvpl-erp"))
        assertEquals(
            "https://minio.gvpl.in:9000/gvpl-erp/GVPL_ERP/test.pdf",
            UniversalStorageEngine.buildS3ObjectUrl("https://minio.gvpl.in:9000", "gvpl-erp", "GVPL_ERP/test.pdf")
        )

        // Virtual-hosted S3 URL builder must NOT duplicate bucket segment in URL
        assertTrue(UniversalStorageEngine.isVirtualHostedS3Url("https://gvpl-erp.s3.ap-south-1.amazonaws.com", "gvpl-erp"))
        assertTrue(UniversalStorageEngine.isVirtualHostedS3Url("https://gvpl-erp.r2.cloudflarestorage.com", "gvpl-erp"))
        assertEquals(
            "https://gvpl-erp.s3.ap-south-1.amazonaws.com/GVPL_ERP/test.pdf?list-type=2",
            UniversalStorageEngine.buildS3ObjectUrl(
                "https://gvpl-erp.s3.ap-south-1.amazonaws.com",
                "gvpl-erp",
                "GVPL_ERP/test.pdf",
                "list-type=2"
            )
        )
    }

    @Test
    fun parseWebDavQuotaAndCustomHeaders_extractValuesSafely() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <d:multistatus xmlns:d="DAV:">
              <d:response>
                <d:propstat>
                  <d:prop>
                    <d:quota-available-bytes>987654321000</d:quota-available-bytes>
                    <d:quota-used-bytes>1234567890</d:quota-used-bytes>
                  </d:prop>
                </d:propstat>
              </d:response>
            </d:multistatus>
        """.trimIndent()
        val quota = UniversalStorageEngine.parseWebDavQuotaXml(xml)
        assertEquals(987654321000L, quota.availableBytes)
        assertEquals(1234567890L, quota.usedBytes)

        val headers = UniversalStorageEngine.parseCustomHeaders("""{"X-GVPL-Node":"pi5\n","X-Plant":"U1"}""")
        assertEquals("pi5", headers["X-GVPL-Node"])
        assertEquals("U1", headers["X-Plant"])
        assertTrue(UniversalStorageEngine.parseCustomHeaders("{invalid").isEmpty())
    }

    @Test
    fun universalAttachmentString_roundTripsPrivateAndDriveAttachments() {
        val packed = UniversalStorageEngine.buildUniversalAttachmentString(
            providerType = FileProviderType.PRIVATE_SERVER,
            providerLabel = "Raspberry Pi 5 NVMe",
            fileId = "doc_001",
            name = "MTC_HEAT42.pdf",
            sizeBytes = 245760L,
            mimeType = "application/pdf",
            viewUrl = "https://pi5.gvpl.in/api/files/download?path=GVPL_ERP/Quality_Control/MTC_EN_10204_3_1/MTC_HEAT42.pdf",
            treePath = "GVPL_ERP/Quality_Control/MTC_EN_10204_3_1/MTC_HEAT42.pdf"
        )
        assertTrue(packed.startsWith("gvpl-storage://private_server/"))
        val parsed = UniversalStorageEngine.parseUniversalAttachment(packed)
        assertNotNull(parsed)
        assertEquals(FileProviderType.PRIVATE_SERVER, parsed!!.providerType)
        assertEquals("Raspberry Pi 5 NVMe", parsed.providerLabel)
        assertEquals("MTC_HEAT42.pdf", parsed.name)
        assertEquals(245760L, parsed.sizeBytes)
        assertEquals("GVPL_ERP/Quality_Control/MTC_EN_10204_3_1/MTC_HEAT42.pdf", parsed.treePath)

        val legacyDrive = "https://drive.google.com/file/d/1AbCDefG/view?usp=drivesdk&gvpl_id=1AbCDefG&gvpl_name=Drawing.pdf&gvpl_size=1024&gvpl_mime=application/pdf"
        val parsedDrive = UniversalStorageEngine.parseUniversalAttachment(legacyDrive)
        assertNotNull(parsedDrive)
        assertEquals(FileProviderType.GOOGLE_DRIVE, parsedDrive!!.providerType)
        assertEquals("1AbCDefG", parsedDrive.fileId)
        assertEquals("Drawing.pdf", parsedDrive.name)

        assertNull(UniversalStorageEngine.parseUniversalAttachment("data:image/png;base64,AAA"))
    }

    @Test
    fun starterKitAndCollectionInventory_stayConsistentAndOrderOptionsBeforeAuth() {
        val kit = UniversalStorageEngine.buildSelfHostedGatewayStarterKit("GVPL_PLANT_1")
        assertTrue(kit.contains("GVPL_PLANT_1"))
        assertTrue(kit.contains("/api/health"))
        assertTrue(kit.contains("/api/files/upload"))
        assertTrue(kit.contains("/api/db/collections/:name"))
        assertTrue(kit.contains("sha256"))
        assertTrue(kit.contains("sizeBytes"))
        assertTrue(kit.contains("X-Storage-Free-Bytes"))
        val corsIdx = kit.indexOf("app.options('*', cors(corsOptions));")
        val authIdx = kit.indexOf("return res.status(401)")
        assertTrue(corsIdx > 0 && authIdx > corsIdx)
        assertEquals(36, CloudStorageManager.WORKSPACE_COLLECTIONS.size)
    }

    @Test
    fun mergePreservingMaskedSecrets_andClassifyStorageError_handleEdgeCases() {
        val existing = UniversalStorageAdminSecrets(
            privateDatabaseSecrets = StorageProfileSecrets(
                passwordOrToken = "real_db_token",
                secretAccessKey = "real_s3_secret",
                customHeadersJson = """{"X-Auth":"keep"}"""
            ),
            privateFilesSecrets = StorageProfileSecrets(passwordOrToken = "real_file_token")
        )
        val maskedIncoming = UniversalStorageAdminSecrets(
            privateDatabaseSecrets = StorageProfileSecrets(
                passwordOrToken = UniversalStorageEngine.SECRET_MASK,
                secretAccessKey = "",
                customHeadersJson = "{}"
            ),
            privateFilesSecrets = StorageProfileSecrets(passwordOrToken = "new_file_token")
        )
        val mergedStrict = UniversalStorageEngine.mergePreservingMaskedSecrets(
            incoming = maskedIncoming,
            existing = existing,
            preserveBlankFromExisting = false
        )
        assertEquals("real_db_token", mergedStrict.privateDatabaseSecrets.passwordOrToken)
        assertEquals("", mergedStrict.privateDatabaseSecrets.secretAccessKey)
        assertEquals("new_file_token", mergedStrict.privateFilesSecrets.passwordOrToken)

        val mergedPreloadSafe = UniversalStorageEngine.mergePreservingMaskedSecrets(
            incoming = maskedIncoming,
            existing = existing,
            preserveBlankFromExisting = true
        )
        assertEquals("real_db_token", mergedPreloadSafe.privateDatabaseSecrets.passwordOrToken)
        assertEquals("real_s3_secret", mergedPreloadSafe.privateDatabaseSecrets.secretAccessKey)
        assertEquals("""{"X-Auth":"keep"}""", mergedPreloadSafe.privateDatabaseSecrets.customHeadersJson)

        assertEquals(
            StorageDiagnosticCategory.FIRESTORE_PERMISSION,
            UniversalStorageEngine.classifyStorageError("Save", "PERMISSION_DENIED: Missing or insufficient permissions.").category
        )
        assertEquals(
            StorageDiagnosticCategory.CORS_BLOCKED,
            UniversalStorageEngine.classifyStorageError("Test", "CORS preflight Access-Control-Allow-Origin blocked").category
        )
        assertEquals(
            StorageDiagnosticCategory.TIMEOUT,
            UniversalStorageEngine.classifyStorageError("Test", "Connection timed out after 30s").category
        )
        assertEquals(
            StorageDiagnosticCategory.AUTH_REJECTED,
            UniversalStorageEngine.classifyStorageError("Test", "HTTP 401 Unauthorized").category
        )
        assertEquals(
            StorageDiagnosticCategory.LAN_POLICY_BLOCKED,
            UniversalStorageEngine.classifyStorageError("Test", "Host is not in LAN HTTP Allowlist").category
        )
        assertEquals(
            StorageDiagnosticCategory.SSL_CERTIFICATE,
            UniversalStorageEngine.classifyStorageError("Test", "SSLHandshakeException: PKIX path building failed").category
        )
        assertEquals(
            StorageDiagnosticCategory.VALIDATION,
            UniversalStorageEngine.classifyStorageError("Save", "Enter a valid server host or URL").category
        )
        assertEquals(
            StorageDiagnosticCategory.NETWORK_UNREACHABLE,
            UniversalStorageEngine.classifyStorageError("Test", "Network unreachable (ECONNREFUSED)").category
        )
    }

    @Test
    fun encryptedConfigVault_roundTripsAndRejectsWrongPasswordOrTampering() {
        val cfg = UniversalStoragePublicConfig(
            activeDatabaseProvider = DatabaseProviderType.PRIVATE_SERVER,
            activeFileProvider = FileProviderType.PRIVATE_SERVER,
            liveMirrorTarget = "PRIVATE_SERVER",
            allowLanHttp = true,
            lanAllowlistHosts = listOf("192.168.1.50", "raspberrypi.local"),
            privateDatabaseProfile = StorageConnectionProfile(
                id = "private_db",
                label = "Pi 5 NVMe",
                protocol = PrivateServerProtocol.REST_API,
                hostUrl = "http://raspberrypi.local",
                port = "8787",
                rootPath = "GVPL_ERP",
                useTls = false,
                allowLanHttp = true
            )
        )
        val secrets = UniversalStorageAdminSecrets(
            privateDatabaseSecrets = StorageProfileSecrets(
                passwordOrToken = "gvpl_super_secret_token_99",
                secretAccessKey = "s3_secret_123",
                customHeadersJson = """{"X-Plant":"Unit-2"}"""
            )
        )

        // Short password rejected
        val shortPass = UniversalStorageEngine.encryptStorageConfigBundle(cfg, secrets, "12345", "Admin")
        assertTrue(shortPass.isFailure)

        val encryptedJson = UniversalStorageEngine.encryptStorageConfigBundle(
            config = cfg,
            secrets = secrets,
            passphrase = "Gvpl@Vault#2026",
            exportedBy = "Harshil Admin"
        ).getOrThrow()

        assertTrue(encryptedJson.contains(UniversalStorageEngine.CONFIG_ENC_FORMAT))
        assertFalse(encryptedJson.contains("gvpl_super_secret_token_99"))

        // Round-trip success
        val decrypted = UniversalStorageEngine.decryptStorageConfigBundle(encryptedJson, "Gvpl@Vault#2026").getOrThrow()
        assertEquals(DatabaseProviderType.PRIVATE_SERVER, decrypted.config.activeDatabaseProvider)
        assertEquals(FileProviderType.PRIVATE_SERVER, decrypted.config.activeFileProvider)
        assertEquals("http://raspberrypi.local", decrypted.config.privateDatabaseProfile.hostUrl)
        assertEquals("gvpl_super_secret_token_99", decrypted.secrets.privateDatabaseSecrets.passwordOrToken)
        assertEquals("s3_secret_123", decrypted.secrets.privateDatabaseSecrets.secretAccessKey)
        assertEquals("Harshil Admin", decrypted.exportedBy)

        // Wrong password rejected
        val wrongPass = UniversalStorageEngine.decryptStorageConfigBundle(encryptedJson, "WrongPassword!")
        assertTrue(wrongPass.isFailure)

        // Tampered ciphertext rejected by AES-GCM tag
        val env = JSONObject(encryptedJson)
        val origCt = env.getString("ciphertextB64")
        val flippedChar = if (origCt.first() == 'A') 'B' else 'A'
        env.put("ciphertextB64", flippedChar + origCt.drop(1))
        val tampered = UniversalStorageEngine.decryptStorageConfigBundle(env.toString(), "Gvpl@Vault#2026")
        assertTrue(tampered.isFailure)
    }

    @Test
    fun manifestSha256_isDeterministicAndMigrationCheckpointRoundTrips() {
        val c1 = CollectionIntegrityCheck("items", "Items", 12, 4096L, "aaa", "aaa", true)
        val c2 = CollectionIntegrityCheck("vendors", "Vendors", 8, 2048L, "bbb", "bbb", true)

        val h1 = UniversalStorageEngine.computeCollectionManifestSha256(listOf(c1, c2))
        val h2 = UniversalStorageEngine.computeCollectionManifestSha256(listOf(c2, c1))
        assertEquals(64, h1.length)
        assertEquals(h1, h2)

        val c2Modified = c2.copy(docCount = 9)
        val h3 = UniversalStorageEngine.computeCollectionManifestSha256(listOf(c1, c2Modified))
        assertNotEquals(h1, h3)

        val chk = MigrationCheckpoint(
            checkpointId = "chk_101",
            direction = "PUSH",
            profileId = "private_db",
            profileLabel = "Pi 5 NVMe",
            isOtherCloud = false,
            completedCollections = listOf("items", "vendors"),
            copiedDocs = 20,
            totalCollections = 36,
            lastError = "Network dropped on col 3",
            updatedAtIso = "2026-12-23T10:00:00Z",
            completedChecks = listOf(c1, c2)
        )
        val restored = MigrationCheckpoint.fromJsonString(chk.toJsonString())
        assertNotNull(restored)
        assertEquals("chk_101", restored!!.checkpointId)
        assertEquals(listOf("items", "vendors"), restored.completedCollections)
        assertEquals(20, restored.copiedDocs)
        assertEquals(2, restored.completedChecks.size)
        assertEquals("aaa", restored.completedChecks[0].targetSha256)
    }

    @Test
    fun offlineQueueAndLocalEncryptedCache_persistCorrectly() {
        val ctx = RuntimeEnvironment.getApplication()
        StorageOfflineQueue.clearQueue(ctx)
        StorageOfflineQueue.clearCheckpoint(ctx)
        StorageOfflineQueue.clearCachedStorageSecrets(ctx)

        val cachedCfg = UniversalStoragePublicConfig(
            activeDatabaseProvider = DatabaseProviderType.PRIVATE_SERVER,
            allowLanHttp = true,
            lanAllowlistHosts = listOf("127.0.0.1", "localhost", "192.168.1.50"),
            privateDatabaseProfile = StorageConnectionProfile(
                id = "private_db",
                label = "Office Server",
                hostUrl = "http://192.168.1.50",
                port = "8787",
                useTls = false,
                allowLanHttp = true
            )
        )
        val cachedSecs = UniversalStorageAdminSecrets(
            privateDatabaseSecrets = StorageProfileSecrets(passwordOrToken = "local_cache_secret_88")
        )
        StorageOfflineQueue.saveCachedStorageConfig(ctx, cachedCfg)
        StorageOfflineQueue.saveCachedStorageSecrets(ctx, cachedSecs)

        val loadedCfg = StorageOfflineQueue.loadCachedStorageConfig(ctx)
        val loadedSecs = StorageOfflineQueue.loadCachedStorageSecrets(ctx)
        assertNotNull(loadedCfg)
        assertNotNull(loadedSecs)
        assertEquals("http://192.168.1.50", loadedCfg!!.privateDatabaseProfile.hostUrl)
        assertEquals("local_cache_secret_88", loadedSecs!!.privateDatabaseSecrets.passwordOrToken)

        StorageOfflineQueue.clearCachedStorageSecrets(ctx)
        assertNull(StorageOfflineQueue.loadCachedStorageSecrets(ctx))

        val firstMirror = OfflineStorageQueueItem(
            id = "q_1",
            kind = OfflineQueueKind.MIRROR_DOC,
            profileId = "private_db",
            isOtherCloud = false,
            collectionName = "purchase_orders",
            docId = "PO-001",
            payloadJson = """{"status":"OPEN"}""",
            sizeBytes = 17L,
            createdAtIso = "23-12-2026 10:00:00"
        )
        val updatedMirror = firstMirror.copy(id = "q_2", payloadJson = """{"status":"APPROVED"}""")
        val pdfUpload = OfflineStorageQueueItem(
            id = "q_3",
            kind = OfflineQueueKind.FILE_UPLOAD,
            profileId = "private_files",
            isOtherCloud = false,
            payloadJson = "JVBERi0xLjQ=",
            relativeTreePath = "GVPL_ERP/Quality_Control/MTC_EN_10204_3_1/MTC_01.pdf",
            fileName = "MTC_01.pdf",
            mimeType = "application/pdf",
            sizeBytes = 8L,
            sha256Hex = "deadbeef",
            createdAtIso = "23-12-2026 10:01:00"
        )

        StorageOfflineQueue.enqueueItem(ctx, firstMirror)
        StorageOfflineQueue.enqueueItem(ctx, updatedMirror)
        StorageOfflineQueue.enqueueItem(ctx, pdfUpload)

        // MIRROR_DOC on same collectionName/docId deduplicated
        val items = StorageOfflineQueue.getItems(ctx)
        assertEquals(2, items.size)
        assertEquals("q_2", items[0].id)
        assertTrue(items[0].payloadJson.contains("APPROVED"))
        assertEquals("q_3", items[1].id)

        // Retry increment
        val afterRetry = StorageOfflineQueue.markRetryFailed(ctx, "q_3", "Timeout 504")
        assertEquals(1, afterRetry.first { it.id == "q_3" }.retryCount)
        assertEquals("Timeout 504", afterRetry.first { it.id == "q_3" }.lastError)

        // Remove single item
        val afterRemove = StorageOfflineQueue.removeItem(ctx, "q_2")
        assertEquals(1, afterRemove.size)
        assertEquals("q_3", afterRemove[0].id)

        // Activity ring persistence
        val actList = StorageOfflineQueue.appendLocalActivity(
            ctx,
            StorageActivityEntry(
                id = "act_1",
                timestamp = "23-12-2026 10:05:00",
                actorName = "Admin",
                action = "MIRROR_FAIL",
                targetLabel = "Pi 5",
                summary = "Queued locally",
                tone = StorageActivityTone.WARNING
            )
        )
        assertTrue(actList.any { it.id == "act_1" && it.action == "MIRROR_FAIL" })

        StorageOfflineQueue.clearQueue(ctx)
        assertTrue(StorageOfflineQueue.getItems(ctx).isEmpty())
    }

    @Test
    fun storageAdapters_webDavAndRestLiveProbesReportAccurateReadWriteAndAuth() = runBlocking {
        var allowMkcol = false
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            when (ex.requestMethod.uppercase()) {
                "GET" -> {
                    if (ex.requestURI.path == "/api/health") {
                        val auth = ex.requestHeaders.getFirst("Authorization").orEmpty()
                        if (auth != "Bearer valid_token") {
                            val bytes = """{"ok":false}""".toByteArray()
                            ex.sendResponseHeaders(401, bytes.size.toLong())
                            ex.responseBody.use { it.write(bytes) }
                        } else {
                            ex.responseHeaders.add("X-Storage-Free-Bytes", "536870912000")
                            val bytes = """{"ok":true,"canRead":true,"canWrite":true,"freeBytes":536870912000}""".toByteArray()
                            ex.sendResponseHeaders(200, bytes.size.toLong())
                            ex.responseBody.use { it.write(bytes) }
                        }
                    } else {
                        ex.sendResponseHeaders(404, -1)
                    }
                }
                "PROPFIND" -> {
                    val xml = """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:"><d:response><d:propstat><d:prop><d:quota-available-bytes>1099511627776</d:quota-available-bytes></d:prop></d:propstat></d:response></d:multistatus>""".toByteArray()
                    ex.sendResponseHeaders(207, xml.size.toLong())
                    ex.responseBody.use { it.write(xml) }
                }
                "MKCOL" -> {
                    val code = if (allowMkcol) 201 else 403
                    ex.sendResponseHeaders(code, -1)
                }
                else -> ex.sendResponseHeaders(405, -1)
            }
            ex.close()
        }
        server.start()
        try {
            val port = server.address.port.toString()

            // REST 401 test
            val restProfile = StorageConnectionProfile(
                id = "rest_local",
                label = "Local Gateway",
                protocol = PrivateServerProtocol.REST_API,
                hostUrl = "http://127.0.0.1",
                port = port,
                useTls = false,
                allowLanHttp = true
            )
            val restUnauth = StorageAdapters.testLiveConnection(
                restProfile,
                StorageProfileSecrets(passwordOrToken = "wrong_token"),
                globalAllowLanHttp = true,
                lanAllowlist = UniversalStorageEngine.DEFAULT_LAN_ALLOWLIST_HOSTS
            )
            assertEquals(ConnectionProbeStatus.AUTH_ERROR, restUnauth.status)

            // REST 200 + freeBytes header test
            val restOk = StorageAdapters.testLiveConnection(
                restProfile,
                StorageProfileSecrets(passwordOrToken = "valid_token"),
                globalAllowLanHttp = true,
                lanAllowlist = UniversalStorageEngine.DEFAULT_LAN_ALLOWLIST_HOSTS
            )
            assertEquals(ConnectionProbeStatus.CONNECTED, restOk.status)
            assertTrue(restOk.canRead)
            assertTrue(restOk.canWrite)
            assertEquals(536870912000L, restOk.freeBytes)

            // WebDAV MKCOL 403 -> canWrite MUST be false!
            val webDavProfile = StorageConnectionProfile(
                id = "dav_local",
                label = "Local WebDAV",
                protocol = PrivateServerProtocol.WEBDAV,
                hostUrl = "http://127.0.0.1",
                port = port,
                rootPath = "GVPL_ERP",
                useTls = false,
                allowLanHttp = true
            )
            allowMkcol = false
            val davReadOnly = StorageAdapters.testLiveConnection(
                webDavProfile,
                StorageProfileSecrets(),
                globalAllowLanHttp = true,
                lanAllowlist = UniversalStorageEngine.DEFAULT_LAN_ALLOWLIST_HOSTS
            )
            assertEquals(ConnectionProbeStatus.CONNECTED, davReadOnly.status)
            assertTrue(davReadOnly.canRead)
            assertFalse(davReadOnly.canWrite)
            assertEquals(1099511627776L, davReadOnly.freeBytes)

            // WebDAV MKCOL 201 -> canWrite MUST be true!
            allowMkcol = true
            val davRw = StorageAdapters.testLiveConnection(
                webDavProfile,
                StorageProfileSecrets(),
                globalAllowLanHttp = true,
                lanAllowlist = UniversalStorageEngine.DEFAULT_LAN_ALLOWLIST_HOSTS
            )
            assertEquals(ConnectionProbeStatus.CONNECTED, davRw.status)
            assertTrue(davRw.canRead)
            assertTrue(davRw.canWrite)
        } finally {
            server.stop(0)
        }
    }
}
