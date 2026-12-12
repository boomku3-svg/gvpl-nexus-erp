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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.example.data.TeamMessageRecord
import com.example.data.WorkspaceMember
import com.example.ui.components.BadgeTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GvplCard
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ErpViewModel

private data class ChatChannelSpec(
    val code: String,
    val label: String,
    val subtitle: String
)

private val PLANT_CHANNELS = listOf(
    ChatChannelSpec("GENERAL", "All Staff", "Plant-wide broadcast & announcements"),
    ChatChannelSpec("PRODUCTION", "Production", "PRC progress, CNC, forging & shift handover"),
    ChatChannelSpec("QUALITY", "Quality & NDT", "Hydro testing, API 598 & QC hold coordination"),
    ChatChannelSpec("DISPATCH", "Dispatch", "Packing boxes, LR details & urgent deliveries")
)

@Composable
fun TeamChatScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val members by viewModel.members.collectAsStateWithLifecycle()
    val messages by viewModel.teamMessages.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    val myUid = session.member?.uid.orEmpty()
    val activeMembers = remember(members) {
        members.filter { it.active && it.role != "pending" }
            .sortedWith(compareByDescending<WorkspaceMember> { it.online }.thenBy { it.displayName.lowercase() })
    }
    val onlineCount = remember(activeMembers) { activeMembers.count { it.online } }

    var selectedChannel by remember { mutableStateOf("GENERAL") }
    var directTarget by remember { mutableStateOf<WorkspaceMember?>(null) }
    var draftText by remember { mutableStateOf("") }
    var urgentPriority by remember { mutableStateOf(false) }

    val filteredMessages = remember(messages, selectedChannel, directTarget, myUid) {
        val list = if (directTarget != null) {
            val targetUid = directTarget!!.uid
            messages.filter { msg ->
                msg.channel == "DIRECT" && (
                    (msg.senderUid == myUid && msg.recipientUid == targetUid) ||
                        (msg.senderUid == targetUid && msg.recipientUid == myUid)
                    )
            }
        } else {
            messages.filter { it.channel == selectedChannel }
        }
        list.sortedWith(
            compareBy<TeamMessageRecord> { it.createdAt?.seconds ?: Long.MAX_VALUE }
                .thenBy { it.createdAt?.nanoseconds ?: Int.MAX_VALUE }
                .thenBy { it.sentTimeText }
        )
    }

    val listState = rememberLazyListState()
    LaunchedEffect(filteredMessages.size, selectedChannel, directTarget?.uid) {
        if (filteredMessages.isNotEmpty()) {
            listState.animateScrollToItem(filteredMessages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground)
            .imePadding()
    ) {
        // Online Users Presence Strip
        Surface(
            color = t.cardSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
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
                            text = "Tap any colleague for 1-to-1 direct chat or select a plant channel",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textSecondary
                        )
                    }
                    StatusBadge(
                        label = "$onlineCount ONLINE",
                        tone = if (onlineCount > 0) BadgeTone.SUCCESS else BadgeTone.NEUTRAL
                    )
                }

                // Online & Approved Staff Horizontal Pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    activeMembers.forEach { member ->
                        val isMe = member.uid == myUid
                        val isSelectedDm = directTarget?.uid == member.uid
                        Surface(
                            modifier = Modifier
                                .clickable(enabled = !isMe) {
                                    if (!isMe) {
                                        directTarget = if (isSelectedDm) null else member
                                    }
                                }
                                .testTag("chat_member_${member.uid}"),
                            shape = RoundedCornerShape(20.dp),
                            color = if (isSelectedDm) t.accentPrimary else t.headerSurface,
                            border = BorderStroke(
                                1.dp,
                                if (isSelectedDm) t.accentPrimary else if (member.online) t.successInk.copy(alpha = 0.5f) else t.border
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (member.online) Color(0xFF16A34A) else t.textMeta)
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
                                if (!member.online && member.lastSeenText.isNotBlank()) {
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

                // Group Channel Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PLANT_CHANNELS.forEach { ch ->
                        val selected = directTarget == null && selectedChannel == ch.code
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .clickable {
                                    directTarget = null
                                    selectedChannel = ch.code
                                }
                                .testTag("chat_channel_${ch.code.lowercase()}"),
                            shape = RoundedCornerShape(6.dp),
                            color = if (selected) t.accentContainer else Color.Transparent,
                            border = BorderStroke(1.dp, if (selected) t.accentBorder else t.border)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "# ${ch.label}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) t.accentPrimary else t.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = t.border)

        // Active Conversation Header Banner
        Surface(
            color = if (directTarget != null) t.accentContainer else t.headerSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val activeSpec = PLANT_CHANNELS.firstOrNull { it.code == selectedChannel } ?: PLANT_CHANNELS.first()
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (directTarget != null) {
                            "Direct Chat with ${directTarget!!.displayName.ifBlank { directTarget!!.email }}"
                        } else {
                            "# ${activeSpec.label}"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = if (directTarget != null) t.accentPrimary else t.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (directTarget != null) {
                            val st = if (directTarget!!.online) "Online now" else "Last seen ${directTarget!!.lastSeenText.ifBlank { "recently" }}"
                            "${directTarget!!.role.uppercase()} • $st"
                        } else {
                            activeSpec.subtitle
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (directTarget != null) {
                    Surface(
                        modifier = Modifier
                            .clickable { directTarget = null }
                            .testTag("chat_exit_dm_btn"),
                        shape = RoundedCornerShape(6.dp),
                        color = t.cardSurface,
                        border = BorderStroke(1.dp, t.border)
                    ) {
                        Text(
                            text = "Back to Channels",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = t.accentPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = t.border)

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
                        title = if (directTarget != null) "Start Direct Conversation" else "No Messages Yet",
                        subtitle = if (directTarget != null) {
                            "Send a real-time message to ${directTarget!!.displayName}. Messages sync instantly across phones."
                        } else {
                            "Send updates to all online GVPL staff on this channel. Use quick templates below or type your own message."
                        }
                    )
                }
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val quickTemplates = listOf(
                            "Shift started - all machines running",
                            "Please check PRC status update",
                            "QC hydro test ready for inspection",
                            "Dispatch vehicle arrived at gate"
                        )
                        quickTemplates.forEach { tpl ->
                            Surface(
                                modifier = Modifier.clickable {
                                    viewModel.sendTeamMessage(
                                        channel = if (directTarget != null) "DIRECT" else selectedChannel,
                                        recipientUid = directTarget?.uid ?: "ALL",
                                        recipientName = directTarget?.displayName ?: "All Staff",
                                        messageText = tpl,
                                        priority = "NORMAL"
                                    )
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = t.cardSurface,
                                border = BorderStroke(1.dp, t.border)
                            ) {
                                Text(
                                    text = tpl,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.accentPrimary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                items(filteredMessages, key = { it.id.ifBlank { "${it.senderUid}_${it.sentTimeText}_${it.messageText.hashCode()}" } }) { msg ->
                    val isMine = msg.senderUid == myUid
                    val canDelete = isMine || session.isAdmin
                    TeamMessageBubble(
                        message = msg,
                        isMine = isMine,
                        canDelete = canDelete,
                        onDelete = { viewModel.deleteTeamMessage(msg) }
                    )
                }
            }
        }

        // Message Composer Footer
        HorizontalDivider(color = t.border)
        Surface(
            color = t.cardSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier
                            .clickable { urgentPriority = !urgentPriority }
                            .testTag("chat_urgent_toggle"),
                        shape = RoundedCornerShape(6.dp),
                        color = if (urgentPriority) t.dangerBg else t.headerSurface,
                        border = BorderStroke(1.dp, if (urgentPriority) t.dangerInk else t.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = GvplIcons.AlertTriangle,
                                contentDescription = null,
                                tint = if (urgentPriority) t.dangerInk else t.textSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (urgentPriority) "URGENT ALERT ON" else "Mark Urgent",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (urgentPriority) t.dangerInk else t.textSecondary
                            )
                        }
                    }
                    Text(
                        text = if (directTarget != null) "To: ${directTarget!!.displayName}" else "To: #$selectedChannel",
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textMeta
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it },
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
                            if (clean.isNotBlank()) {
                                viewModel.sendTeamMessage(
                                    channel = if (directTarget != null) "DIRECT" else selectedChannel,
                                    recipientUid = directTarget?.uid ?: "ALL",
                                    recipientName = directTarget?.displayName ?: "All Staff",
                                    messageText = clean,
                                    priority = if (urgentPriority) "URGENT" else "NORMAL"
                                )
                                draftText = ""
                                urgentPriority = false
                            }
                        },
                        enabled = draftText.isNotBlank(),
                        modifier = Modifier
                            .heightIn(min = 52.dp)
                            .testTag("chat_send_btn"),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (urgentPriority) t.dangerInk else t.accentPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp)
                    ) {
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

@Composable
private fun TeamMessageBubble(
    message: TeamMessageRecord,
    isMine: Boolean,
    canDelete: Boolean,
    onDelete: () -> Unit
) {
    val t = LocalGvplTheme.current
    val isUrgent = message.priority == "URGENT"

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
                    Text(
                        text = if (isMine) "You" else message.senderName.ifBlank { message.senderEmail.substringBefore("@") },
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
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = GvplIcons.TrashDelete,
                            contentDescription = "Delete message",
                            tint = t.textMeta,
                            modifier = Modifier.size(14.dp)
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
