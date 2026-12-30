package com.example.data

import android.content.Context
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Keep
@IgnoreExtraProperties
data class PresenceSessionRecord(
    @DocumentId val id: String = "",
    val uid: String = "",
    val deviceId: String = "",
    val sessionId: String = "",
    val platform: String = "android", // "web" | "desktop" | "android"
    val status: String = "online", // "online" | "offline" | "revoked"
    val displayName: String = "",
    val role: String = "staff",
    val appVersion: String = "",
    val lastSeen: Timestamp? = null,
    val clientHeartbeatMs: Long = 0L,
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun PresenceSessionRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> {
    val cleanUid = uid.trim().take(128)
    val base = mutableMapOf<String, Any>(
        "uid" to cleanUid,
        "deviceId" to deviceId.trim().ifBlank { "android_device" }.take(80),
        "sessionId" to sessionId.trim().ifBlank { "session" }.take(80),
        "platform" to when (platform.trim().lowercase(Locale.US)) {
            "web", "desktop", "android" -> platform.trim().lowercase(Locale.US)
            else -> "android"
        },
        "status" to if (status.equals("offline", ignoreCase = true)) "offline" else "online",
        "displayName" to displayName.trim().ifBlank { "GVPL Staff" }.take(120),
        "role" to role.trim().ifBlank { "staff" }.take(40),
        "lastSeen" to FieldValue.serverTimestamp(),
        "clientHeartbeatMs" to clientHeartbeatMs.coerceAtLeast(0L),
        "memberUids" to members.ifEmpty { listOf(cleanUid) },
        "createdBy" to cleanUid,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
    if (appVersion.isNotBlank()) {
        base["appVersion"] = appVersion.trim().take(40)
    }
    return base
}

data class OnlineUserPresenceSummary(
    val uid: String,
    val displayName: String,
    val role: String,
    val platforms: List<String>, // e.g., ["web", "android"]
    val sessionCount: Int,
    val lastSeenMs: Long,
    val lastSeenText: String
)

data class ActiveDeviceSessionItem(
    val docId: String,
    val uid: String,
    val sessionId: String,
    val deviceId: String,
    val platform: String,
    val status: String,
    val displayName: String,
    val role: String,
    val appVersion: String,
    val lastSeenMs: Long,
    val lastSeenText: String,
    val isCurrentDevice: Boolean,
    val isOnlineNow: Boolean,
    val isRevoked: Boolean
)

object PresenceEngine {
    const val HEARTBEAT_INTERVAL_MS = 60_000L
    const val STALE_SESSION_TTL_MS = 135_000L
    const val STALE_TICKER_INTERVAL_MS = 10_000L

    private const val PREFS_NAME = "gvpl_presence_prefs_v1"
    private const val KEY_DEVICE_ID = "presence_device_id"

    val processSessionId: String by lazy {
        "and_${UUID.randomUUID().toString().replace("-", "").take(12)}"
    }

    fun getOrCreateDeviceId(context: Context): String {
        val prefs = runCatching {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }.getOrNull() ?: return "and_ephemeral"
        val existing = prefs.getString(KEY_DEVICE_ID, null)?.trim().orEmpty()
        if (existing.isNotBlank()) return existing
        val created = "and_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        runCatching { prefs.edit().putString(KEY_DEVICE_ID, created).apply() }
        return created
    }

    private fun sanitizePart(raw: String, fallback: String): String {
        val cleaned = raw.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")
        return cleaned.ifBlank { fallback }
    }

    fun buildPresenceDocId(uid: String, deviceId: String, sessionId: String): String {
        val u = sanitizePart(uid, "user").take(40)
        val d = sanitizePart(deviceId, "device").take(36)
        val s = sanitizePart(sessionId, "sess").take(36)
        return "${u}_${d}_${s}".take(120)
    }

    fun resolveSessionLastSeenMs(session: PresenceSessionRecord): Long {
        val serverMs = session.lastSeen?.toDate()?.time ?: 0L
        return if (serverMs > 0L) serverMs else session.clientHeartbeatMs
    }

    fun isPresenceSessionOnline(
        session: PresenceSessionRecord,
        nowMs: Long = System.currentTimeMillis(),
        ttlMs: Long = STALE_SESSION_TTL_MS
    ): Boolean {
        if (!session.status.equals("online", ignoreCase = true)) return false
        val seenMs = resolveSessionLastSeenMs(session)
        if (seenMs <= 0L) return false
        // Align future skew tolerance (60s) with Web client so fast device clocks never extend presence
        val ageMs = nowMs - seenMs
        return ageMs <= ttlMs && seenMs <= (nowMs + 60_000L)
    }

    fun formatPlatformBadgeLabel(platform: String): String = when (platform.trim().lowercase(Locale.US)) {
        "desktop" -> "PC"
        "web" -> "Web"
        "android" -> "Android"
        else -> platform.trim().uppercase(Locale.US).ifBlank { "Device" }
    }

    fun formatLastSeenTime(ms: Long): String {
        if (ms <= 0L) return ""
        return runCatching {
            SimpleDateFormat("dd-MM HH:mm", Locale.US).format(Date(ms))
        }.getOrDefault("")
    }

    fun aggregateOnlineUsers(
        sessions: List<PresenceSessionRecord>,
        members: List<WorkspaceMember>,
        nowMs: Long = System.currentTimeMillis(),
        ttlMs: Long = STALE_SESSION_TTL_MS
    ): List<OnlineUserPresenceSummary> {
        val memberByUid = members.associateBy { it.uid.ifBlank { it.id } }
        val activeSessions = sessions.filter { s ->
            if (!isPresenceSessionOnline(s, nowMs, ttlMs)) return@filter false
            val m = memberByUid[s.uid]
            m == null || (m.active && !m.role.equals("pending", ignoreCase = true))
        }
        return activeSessions
            .groupBy { it.uid }
            .entries
            .mapNotNull { (uid, list) ->
                if (uid.isBlank() || list.isEmpty()) return@mapNotNull null
                val m = memberByUid[uid]
                val latest = list.maxByOrNull { resolveSessionLastSeenMs(it) } ?: list.first()
                val seenMs = resolveSessionLastSeenMs(latest)
                val platforms = list.map { it.platform.trim().lowercase(Locale.US).ifBlank { "web" } }
                    .distinct()
                    .sortedBy {
                        when (it) {
                            "desktop" -> 0
                            "web" -> 1
                            "android" -> 2
                            else -> 3
                        }
                    }
                OnlineUserPresenceSummary(
                    uid = uid,
                    displayName = m?.displayName?.ifBlank { null }
                        ?: latest.displayName.ifBlank { m?.email?.substringBefore("@") ?: "GVPL Staff" },
                    role = m?.role?.ifBlank { null } ?: latest.role.ifBlank { "staff" },
                    platforms = platforms,
                    sessionCount = list.size,
                    lastSeenMs = seenMs,
                    lastSeenText = formatLastSeenTime(seenMs)
                )
            }
            .sortedBy { it.displayName.lowercase(Locale.US) }
    }

    fun isPresenceSessionRevoked(session: PresenceSessionRecord): Boolean =
        session.status.equals("revoked", ignoreCase = true)

    fun listActiveDeviceSessions(
        sessions: List<PresenceSessionRecord>,
        currentSessionDocId: String,
        currentSessionId: String,
        nowMs: Long = System.currentTimeMillis(),
        ttlMs: Long = STALE_SESSION_TTL_MS
    ): List<ActiveDeviceSessionItem> {
        return sessions
            .filter { it.uid.isNotBlank() && it.sessionId.isNotBlank() }
            .map { s ->
                val seenMs = resolveSessionLastSeenMs(s)
                val docId = s.id.ifBlank { buildPresenceDocId(s.uid, s.deviceId, s.sessionId) }
                val isCurrent = docId == currentSessionDocId || (currentSessionId.isNotBlank() && s.sessionId == currentSessionId)
                val revoked = isPresenceSessionRevoked(s)
                val online = !revoked && isPresenceSessionOnline(s, nowMs, ttlMs)
                ActiveDeviceSessionItem(
                    docId = docId,
                    uid = s.uid,
                    sessionId = s.sessionId,
                    deviceId = s.deviceId,
                    platform = s.platform.trim().lowercase(Locale.US).ifBlank { "android" },
                    status = if (revoked) "revoked" else if (online) "online" else "offline",
                    displayName = s.displayName.ifBlank { "GVPL Staff" },
                    role = s.role.ifBlank { "staff" },
                    appVersion = s.appVersion,
                    lastSeenMs = seenMs,
                    lastSeenText = formatLastSeenTime(seenMs).ifBlank { "-" },
                    isCurrentDevice = isCurrent,
                    isOnlineNow = online,
                    isRevoked = revoked
                )
            }
            .filter { !it.isRevoked && (it.isOnlineNow || it.isCurrentDevice || (nowMs - it.lastSeenMs) <= 24L * 60L * 60L * 1000L) }
            .sortedWith(
                compareByDescending<ActiveDeviceSessionItem> { it.isCurrentDevice }
                    .thenByDescending { it.isOnlineNow }
                    .thenByDescending { it.lastSeenMs }
            )
    }
}
