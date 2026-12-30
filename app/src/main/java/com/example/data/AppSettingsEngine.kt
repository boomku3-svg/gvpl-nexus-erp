package com.example.data

enum class RepoValidationStatus { VALID, INVALID }

data class GithubRepoValidation(
    val ok: Boolean,
    val owner: String,
    val repo: String,
    val errorMessage: String = ""
)

enum class ChecksumVerifyResult {
    SKIPPED_NO_MANIFEST_HASH,
    MATCH,
    MISMATCH
}

enum class ChecksumAlgorithm(val label: String) {
    NONE("NONE"),
    SHA1("SHA-1"),
    SHA256("SHA-256")
}

data class ApkChecksumVerification(
    val status: ChecksumVerifyResult,
    val algorithm: ChecksumAlgorithm,
    val expectedHash: String = "",
    val actualHash: String = ""
)

data class BackupCollectionCount(
    val name: String,
    val count: Int,
    val recognized: Boolean
)

data class BackupPreview(
    val ok: Boolean,
    val errorMessage: String = "",
    val app: String = "",
    val schemaVersion: String = "",
    val exportedAt: String = "",
    val workspaceId: String = "",
    val totalDocuments: Int = 0,
    val collections: List<BackupCollectionCount> = emptyList(),
    val warnings: List<String> = emptyList()
)

enum class SettingsResetCategory(val label: String) {
    DISPLAY("Display & Theme"),
    UPDATES("GitHub Updates"),
    ALERTS("Smart Alerts"),
    PRINT("Print & Export"),
    DEFAULTS("Regional & ERP Defaults"),
    ALL_SAFE("General Preferences (Keep Cloud & PIN)")
}

/**
 * Pure Kotlin engine for App Settings & Updates logic:
 * repo validation, checksum verification, skip-version rules, quiet-hours math,
 * PIN auto-lock timeout, backup JSON inspection, and safe selective resets.
 * Zero Android framework dependencies so every path is JVM unit-testable.
 */
object AppSettingsEngine {

    const val DEFAULT_GITHUB_OWNER = "boomku3-svg"
    const val DEFAULT_GITHUB_REPO = "gvpl-nexus-erp"

    private val REPO_SEGMENT_REGEX = Regex("^[A-Za-z0-9](?:[A-Za-z0-9._-]{0,98}[A-Za-z0-9])?$")
    private val TIME_HHMM_REGEX = Regex("^([01]\\d|2[0-3]):([0-5]\\d)$")
    private val HEX_CLEAN_REGEX = Regex("[^0-9a-fA-F]")

    val ALLOWED_BACKUP_COLLECTIONS: Set<String> = setOf(
        "company_info", "config_masters", "employees", "members", "parties", "items",
        "purchase_orders", "store_transactions", "prcs", "process_logs",
        "outsource_challans", "qc_records", "sales_docs", "dispatches",
        "shift_attendance", "machine_downtime", "audit_logs", "team_messages",
        "finance_vouchers", "valve_serials", "bom_definitions", "capa_records",
        "vendor_rates", "factory_expenses", "payroll_records", "gate_and_audit_records",
        "tooling_assets", "qa_compliance_records", "crm_and_service_records",
        "banking_compliance_records", "ibr_mtcs", "ibr_logs", "ibr_moves", "ibr_orders",
        "ai_learning_memory", "ai_config"
    )

    val OPTIONAL_BACKUP_COLLECTIONS: Set<String> = setOf(
        "system_counters", "erp_rollups"
    )

    private fun isRecognizedBackupCollection(colName: String): Boolean =
        colName in ALLOWED_BACKUP_COLLECTIONS || colName in OPTIONAL_BACKUP_COLLECTIONS

    val QUIET_HOUR_PRESETS: List<String> = listOf(
        "00:00", "01:00", "05:00", "06:00", "07:00", "08:00",
        "19:00", "20:00", "21:00", "22:00", "23:00", "23:30"
    )

