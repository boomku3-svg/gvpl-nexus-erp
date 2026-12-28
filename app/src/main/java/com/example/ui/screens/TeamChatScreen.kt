package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AdminDmPairThread
import com.example.data.TeamChatEngine
import com.example.data.TeamMessageRecord
import com.example.data.WorkspaceMember
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GvplCard
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ErpViewModel

@Composable
fun TeamChatScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val members by viewModel.members.collectAsStateWithLifecycle()
    val onlineUsers by viewModel.onlineUsers.collectAsStateWithLifecycle()
    val messages by viewModel.teamMessages.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val unreadByThread by viewModel.unreadByThread.collectAsStateWithLifecycle()
    val syncErrors by viewModel.syncErrorDetails.collectAsStateWithLifecycle()
    val isSending by viewModel.chatSending.collectAsStateWithLifecycle()
    val sendError by viewModel.chatSendError.collectAsStateWithLifecycle()

    val myUid = session.member?.uid.orEmpty()
    val isAdmin = session.isAdmin
    val chatSyncError = syncErrors["team_messages"]

    val onlineByUid = remember(onlineUsers) { onlineUsers.associateBy { it.uid } }
    val activeMembers = remember(members, onlineByUid) {
        members.filter { it.active && it.role != "pending" }
            .sortedWith(
                compareByDescending<WorkspaceMember> { it.uid in onlineByUid }
                    .thenBy { it.displayName.lowercase() }
            )
    }
    val onlineCount = onlineUsers.size
    val otherStaffDms = remember(messages, myUid, isAdmin) {
        TeamChatEngine.listOtherStaffDmThreads(messages, myUid, isAdmin)
    }

    var selectedChannel by remember { mutableStateOf(TeamChatEngine.CHANNEL_GENERAL) }
    var directTarget by remember { mutableStateOf<WorkspaceMember?>(null) }
    var oversightPair by remember { mutableStateOf<AdminDmPairThread?>(null) }
    var draftText by remember { mutableStateOf("") }
    var urgentPriority by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var urgentOnly by remember { mutableStateOf(false) }
    var showTemplates by remember { mutableStateOf(false) }

    val activeThreadKey = remember(selectedChannel, directTarget?.uid, oversightPair?.pairKey) {
        when {
            oversightPair != null -> oversightPair!!.pairKey
            directTarget != null -> TeamChatEngine.threadKeyFor(TeamChatEngine.CHANNEL_DIRECT, directTarget!!.uid)
            else -> selectedChannel
        }
    }

    val filteredMessages = remember(messages, selectedChannel, directTarget?.uid, oversightPair, myUid, isAdmin, searchQuery, urgentOnly) {
        TeamChatEngine.filterThreadMessages(
            messages = messages,
            selectedChannel = selectedChannel,
            dmTargetUid = directTarget?.uid,
            oversightPair = oversightPair,
            myUid = myUid,
            isAdmin = isAdmin,
            searchQuery = searchQuery,
            urgentOnly = urgentOnly
        )
    }

    val hasActiveFilter = searchQuery.isNotBlank() || urgentOnly
    val isOversightMode = oversightPair != null && isAdmin

    LaunchedEffect(activeThreadKey, filteredMessages.size) {
        if (!activeThreadKey.startsWith("DM_PAIR:")) {
            viewModel.markChatThreadRead(activeThreadKey)
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(filteredMessages.size, activeThreadKey) {
        if (filteredMessages.isNotEmpty()) {
            listState.animateScrollToItem(filteredMessages.lastIndex)
        }
    }

    fun sendTextNow(textToSend: String, priority: String, clearDraftOnSuccess: Boolean) {
        val targetChannel = if (directTarget != null) TeamChatEngine.CHANNEL_DIRECT else selectedChannel
        val targetUid = directTarget?.uid ?: "ALL"
        val targetName = directTarget?.displayName?.ifBlank { directTarget?.email.orEmpty() } ?: "All Staff"
        viewModel.sendTeamMessage(
            channel = targetChannel,
            recipientUid = targetUid,
            recipientName = targetName,
            messageText = textToSend,
            priority = priority
        ) { result ->
            if (result.isSuccess && clearDraftOnSuccess) {
                draftText = ""
                urgentPriority = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground)
            .imePadding()
    ) {
        // Presence Strip + Channels + Admin DM Oversight
        Surface(color = t.cardSurface, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "GVPL Online Staff & Direct Messaging",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = t.textPrimary
                        )
                        Text(
                            text = "Private 1-to-1 DMs visible only to sender, receiver & Admin",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textSecondary
                        )
                    }
                    StatusBadge(
                        label = "$onlineCount ONLINE",
                        tone = if (onlineCount > 0) BadgeTone.SUCCESS else BadgeTone.NEUTRAL
                    )
                }

                // Online & Approved Staff Horizontal Pills (48.dp touch target)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    activeMembers.forEach { member ->
                        val isMe = member.uid == myUid
                        val livePresence = onlineByUid[member.uid]
                        val isMemberOnline = livePresence != null
                        val isSelectedDm = oversightPair == null && directTarget?.uid == member.uid
                        val unread = if (isMe) 0 else (unreadByThread["DM:${member.uid}"] ?: 0)
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(enabled = !isMe) {
                                    if (!isMe) {
                                        oversightPair = null
                                        directTarget = if (isSelectedDm) null else member
                                        viewModel.clearChatSendError()
                                        if (!isSelectedDm) {
                                            viewModel.markChatThreadRead("DM:${member.uid}")
                                        }
                                    }
                                }
                                .testTag("chat_member_${member.uid}"),
                            shape = RoundedCornerShape(24.dp),
                            color = if (isSelectedDm) t.accentPrimary else t.headerSurface,
                            border = BorderStroke(
                                1.dp,
                                when {
                                    isSelectedDm -> t.accentPrimary
                                    unread > 0 -> t.successInk
                                    isMemberOnline -> t.successInk.copy(alpha = 0.5f)
                                    else -> t.border
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (isMemberOnline) t.successInk else t.textMeta)
                                )
                                Text(
                                    text = buildString {
                                        append(member.displayName.ifBlank { member.email.substringBefore("@") })
                                        if (isMe) append(" (You)")
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                    color = if (isSelectedDm) Color.White else t.textPrimary,
                                    maxLines = 1
                                )
                                if (livePresence != null) {
                                    livePresence.platforms.forEach { plat ->
                                        val platIcon = when (plat) {
                                            "desktop" -> GvplIcons.DesktopPc
                                            "web" -> GvplIcons.GlobeWorld
                                            else -> GvplIcons.MobilePhone
                                        }
                                        Icon(
                                            imageVector = platIcon,
                                            contentDescription = "${com.example.data.PresenceEngine.formatPlatformBadgeLabel(plat)} online",
                                            tint = if (isSelectedDm) Color.White else t.successInk,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                                if (unread > 0 && !isSelectedDm) {
                                    UnreadPillBadge(count = unread, bgColor = t.successInk)
                                } else if (!isMemberOnline && member.lastSeenText.isNotBlank()) {
                                    Text(
                                        text = member.lastSeenText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSelectedDm) Color.White.copy(alpha = 0.8f) else t.textMeta
                                    )
                                }
                            }
                        }
                    }
                }

                // Group Channel Chips with Unread Badges (48.dp touch target)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TeamChatEngine.PLANT_CHANNELS.forEach { ch ->
                        val selected = directTarget == null && oversightPair == null && selectedChannel == ch.code
                        val unread = unreadByThread[ch.code] ?: 0
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable {
                                    directTarget = null
                                    oversightPair = null
                                    selectedChannel = ch.code
                                    viewModel.clearChatSendError()
                                    viewModel.markChatThreadRead(ch.code)
                                }
                                .testTag("chat_channel_${ch.code.lowercase()}"),
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) t.accentContainer else Color.Transparent,
                            border = BorderStroke(1.dp, if (selected) t.accentBorder else if (unread > 0) t.successInk.copy(alpha = 0.6f) else t.border)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "# ${ch.label}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) t.accentPrimary else t.textSecondary
                                )
                                if (unread > 0 && !selected) {
                                    UnreadPillBadge(count = unread, bgColor = t.successInk)
                                }
                            }
                        }
                    }
                }

                // Admin-only Oversight: Other Staff DMs
                if (isAdmin && otherStaffDms.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = GvplIcons.ShieldLock,
                                contentDescription = "Admin DM Oversight",
                                tint = t.warningInk,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Staff DMs:",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = t.warningInk
                            )
                        }
                        otherStaffDms.forEach { pair ->
                            val selected = oversightPair?.pairKey == pair.pairKey
                            Surface(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        directTarget = null
                                        oversightPair = if (selected) null else pair
                                        viewModel.clearChatSendError()
                                    }
                                    .testTag("chat_admin_dm_${pair.pairKey}"),
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) t.warningBg else t.headerSurface,
                                border = BorderStroke(1.dp, if (selected) t.warningInk else t.border)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${pair.nameA} ↔ ${pair.nameB}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (selected) t.warningInk else t.textPrimary,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "(${pair.messageCount})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = t.textMeta
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = t.border)

        // Active Conversation Header Banner
        Surface(
            color = when {
                isOversightMode -> t.warningBg
                directTarget != null -> t.accentContainer
                else -> t.headerSurface
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val activeSpec = TeamChatEngine.PLANT_CHANNELS.firstOrNull { it.code == selectedChannel }
                    ?: TeamChatEngine.PLANT_CHANNELS.first()
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isOversightMode -> "Admin Oversight: ${oversightPair!!.nameA} & ${oversightPair!!.nameB}"
                            directTarget != null -> "Direct Chat — ${directTarget!!.displayName.ifBlank { directTarget!!.email }}"
                            else -> "# ${activeSpec.label}"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = when {
                            isOversightMode -> t.warningInk
                            directTarget != null -> t.accentPrimary
                            else -> t.textPrimary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            isOversightMode -> "Read-only private staff DM oversight • ${filteredMessages.size} msg(s)"
                            directTarget != null -> {
                                val dmLive = onlineByUid[directTarget!!.uid]
                                val st = if (dmLive != null) {
                                    val plats = dmLive.platforms.joinToString(" + ") {
                                        com.example.data.PresenceEngine.formatPlatformBadgeLabel(it)
                                    }
                                    "Online ($plats)"
                                } else {
                                    "Last seen ${directTarget!!.lastSeenText.ifBlank { "recently" }}"
                                }
                                "${directTarget!!.role.uppercase()} • $st • ${filteredMessages.size} msg(s)"
                            }
                            else -> "${activeSpec.subtitle} • ${filteredMessages.size} msg(s)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (directTarget != null || isOversightMode) {
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable {
                                directTarget = null
                                oversightPair = null
                                viewModel.clearChatSendError()
                            }
                            .testTag("chat_exit_dm_btn"),
                        shape = RoundedCornerShape(6.dp),
                        color = t.cardSurface,
                        border = BorderStroke(1.dp, t.border)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Back",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = t.accentPrimary
                            )
                        }
                    }
                }
            }
        }

        // Message Search & Urgent-Only Filter Toolbar
        Surface(color = t.cardSurface, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search messages or sender...", color = t.textMeta, style = MaterialTheme.typography.bodySmall) },
                    leadingIcon = {
                        Icon(
                            imageVector = GvplIcons.Search,
                            contentDescription = "Search messages",
                            tint = t.textMeta,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.testTag("chat_search_clear_btn")
                            ) {
                                Icon(
                                    imageVector = GvplIcons.CloseX,
                                    contentDescription = "Clear search",
                                    tint = t.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = t.textPrimary),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = t.accentPrimary,
                        unfocusedBorderColor = t.border,
                        focusedTextColor = t.textPrimary,
                        unfocusedTextColor = t.textPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_search_input")
                )
                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable { urgentOnly = !urgentOnly }
                        .testTag("chat_urgent_filter_btn"),
                    shape = RoundedCornerShape(8.dp),
                    color = if (urgentOnly) t.dangerBg else t.headerSurface,
                    border = BorderStroke(1.dp, if (urgentOnly) t.dangerInk else t.border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = GvplIcons.AlertTriangle,
                            contentDescription = "Filter urgent messages",
                            tint = if (urgentOnly) t.dangerInk else t.textSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Urgent",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (urgentOnly) t.dangerInk else t.textSecondary
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = t.border)

        // Chat Sync Error Banner
        if (!chatSyncError.isNullOrBlank()) {
            Surface(color = t.dangerBg, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Chat sync error: $chatSyncError",
                        style = MaterialTheme.typography.labelSmall,
                        color = t.dangerInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.size(8.dp))
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { viewModel.forceCloudResync() }
                            .testTag("chat_resync_btn"),
                        shape = RoundedCornerShape(6.dp),
                        color = t.dangerInk
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = GvplIcons.RefreshSync,
                                contentDescription = "Re-sync chat",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Re-Sync",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = t.dangerInk.copy(alpha = 0.35f))
        }

        // Live Messages List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filteredMessages.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = when {
                            hasActiveFilter -> "No Matching Messages"
                            isOversightMode -> "No Messages in Thread"
                            directTarget != null -> "Start Direct Conversation"
                            else -> "No Messages Yet"
                        },
                        subtitle = when {
                            hasActiveFilter -> "No messages match your search or Urgent filter. Clear filters to view all messages."
                            directTarget != null -> "Send a private message to ${directTarget!!.displayName}. Only you, ${directTarget!!.displayName}, and Admin can see it."
                            else -> "Send updates to all online GVPL staff on this channel or pick a quick template below."
                        },
                        actionLabel = if (hasActiveFilter) "Reset Filters" else null,
                        onAction = if (hasActiveFilter) {
                            {
                                searchQuery = ""
                                urgentOnly = false
                            }
                        } else null
                    )
                }
                if (!hasActiveFilter && !isOversightMode) {
                    item {
                        QuickTemplatesRow(
                            enabled = !isSending,
                            onSelect = { tpl -> sendTextNow(tpl, "NORMAL", clearDraftOnSuccess = false) }
                        )
                    }
                }
            } else {
                items(
                    filteredMessages,
                    key = { it.id.ifBlank { "${it.senderUid}_${it.sentTimeText}_${it.messageText.hashCode()}" } }
                ) { msg ->
                    val isMine = msg.senderUid == myUid
                    val canDelete = isMine || isAdmin
                    TeamMessageBubble(
                        message = msg,
                        isMine = isMine,
                        canDelete = canDelete,
                        showRecipient = isOversightMode,
                        onDelete = { viewModel.deleteTeamMessage(msg) }
                    )
                }
            }
        }

        // Composer Footer (Hidden in Admin Oversight Read-Only Mode)
        if (!isOversightMode) {
            HorizontalDivider(color = t.border)
            Surface(color = t.cardSurface, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!sendError.isNullOrBlank()) {
                        Surface(
                            color = t.dangerBg,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, t.dangerInk.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = sendError!!,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.dangerInk,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { viewModel.clearChatSendError() },
                                    modifier = Modifier.testTag("chat_dismiss_error_btn")
                                ) {
                                    Icon(
                                        imageVector = GvplIcons.CloseX,
                                        contentDescription = "Dismiss send error",
                                        tint = t.dangerInk,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (showTemplates) {
                        QuickTemplatesRow(
                            enabled = !isSending,
                            onSelect = { tpl ->
                                draftText = tpl
                                showTemplates = false
                                viewModel.clearChatSendError()
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable { urgentPriority = !urgentPriority }
                                    .testTag("chat_urgent_toggle"),
                                shape = RoundedCornerShape(6.dp),
                                color = if (urgentPriority) t.dangerBg else t.headerSurface,
                                border = BorderStroke(1.dp, if (urgentPriority) t.dangerInk else t.border)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = GvplIcons.AlertTriangle,
                                        contentDescription = "Toggle urgent message priority",
                                        tint = if (urgentPriority) t.dangerInk else t.textSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (urgentPriority) "URGENT ON" else "Urgent",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (urgentPriority) t.dangerInk else t.textSecondary
                                    )
                                }
                            }
                            Surface(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable { showTemplates = !showTemplates }
                                    .testTag("chat_templates_toggle"),
                                shape = RoundedCornerShape(6.dp),
                                color = if (showTemplates) t.accentContainer else t.headerSurface,
                                border = BorderStroke(1.dp, if (showTemplates) t.accentBorder else t.border)
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Templates",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (showTemplates) t.accentPrimary else t.textSecondary
                                    )
                                }
                            }
                        }
                        Text(
                            text = if (directTarget != null) "To: ${directTarget!!.displayName}" else "To: #$selectedChannel",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textMeta,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = draftText,
                            onValueChange = {
                                draftText = it
                                if (!sendError.isNullOrBlank()) viewModel.clearChatSendError()
                            },
                            enabled = !isSending,
                            placeholder = {
                                Text(
                                    text = if (directTarget != null) "Message ${directTarget!!.displayName}..." else "Type message for online team...",
                                    color = t.textMeta
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_message_input"),
                            maxLines = 4,
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = t.accentPrimary,
                                unfocusedBorderColor = t.border,
                                focusedTextColor = t.textPrimary,
                                unfocusedTextColor = t.textPrimary
                            )
                        )
                        Button(
                            onClick = {
                                val clean = draftText.trim()
                                if (clean.isNotBlank() && !isSending) {
                                    sendTextNow(clean, if (urgentPriority) "URGENT" else "NORMAL", clearDraftOnSuccess = true)
                                }
                            },
                            enabled = draftText.isNotBlank() && !isSending,
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .testTag("chat_send_btn"),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (urgentPriority) t.dangerInk else t.accentPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp)
                        ) {
                            if (isSending) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = GvplIcons.SendArrow,
                                    contentDescription = "Send message",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickTemplatesRow(
    enabled: Boolean,
    onSelect: (String) -> Unit
) {
    val t = LocalGvplTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TeamChatEngine.QUICK_PLANT_TEMPLATES.forEach { tpl ->
            Surface(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(enabled = enabled) { onSelect(tpl) },
                shape = RoundedCornerShape(16.dp),
                color = t.cardSurface,
                border = BorderStroke(1.dp, t.border)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tpl,
                        style = MaterialTheme.typography.labelSmall,
                        color = t.accentPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun UnreadPillBadge(count: Int, bgColor: Color) {
    Box(
        modifier = Modifier
            .heightIn(min = 18.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bgColor)
            .padding(horizontal = 6.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (count > 99) "99+" else count.toString(),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = Color.White
        )
    }
}

@Composable
private fun TeamMessageBubble(
    message: TeamMessageRecord,
    isMine: Boolean,
    canDelete: Boolean,
    showRecipient: Boolean,
    onDelete: () -> Unit
) {
    val t = LocalGvplTheme.current
    val isUrgent = message.priority.equals("URGENT", ignoreCase = true)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
    ) {
        GvplCard(
            modifier = Modifier.widthIn(max = 320.dp),
            backgroundColor = when {
                isUrgent -> t.dangerBg
                isMine -> t.accentContainer
                else -> t.cardSurface
            },
            borderColor = when {
                isUrgent -> t.dangerInk
                isMine -> t.accentBorder
                else -> t.border
            },
            contentPadding = PaddingValues(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    val senderLabel = if (isMine) "You" else message.senderName.ifBlank { message.senderEmail.substringBefore("@") }
                    Text(
                        text = if (showRecipient && message.recipientName.isNotBlank()) "$senderLabel → ${message.recipientName}" else senderLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (isUrgent) t.dangerInk else if (isMine) t.accentPrimary else t.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isUrgent) {
                        StatusBadge(label = "URGENT", tone = BadgeTone.DANGER)
                    } else if (message.senderRole.isNotBlank()) {
                        StatusBadge(label = message.senderRole.uppercase(), tone = BadgeTone.NEUTRAL)
                    }
                }
                if (canDelete) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("chat_delete_msg_${message.id}")
                    ) {
                        Icon(
                            imageVector = GvplIcons.TrashDelete,
                            contentDescription = "Delete message",
                            tint = t.textMeta,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = message.messageText,
                style = MaterialTheme.typography.bodyMedium,
                color = t.textPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = message.sentTimeText,
                style = MaterialTheme.typography.labelSmall,
                color = t.textMeta
            )
        }
    }
}
