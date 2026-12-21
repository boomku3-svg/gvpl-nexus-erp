package com.example.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ChatChannelSpec(
    val code: String,
    val label: String,
    val subtitle: String
)

data class NormalizedTeamMessage(
    val channel: String,
    val recipientUid: String,
    val recipientName: String,
    val messageText: String,
    val priority: String
)

data class AdminDmPairThread(
    val pairKey: String,
    val uidA: String,
    val nameA: String,
    val uidB: String,
    val nameB: String,
    val messageCount: Int,
    val urgentCount: Int,
    val lastMessageText: String,
    val lastSentTimeText: String,
    val lastMillis: Long
)

object TeamChatEngine {
    const val CHANNEL_GENERAL = "GENERAL"
    const val CHANNEL_PRODUCTION = "PRODUCTION"
    const val CHANNEL_QUALITY = "QUALITY"
    const val CHANNEL_DISPATCH = "DISPATCH"
    const val CHANNEL_DIRECT = "DIRECT"

    val GROUP_CHANNEL_CODES: List<String> = listOf(
        CHANNEL_GENERAL,
        CHANNEL_PRODUCTION,
        CHANNEL_QUALITY,
        CHANNEL_DISPATCH
    )

    val PLANT_CHANNELS: List<ChatChannelSpec> = listOf(
        ChatChannelSpec(CHANNEL_GENERAL, "All Staff", "Plant-wide broadcast & announcements"),
        ChatChannelSpec(CHANNEL_PRODUCTION, "Production", "PRC progress, CNC, forging & shift handover"),
        ChatChannelSpec(CHANNEL_QUALITY, "Quality & NDT", "Hydro testing, API 598 & QC hold coordination"),
        ChatChannelSpec(CHANNEL_DISPATCH, "Dispatch", "Packing boxes, LR details & urgent deliveries")
    )

    val QUICK_PLANT_TEMPLATES: List<String> = listOf(
        "Shift started - all machines running",
        "Please check PRC status update",
        "QC hydro test ready for inspection",
        "Dispatch vehicle arrived at gate"
    )

    fun formatChatTimestamp(millis: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("dd-MM HH:mm", Locale.US)
        return sdf.format(Date(millis))
    }

    fun messageMillis(msg: TeamMessageRecord): Long {
        val ts = msg.createdAt ?: return 0L
        return ts.seconds * 1000L + (ts.nanoseconds / 1_000_000L)
    }

    fun threadKeyFor(channel: String, dmTargetUid: String? = null): String {
        val ch = channel.trim().uppercase(Locale.US)
        return if (ch == CHANNEL_DIRECT && !dmTargetUid.isNullOrBlank()) {
            "DM:${dmTargetUid.trim()}"
        } else {
            ch
        }
    }

    fun dmPairKey(uidA: String, uidB: String): String {
        val a = uidA.trim()
        val b = uidB.trim()
        return if (a <= b) "DM_PAIR:${a}__${b}" else "DM_PAIR:${b}__${a}"
    }

    fun normalizeOutgoingMessage(
        channel: String,
        recipientUid: String,
        recipientName: String,
        messageText: String,
        priority: String,
        senderUid: String
    ): Result<NormalizedTeamMessage> {
        val cleanChannel = channel.trim().uppercase(Locale.US)
        val validChannels = GROUP_CHANNEL_CODES + CHANNEL_DIRECT
        if (cleanChannel !in validChannels) {
            return Result.failure(IllegalArgumentException("Invalid chat channel: $channel"))
        }
        val cleanText = messageText.trim().take(1950)
        if (cleanText.isBlank()) {
            return Result.failure(IllegalArgumentException("Message cannot be empty."))
        }
        val cleanPriority = if (priority.trim().uppercase(Locale.US) == "URGENT") "URGENT" else "NORMAL"
        return if (cleanChannel == CHANNEL_DIRECT) {
            val cleanRecipient = recipientUid.trim().take(128)
            if (cleanRecipient.isBlank() || cleanRecipient.equals("ALL", ignoreCase = true)) {
                return Result.failure(IllegalArgumentException("Select a colleague before sending a direct message."))
            }
            if (senderUid.isNotBlank() && cleanRecipient == senderUid.trim()) {
                return Result.failure(IllegalArgumentException("You cannot send a direct message to yourself."))
            }
            val cleanName = recipientName.trim().ifBlank { "Colleague" }.take(120)
            Result.success(
                NormalizedTeamMessage(
                    channel = CHANNEL_DIRECT,
                    recipientUid = cleanRecipient,
                    recipientName = cleanName,
                    messageText = cleanText,
                    priority = cleanPriority
                )
            )
        } else {
            Result.success(
                NormalizedTeamMessage(
                    channel = cleanChannel,
                    recipientUid = "ALL",
                    recipientName = "All Staff",
                    messageText = cleanText,
                    priority = cleanPriority
                )
            )
        }
    }