    fun validateGithubRepo(rawOwner: String, rawRepo: String): GithubRepoValidation {
        val owner = rawOwner.trim()
        val repo = rawRepo.trim()
        if (owner.isEmpty() || repo.isEmpty()) {
            return GithubRepoValidation(
                ok = false,
                owner = owner,
                repo = repo,
                errorMessage = "GitHub owner and repository name are both required."
            )
        }
        if (owner.contains('/') || repo.contains('/') || owner.contains(' ') || repo.contains(' ')) {
            return GithubRepoValidation(
                ok = false,
                owner = owner,
                repo = repo,
                errorMessage = "Enter owner and repo separately without spaces or slashes."
            )
        }
        if (!REPO_SEGMENT_REGEX.matches(owner)) {
            return GithubRepoValidation(
                ok = false,
                owner = owner,
                repo = repo,
                errorMessage = "Invalid GitHub owner format. Use letters, numbers, hyphens, dots, or underscores."
            )
        }
        if (!REPO_SEGMENT_REGEX.matches(repo)) {
            return GithubRepoValidation(
                ok = false,
                owner = owner,
                repo = repo,
                errorMessage = "Invalid repository name format. Use letters, numbers, hyphens, dots, or underscores."
            )
        }
        return GithubRepoValidation(ok = true, owner = owner, repo = repo)
    }

    fun normalizeHexHash(raw: String): String =
        raw.trim().replace(HEX_CLEAN_REGEX, "").lowercase()

    fun normalizeSha1(raw: String): String = normalizeHexHash(raw)

    fun verifyChecksum(expectedSha1: String, actualSha1: String): ChecksumVerifyResult {
        if (expectedSha1.isBlank()) return ChecksumVerifyResult.SKIPPED_NO_MANIFEST_HASH
        val exp = normalizeHexHash(expectedSha1)
        val act = normalizeHexHash(actualSha1)
        if (exp.length != 40 || act.length != 40) return ChecksumVerifyResult.MISMATCH
        return if (exp == act) ChecksumVerifyResult.MATCH else ChecksumVerifyResult.MISMATCH
    }

    fun verifySha256(expectedSha256: String, actualSha256: String): ChecksumVerifyResult {
        if (expectedSha256.isBlank()) return ChecksumVerifyResult.SKIPPED_NO_MANIFEST_HASH
        val exp = normalizeHexHash(expectedSha256)
        val act = normalizeHexHash(actualSha256)
        if (exp.length != 64 || act.length != 64) return ChecksumVerifyResult.MISMATCH
        return if (exp == act) ChecksumVerifyResult.MATCH else ChecksumVerifyResult.MISMATCH
    }

    fun verifyBestChecksum(
        expectedSha256: String,
        actualSha256: String,
        expectedSha1: String,
        actualSha1: String
    ): ApkChecksumVerification {
        val normExp256 = normalizeHexHash(expectedSha256)
        val normAct256 = normalizeHexHash(actualSha256)
        if (expectedSha256.isNotBlank()) {
            return ApkChecksumVerification(
                status = verifySha256(expectedSha256, actualSha256),
                algorithm = ChecksumAlgorithm.SHA256,
                expectedHash = normExp256,
                actualHash = normAct256
            )
        }
        val normExp1 = normalizeHexHash(expectedSha1)
        val normAct1 = normalizeHexHash(actualSha1)
        if (expectedSha1.isNotBlank()) {
            return ApkChecksumVerification(
                status = verifyChecksum(expectedSha1, actualSha1),
                algorithm = ChecksumAlgorithm.SHA1,
                expectedHash = normExp1,
                actualHash = normAct1
            )
        }
        return ApkChecksumVerification(
            status = ChecksumVerifyResult.SKIPPED_NO_MANIFEST_HASH,
            algorithm = ChecksumAlgorithm.NONE
        )
    }

    fun hasZipMagicHeader(firstFourBytes: ByteArray): Boolean {
        if (firstFourBytes.size < 4) return false
        return firstFourBytes[0] == 0x50.toByte() &&
            firstFourBytes[1] == 0x4B.toByte() &&
            firstFourBytes[2] == 0x03.toByte() &&
            firstFourBytes[3] == 0x04.toByte()
    }

