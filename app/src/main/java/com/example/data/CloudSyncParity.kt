package com.example.data

enum class ServerDeleteStatus {
    VERIFIED_DELETED,
    STILL_PENDING,
    STILL_EXISTS,
    UNVERIFIED_OFFLINE
}

data class ServerResyncReport(
    val totalDocs: Int,
    val succeededCollections: Int,
    val totalCollections: Int,
    val failedCollections: Map<String, String> = emptyMap(),
    val pendingWriteFlushTimedOut: Boolean = false,
    val syncedAt: String = ""
) {
    val hasErrors: Boolean get() = failedCollections.isNotEmpty()
    val allFailed: Boolean get() = totalCollections > 0 && succeededCollections == 0 && failedCollections.isNotEmpty()
}

object CloudSyncParity {
    const val PRIMARY_PROJECT_ID = "gen-lang-client-0238064153"
    const val PRIMARY_DATABASE_ID = "ai-studio-android-gvplnexu-0c2161f7-7f86-4ec8-aa61-03b5102a4491"

    fun normalizeDatabaseId(raw: String?): String {
        val trimmed = raw.orEmpty().trim()
        if (trimmed.isBlank()) return PRIMARY_DATABASE_ID
        if (trimmed.equals("default", ignoreCase = true) || trimmed == "(default)") return "(default)"
        return trimmed
    }

    fun isPrimaryTarget(projectId: String?, databaseId: String?): Boolean {
        val proj = projectId.orEmpty().trim()
        val dbId = normalizeDatabaseId(databaseId)
        return proj == PRIMARY_PROJECT_ID && dbId == PRIMARY_DATABASE_ID
    }

    fun formatDeleteStatusMessage(
        label: String,
        status: ServerDeleteStatus,
        isAdminForceOverride: Boolean = false
    ): String {
        val prefix = if (isAdminForceOverride) "Admin Force Deleted $label" else "Deleted $label"
        return when (status) {
            ServerDeleteStatus.VERIFIED_DELETED ->
                "$prefix & verified on Firebase Cloud Server."
            ServerDeleteStatus.STILL_PENDING ->
                "$label delete is queued locally ONLY (not yet confirmed on server). Check internet & tap Force Sync."
            ServerDeleteStatus.STILL_EXISTS ->
                "Warning: $label still exists on Firebase Server after delete. Check permissions or tap Force Sync."
            ServerDeleteStatus.UNVERIFIED_OFFLINE ->
                "$prefix locally, but server confirmation timed out. Check network & tap Force Sync."
        }
    }

    fun formatResyncSummary(report: ServerResyncReport): String {
        return when {
            report.allFailed -> {
                val first = report.failedCollections.entries.firstOrNull()
                "Cloud Sync FAILED across all ${report.totalCollections} collections (${first?.key}: ${first?.value ?: "Server unreachable"})."
            }
            report.hasErrors -> {
                val cols = report.failedCollections.keys.take(4).joinToString(", ")
                val suffix = if (report.failedCollections.size > 4) " +${report.failedCollections.size - 4} more" else ""
                "Synced ${report.succeededCollections}/${report.totalCollections} collections (${report.totalDocs} records). Failed: $cols$suffix."
            }
            report.pendingWriteFlushTimedOut ->
                "Fetched ${report.totalDocs} server records, but pending local writes did not finish uploading. Check internet & retry."
            else ->
                "Cloud Sync verified ${report.totalDocs} records across all ${report.succeededCollections} collections."
        }
    }
}