    fun canViewMessage(msg: TeamMessageRecord, myUid: String, isAdmin: Boolean): Boolean {
        if (isAdmin) return true
        val ch = msg.channel.trim().uppercase(Locale.US)
        if (ch in GROUP_CHANNEL_CODES) return true
        if (ch == CHANNEL_DIRECT) {
            val uid = myUid.trim()
            return uid.isNotBlank() && (msg.senderUid == uid || msg.recipientUid == uid)
        }
        return false
    }

    fun sortMessages(messages: List<TeamMessageRecord>): List<TeamMessageRecord> {
        return messages.sortedWith(
            compareBy<TeamMessageRecord> { msg ->
                val ms = messageMillis(msg)
                if (ms > 0L) ms else Long.MAX_VALUE
            }
                .thenBy { it.sentTimeText }
                .thenBy { it.id }
        )
    }

    fun filterThreadMessages(
        messages: List<TeamMessageRecord>,
        selectedChannel: String,
        dmTargetUid: String?,
        oversightPair: AdminDmPairThread?,
        myUid: String,
        isAdmin: Boolean,
        searchQuery: String = "",
        urgentOnly: Boolean = false
    ): List<TeamMessageRecord> {
        val needle = searchQuery.trim().lowercase(Locale.US)
        val ch = selectedChannel.trim().uppercase(Locale.US)
        val filtered = messages.filter { msg ->
            if (!canViewMessage(msg, myUid, isAdmin)) return@filter false
            val matchesThread = when {
                oversightPair != null && isAdmin -> {
                    msg.channel == CHANNEL_DIRECT &&
                        ((msg.senderUid == oversightPair.uidA && msg.recipientUid == oversightPair.uidB) ||
                            (msg.senderUid == oversightPair.uidB && msg.recipientUid == oversightPair.uidA))
                }
                !dmTargetUid.isNullOrBlank() -> {
                    msg.channel == CHANNEL_DIRECT &&
                        ((msg.senderUid == myUid && msg.recipientUid == dmTargetUid) ||
                            (msg.senderUid == dmTargetUid && msg.recipientUid == myUid))
                }
                else -> msg.channel == ch
            }
            if (!matchesThread) return@filter false
            if (urgentOnly && !msg.priority.equals("URGENT", ignoreCase = true)) return@filter false
            if (needle.isNotEmpty()) {
                val hay = buildString {
                    append(msg.messageText).append(' ')
                    append(msg.senderName).append(' ')
                    append(msg.senderEmail).append(' ')
                    append(msg.recipientName).append(' ')
                    append(msg.sentTimeText)
                }.lowercase(Locale.US)
                if (!hay.contains(needle)) return@filter false
            }
            true
        }
        return sortMessages(filtered)
    }