    val MIRROR_PROXY_PREFIXES: List<Pair<String, String>> = listOf(
        "Verified Mirror 1 (ghfast)" to "https://ghfast.top/",
        "Verified Mirror 2 (gh-proxy)" to "https://gh-proxy.com/"
    )

    fun hasVerifiableManifestHash(sha256: String, sha1: String): Boolean {
        return normalizeHexHash(sha256).length == 64 || normalizeHexHash(sha1).length == 40
    }

    fun normalizeDownloadPartialBytes(existingBytes: Long, expectedSizeBytes: Long): Long {
        if (existingBytes <= 0L) return 0L
        if (expectedSizeBytes > 0L && existingBytes > expectedSizeBytes) return 0L
        return existingBytes
    }

    fun buildDownloadRouteCandidates(
        primaryUrl: String,
        apiAssetUrl: String = "",
        hasVerifiedHash: Boolean = false
    ): List<Pair<String, String>> {
        val cleanPrimary = primaryUrl.trim()
        val cleanApi = apiAssetUrl.trim()
        val routes = mutableListOf<Pair<String, String>>()
        if (cleanPrimary.startsWith("https://", ignoreCase = true)) {
            routes += ("Direct GitHub (IPv4)" to cleanPrimary)
        }
        if (cleanApi.startsWith("https://api.github.com/", ignoreCase = true)) {
            routes += ("GitHub API Stream" to cleanApi)
        }
        if (hasVerifiedHash && cleanPrimary.startsWith("https://github.com/", ignoreCase = true)) {
            for ((label, prefix) in MIRROR_PROXY_PREFIXES) {
                routes += (label to "$prefix$cleanPrimary")
            }
        }
        return routes.distinctBy { it.second }
    }