    fun listOtherStaffDmThreads(
        messages: List<TeamMessageRecord>,
        myUid: String,
        isAdmin: Boolean
    ): List<AdminDmPairThread> {
        if (!isAdmin) return emptyList()
        val cleanMyUid = myUid.trim()
        val grouped = linkedMapOf<String, MutableList<TeamMessageRecord>>()
        messages.forEach { msg ->
            if (msg.channel != CHANNEL_DIRECT) return@forEach
            val sUid = msg.senderUid.trim()
            val rUid = msg.recipientUid.trim()
            if (sUid.isBlank() || rUid.isBlank() || rUid.equals("ALL", ignoreCase = true) || sUid == rUid) {
                return@forEach
            }
            if (cleanMyUid.isNotBlank() && (sUid == cleanMyUid || rUid == cleanMyUid)) {
                return@forEach
            }
            val key = dmPairKey(sUid, rUid)
            grouped.getOrPut(key) { mutableListOf() }.add(msg)
        }
        return grouped.map { (pairKey, msgs) ->
            val sorted = sortMessages(msgs)
            val latest = sorted.last()
            val pairUids = listOf(latest.senderUid.trim(), latest.recipientUid.trim()).sorted()
            val uidA = pairUids[0]
            val uidB = pairUids[1]
            fun resolveName(targetUid: String): String {
                val fromSender = sorted.lastOrNull { it.senderUid == targetUid && it.senderName.isNotBlank() }?.senderName
                if (!fromSender.isNullOrBlank()) return fromSender
                val fromRecip = sorted.lastOrNull { it.recipientUid == targetUid && it.recipientName.isNotBlank() }?.recipientName
                if (!fromRecip.isNullOrBlank()) return fromRecip
                return targetUid.take(8)
            }
            AdminDmPairThread(
                pairKey = pairKey,
                uidA = uidA,
                nameA = resolveName(uidA),
                uidB = uidB,
                nameB = resolveName(uidB),
                messageCount = sorted.size,
                urgentCount = sorted.count { it.priority.equals("URGENT", ignoreCase = true) },
                lastMessageText = latest.messageText,
                lastSentTimeText = latest.sentTimeText,
                lastMillis = messageMillis(latest)
            )
        }.sortedWith(
            compareByDescending<AdminDmPairThread> { it.lastMillis }
                .thenByDescending { it.lastSentTimeText }
        )
    }

    fun computeUnreadByThread(
        messages: List<TeamMessageRecord>,
        readMap: Map<String, Long>,
        myUid: String
    ): Map<String, Int> {
        val cleanMyUid = myUid.trim()
        if (cleanMyUid.isBlank()) return emptyMap()
        val counts = linkedMapOf<String, Int>()
        messages.forEach { msg ->
            if (msg.senderUid == cleanMyUid) return@forEach
            val key = when {
                msg.channel == CHANNEL_DIRECT -> {
                    if (msg.recipientUid == cleanMyUid) "DM:${msg.senderUid}" else return@forEach
                }
                msg.channel in GROUP_CHANNEL_CODES -> msg.channel
                else -> return@forEach
            }
            val lastRead = readMap[key] ?: 0L
            val msgTime = messageMillis(msg)
            val isUnread = if (msgTime > 0L) msgTime > lastRead else lastRead == 0L
            if (isUnread) {
                counts[key] = (counts[key] ?: 0) + 1
            }
        }
        return counts
    }

    fun latestMessageMillisForThread(
        messages: List<TeamMessageRecord>,
        threadKey: String,
        myUid: String
    ): Long {
        var latest = 0L
        val cleanMyUid = myUid.trim()
        val dmPeer = if (threadKey.startsWith("DM:")) threadKey.removePrefix("DM:") else null
        messages.forEach { msg ->
            val matches = if (dmPeer != null) {
                msg.channel == CHANNEL_DIRECT &&
                    ((msg.senderUid == cleanMyUid && msg.recipientUid == dmPeer) ||
                        (msg.senderUid == dmPeer && msg.recipientUid == cleanMyUid))
            } else {
                msg.channel == threadKey
            }
            if (matches) {
                val ms = messageMillis(msg)
                if (ms > latest) latest = ms
            }
        }
        return latest
    }
}