    fun compareSemanticVersions(remoteVersion: String, currentVersion: String): Int {
        fun parts(raw: String): List<Int> =
            raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
                .split('.')
                .map { it.toIntOrNull() ?: 0 }

        val a = parts(remoteVersion)
        val b = parts(currentVersion)
        val maxLen = maxOf(a.size, b.size)
        for (i in 0 until maxLen) {
            val diff = (a.getOrElse(i) { 0 }) - (b.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    fun isReleaseNewer(
        remoteVersionCode: Int,
        remoteVersionName: String,
        currentVersionCode: Int,
        currentVersionName: String
    ): Boolean {
        if (remoteVersionCode > 0 && currentVersionCode > 0) {
            if (remoteVersionCode > currentVersionCode) return true
            if (remoteVersionCode < currentVersionCode) return false
        }
        return compareSemanticVersions(remoteVersionName, currentVersionName) > 0
    }

    fun shouldShowUpdate(
        remoteVersionCode: Int,
        currentVersionCode: Int,
        skippedVersionCode: Int,
        manualOrNotification: Boolean,
        remoteVersionName: String = "",
        currentVersionName: String = ""
    ): Boolean {
        val newer = if (remoteVersionName.isNotBlank() && currentVersionName.isNotBlank()) {
            isReleaseNewer(remoteVersionCode, remoteVersionName, currentVersionCode, currentVersionName)
        } else {
            remoteVersionCode > currentVersionCode
        }
        if (!newer) return false
        if (manualOrNotification) return true
        return remoteVersionCode <= 0 || remoteVersionCode != skippedVersionCode
    }

    fun isValidTimeHHmm(raw: String): Boolean = TIME_HHMM_REGEX.matches(raw.trim())

    fun parseTimeToMinutes(raw: String): Int? {
        val m = TIME_HHMM_REGEX.matchEntire(raw.trim()) ?: return null
        val hh = m.groupValues[1].toInt()
        val mm = m.groupValues[2].toInt()
        return hh * 60 + mm
    }

    fun isQuietHoursActive(
        enabled: Boolean,
        startHHmm: String,
        endHHmm: String,
        currentMinutesOfDay: Int
    ): Boolean {
        if (!enabled) return false
        val start = parseTimeToMinutes(startHHmm) ?: return false
        val end = parseTimeToMinutes(endHHmm) ?: return false
        val cur = currentMinutesOfDay.coerceIn(0, 1439)
        if (start == end) return false
        return if (start < end) {
            cur in start until end
        } else {
            // Overnight range (e.g., 22:00 -> 07:00)
            cur >= start || cur < end
        }
    }

    fun shouldAutoLockOnResume(
        pinLockEnabled: Boolean,
        pinHash: String,
        autoLockMinutes: Int,
        backgroundedDurationMs: Long
    ): Boolean {
        if (!pinLockEnabled || pinHash.isBlank()) return false
        if (backgroundedDurationMs < 0L) return false
        val clampedMinutes = autoLockMinutes.coerceAtLeast(0)
        if (clampedMinutes == 0) return true
        return backgroundedDurationMs >= clampedMinutes * 60_000L
    }

    fun isValidPinDigits(pin: String): Boolean = pin.length in 4..6 && pin.all { it.isDigit() }

    private val WEAK_PIN_SET: Set<String> = setOf(
        "0000", "1111", "2222", "3333", "4444", "5555", "6666", "7777", "8888", "9999",
        "1234", "4321", "1212", "2121", "1122", "2211", "2580", "0852", "1004", "2000",
        "00000", "11111", "12345", "54321",
        "000000", "111111", "222222", "333333", "444444", "555555", "666666", "777777",
        "888888", "999999", "123456", "654321", "121212", "112233", "123123"
    )

    fun isWeakPin(pin: String): Boolean {
        val clean = pin.trim()
        if (!isValidPinDigits(clean)) return true
        if (clean in WEAK_PIN_SET) return true
        if (clean.all { it == clean[0] }) return true
        var asc = true
        var desc = true
        for (i in 1 until clean.length) {
            val diff = clean[i] - clean[i - 1]
            if (diff != 1) asc = false
            if (diff != -1) desc = false
        }
        return asc || desc
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }

    const val PIN_LOCKOUT_FREE_ATTEMPTS = 5
    const val PIN_PBKDF2_ITERATIONS = 120_000

    data class PinLockoutState(
        val failedAttempts: Int = 0,
        val lockoutUntilMs: Long = 0L
    )

    fun computePinLockoutCooldownMs(failedAttempts: Int): Long {
        if (failedAttempts < PIN_LOCKOUT_FREE_ATTEMPTS) return 0L
        val over = failedAttempts - PIN_LOCKOUT_FREE_ATTEMPTS
        val schedule = longArrayOf(30_000L, 60_000L, 120_000L, 300_000L, 600_000L)
        return schedule[over.coerceIn(0, schedule.lastIndex)]
    }

    fun recordPinFailure(prev: PinLockoutState, nowMs: Long): PinLockoutState {
        val nextAttempts = prev.failedAttempts.coerceAtLeast(0) + 1
        val cooldown = computePinLockoutCooldownMs(nextAttempts)
        return PinLockoutState(
            failedAttempts = nextAttempts,
            lockoutUntilMs = if (cooldown > 0L) nowMs + cooldown else 0L
        )
    }

    fun recordPinSuccess(): PinLockoutState = PinLockoutState(0, 0L)

    fun getPinLockoutRemainingMs(state: PinLockoutState, nowMs: Long): Long =
        (state.lockoutUntilMs - nowMs).coerceAtLeast(0L)

    fun formatLockoutRemaining(remainingMs: Long): String {
        val totalSec = ((remainingMs + 999L) / 1000L).coerceAtLeast(0L)
        return if (totalSec >= 60L) {
            val mins = totalSec / 60L
            val secs = totalSec % 60L
            if (secs > 0L) "${mins}m ${secs}s" else "${mins}m"
        } else {
            "${totalSec}s"
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(java.util.Locale.US, "%.1f MB", mb)
        } else {
            String.format(java.util.Locale.US, "%.0f KB", (bytes / 1024.0).coerceAtLeast(1.0))
        }
    }

    fun buildExportFilename(
        baseName: String,
        extension: String,
        includeTimestamp: Boolean,
        timestampToken: String
    ): String {
        val cleanBase = baseName.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "GVPL_Export" }
        val cleanExt = extension.trim().trimStart('.').ifBlank { "csv" }
        return if (includeTimestamp && timestampToken.isNotBlank()) {
            "${cleanBase}_${timestampToken}.$cleanExt"
        } else {
            "$cleanBase.$cleanExt"
        }
    }

    fun resetCategory(current: AppSettingsState, category: SettingsResetCategory): AppSettingsState {
        val d = AppSettingsState()
        return when (category) {
            SettingsResetCategory.DISPLAY -> current.copy(
                displayMode = d.displayMode,
                uiScale = d.uiScale,
                fontScale = d.fontScale,
                themeMode = d.themeMode,
                accentPalette = d.accentPalette,
                densityMode = d.densityMode,
                orientationLock = d.orientationLock,
                keepScreenAwake = d.keepScreenAwake,
                highContrastBorders = d.highContrastBorders,
                showStatusIcons = d.showStatusIcons,
                pcSidebarDefaultOpen = d.pcSidebarDefaultOpen,
                showCompactNumbers = d.showCompactNumbers,
                showCurrencyDecimals = d.showCurrencyDecimals,
                showTopBarQuickModeToggle = d.showTopBarQuickModeToggle,
                enableAnimations = d.enableAnimations,
                compactActionMenu = d.compactActionMenu
            )
            SettingsResetCategory.UPDATES -> current.copy(
                githubRepoOwner = d.githubRepoOwner,
                githubRepoName = d.githubRepoName,
                autoCheckUpdates = d.autoCheckUpdates,
                backgroundCheckIntervalMinutes = d.backgroundCheckIntervalMinutes,
                wifiOnlyDownload = d.wifiOnlyDownload,
                notifyOnNewRelease = d.notifyOnNewRelease,
                skippedVersionCode = 0
            )
            SettingsResetCategory.ALERTS -> current.copy(
                alertsEnabled = d.alertsEnabled,
                alertLowStock = d.alertLowStock,
                alertDelayedPrcDispatch = d.alertDelayedPrcDispatch,
                alertQcHoldReject = d.alertQcHoldReject,
                alertPendingOutsource = d.alertPendingOutsource,
                alertMachineDowntime = d.alertMachineDowntime,
                alertPendingApprovals = d.alertPendingApprovals,
                alertSoundEnabled = d.alertSoundEnabled,
                alertVibrateEnabled = d.alertVibrateEnabled,
                quietHoursEnabled = d.quietHoursEnabled,
                quietHoursStart = d.quietHoursStart,
                quietHoursEnd = d.quietHoursEnd,
                lowStockMultiplier = d.lowStockMultiplier
            )
            SettingsResetCategory.PRINT -> current.copy(
                pdfPaperSize = d.pdfPaperSize,
                pdfIncludeGstinBank = d.pdfIncludeGstinBank,
                pdfIncludeQrHeader = d.pdfIncludeQrHeader,
                pdfFooterSignatory = d.pdfFooterSignatory,
                csvDelimiter = d.csvDelimiter,
                autoShareAfterExport = d.autoShareAfterExport,
                includeTimestampInFilenames = d.includeTimestampInFilenames
            )
            SettingsResetCategory.DEFAULTS -> current.copy(
                currencySymbol = d.currencySymbol,
                dateFormatPattern = d.dateFormatPattern,
                defaultStoreLocation = d.defaultStoreLocation,
                defaultValveCategory = d.defaultValveCategory,
                defaultGstPercent = d.defaultGstPercent,
                defaultShift = d.defaultShift,
                defaultDepartment = d.defaultDepartment,
                autoGenerateDocNumbers = d.autoGenerateDocNumbers,
                confirmBeforeDelete = d.confirmBeforeDelete,
                quickQrJumpToProduction = d.quickQrJumpToProduction,
                showSampleAndDefaultLoaders = d.showSampleAndDefaultLoaders
            )
            SettingsResetCategory.ALL_SAFE -> resetGeneralPreservingSafeState(current)
        }
    }

    /**
     * Resets general UI/update/alert/print/default preferences while safely preserving
     * custom backup Firebase credentials, Google Drive links, and active PIN lock state.
     */
    fun resetGeneralPreservingSafeState(current: AppSettingsState): AppSettingsState {
        return AppSettingsState(
            // Preserved security lock & gates
            pinLockEnabled = current.pinLockEnabled,
            pinHash = current.pinHash,
            pinFailedAttempts = current.pinFailedAttempts,
            pinLockoutUntilMs = current.pinLockoutUntilMs,
            autoLockMinutes = current.autoLockMinutes,
            requirePinForDelete = current.requirePinForDelete,
            requirePinForExport = current.requirePinForExport,
            maskFinancialValues = false,
            enableAuditTrail = current.enableAuditTrail,
            // Preserved update tracking
            lastNotifiedVersionCode = current.lastNotifiedVersionCode,
            lastCheckedTimestamp = current.lastCheckedTimestamp,
            // Preserved cloud storage profile & Drive linkage
            activeStorageProfile = current.activeStorageProfile,
            customFirebaseApiKey = current.customFirebaseApiKey,
            customFirebaseProjectId = current.customFirebaseProjectId,
            customFirebaseAppId = current.customFirebaseAppId,
            customFirebaseDatabaseId = current.customFirebaseDatabaseId,
            customFirebaseStorageBucket = current.customFirebaseStorageBucket,
            autoFailoverEnabled = current.autoFailoverEnabled,
            lastCloudBackupTime = current.lastCloudBackupTime,
            lastTransferSummary = current.lastTransferSummary,
            driveLinked = current.driveLinked,
            driveAccountEmail = current.driveAccountEmail,
            driveFolderId = current.driveFolderId,
            driveFolderUrl = current.driveFolderUrl
        )
    }

    fun parseBackupPreview(rawJson: String): BackupPreview {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return BackupPreview(ok = false, errorMessage = "Selected backup file is empty.")
        }
        val parsed = try {
            StrictJsonParser(trimmed).parse()
        } catch (e: Exception) {
            return BackupPreview(
                ok = false,
                errorMessage = "Invalid JSON syntax: ${e.message ?: "Unable to parse backup file."}"
            )
        }
        val root = parsed as? Map<*, *>
            ?: return BackupPreview(ok = false, errorMessage = "Backup JSON must be an object with a 'collections' section.")
        val colsRaw = root["collections"] as? Map<*, *>
            ?: return BackupPreview(ok = false, errorMessage = "Missing required 'collections' object. Select a valid GVPL Nexus ERP backup.")

        val counts = mutableListOf<BackupCollectionCount>()
        val warnings = mutableListOf<String>()
        var total = 0

        for ((rawKey, rawVal) in colsRaw) {
            val colName = rawKey?.toString().orEmpty()
            if (colName.isBlank()) continue
            val docCount = when (rawVal) {
                is List<*> -> rawVal.size
                is Map<*, *> -> rawVal.size
                else -> {
                    warnings += "Collection '$colName' is neither an object map nor a list and will be skipped."
                    continue
                }
            }
            val recognized = isRecognizedBackupCollection(colName)
            if (!recognized) {
                warnings += "Unknown collection '$colName' ($docCount docs) will be ignored."
            } else {
                total += docCount
            }
            counts += BackupCollectionCount(name = colName, count = docCount, recognized = recognized)
        }

        val sortedCounts = counts.sortedWith(
            compareByDescending<BackupCollectionCount> { it.recognized }
                .thenByDescending { it.count }
                .thenBy { it.name }
        )

        if (total == 0) {
            return BackupPreview(
                ok = false,
                errorMessage = "Backup contains zero restorable GVPL ERP documents.",
                app = root["app"]?.toString().orEmpty(),
                schemaVersion = root["schemaVersion"]?.toString().orEmpty(),
                exportedAt = root["exportedAt"]?.toString().orEmpty(),
                workspaceId = root["workspaceId"]?.toString().orEmpty(),
                collections = sortedCounts,
                warnings = warnings
            )
        }

        return BackupPreview(
            ok = true,
            app = root["app"]?.toString().orEmpty().ifBlank { "GVPL Nexus ERP" },
            schemaVersion = root["schemaVersion"]?.toString().orEmpty(),
            exportedAt = root["exportedAt"]?.toString().orEmpty(),
            workspaceId = root["workspaceId"]?.toString().orEmpty(),
            totalDocuments = total,
            collections = sortedCounts,
            warnings = warnings
        )
    }

    data class BackupIntegrityReport(
        val valid: Boolean,
        val totalDocuments: Int,
        val verifiedCollections: Int,
        val malformedDocs: Int,
        val errors: List<String> = emptyList(),
        val warnings: List<String> = emptyList()
    )

    fun verifyBackupBundleIntegrity(rawJson: String): BackupIntegrityReport {
        val preview = parseBackupPreview(rawJson)
        if (!preview.ok) {
            return BackupIntegrityReport(
                valid = false,
                totalDocuments = preview.totalDocuments,
                verifiedCollections = 0,
                malformedDocs = 0,
                errors = listOf(preview.errorMessage.ifBlank { "Invalid backup JSON payload." }),
                warnings = preview.warnings
            )
        }
        val errors = mutableListOf<String>()
        var malformedDocs = 0
        var verifiedCollections = 0
        try {
            val root = StrictJsonParser(rawJson.trim()).parse() as? Map<*, *>
            val cols = root?.get("collections") as? Map<*, *> ?: emptyMap<Any?, Any?>()
            for ((k, v) in cols) {
                val colName = k?.toString().orEmpty()
                if (!isRecognizedBackupCollection(colName)) continue
                when (v) {
                    is List<*> -> {
                        verifiedCollections += 1
                        v.forEachIndexed { idx, row ->
                            if (row !is Map<*, *>) {
                                malformedDocs += 1
                                if (errors.size < 8) {
                                    errors += "Collection '$colName' row #${idx + 1} is not a valid record object."
                                }
                            }
                        }
                    }
                    is Map<*, *> -> {
                        verifiedCollections += 1
                        v.forEach { (rawDocId, row) ->
                            val docId = rawDocId?.toString().orEmpty()
                            if (docId.isBlank() || row !is Map<*, *>) {
                                malformedDocs += 1
                                if (errors.size < 8) {
                                    val label = docId.ifBlank { "<empty>" }
                                    errors += "Collection '$colName' document '$label' is not a valid record object."
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            errors += e.message ?: "Unable to verify backup bundle rows."
        }
        return BackupIntegrityReport(
            valid = errors.isEmpty() && malformedDocs == 0 && preview.totalDocuments > 0,
            totalDocuments = preview.totalDocuments,
            verifiedCollections = verifiedCollections,
            malformedDocs = malformedDocs,
            errors = errors,
            warnings = preview.warnings
        )
    }

    /** Minimal strict RFC-8259 JSON parser with zero Android framework dependencies. */
    private class StrictJsonParser(private val src: String) {
        private var pos = 0

        fun parse(): Any? {
            skipWs()
            val v = parseValue()
            skipWs()
            if (pos != src.length) throw IllegalArgumentException("Unexpected trailing text at index $pos")
            return v
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun parseValue(): Any? {
            skipWs()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected character '${src[pos]}' at index $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++
            val map = linkedMapOf<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWs()
                if (pos >= src.length || src[pos] != '"') throw IllegalArgumentException("Expected string key at index $pos")
                val key = parseString()
                skipWs()
                if (pos >= src.length || src[pos] != ':') throw IllegalArgumentException("Expected ':' at index $pos")
                pos++
                map[key] = parseValue()
                skipWs()
                when {
                    pos < src.length && src[pos] == ',' -> pos++
                    pos < src.length && src[pos] == '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at index $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++
            val list = mutableListOf<Any?>()
            skipWs()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list += parseValue()
                skipWs()
                when {
                    pos < src.length && src[pos] == ',' -> pos++
                    pos < src.length && src[pos] == ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at index $pos")
                }
            }
        }

        private fun parseString(): String {
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Invalid unicode escape")
                                sb.append(src.substring(pos, pos + 4).toInt(16).toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Unknown escape '\\$esc'")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseLiteral(literal: String, value: Any?): Any? {
            if (!src.startsWith(literal, pos)) throw IllegalArgumentException("Expected '$literal' at index $pos")
            pos += literal.length
            return value
        }

        private fun parseNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            var isFloat = false
            if (pos < src.length && src[pos] == '.') {
                isFloat = true
                pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            val token = src.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }
    }
}
