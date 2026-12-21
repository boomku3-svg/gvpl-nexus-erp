package com.example

import com.example.data.TeamChatEngine
import com.example.data.TeamMessageRecord
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamChatEngineTest {

    private fun msg(
        id: String,
        channel: String,
        senderUid: String,
        recipientUid: String = "ALL",
        senderName: String = "Sender $senderUid",
        recipientName: String = "Recip $recipientUid",
        text: String = "Hello $id",
        priority: String = "NORMAL",
        seconds: Long? = 1_700_000_000L,
        sentTimeText: String = "10-05 09:00"
    ) = TeamMessageRecord(
        id = id,
        channel = channel,
        senderUid = senderUid,
        senderName = senderName,
        senderEmail = "$senderUid@gvpl.in",
        recipientUid = recipientUid,
        recipientName = recipientName,
        messageText = text,
        priority = priority,
        sentTimeText = sentTimeText,
        createdAt = seconds?.let { Timestamp(it, 0) }
    )

    @Test
    fun normalizeOutgoingMessage_forcesAllForGroupChannels() {
        val res = TeamChatEngine.normalizeOutgoingMessage(
            channel = "production",
            recipientUid = "",
            recipientName = "",
            messageText = "  Check PRC-101  ",
            priority = "urgent",
            senderUid = "u1"
        )
        assertTrue(res.isSuccess)
        val out = res.getOrThrow()
        assertEquals("PRODUCTION", out.channel)
        assertEquals("ALL", out.recipientUid)
        assertEquals("All Staff", out.recipientName)
        assertEquals("Check PRC-101", out.messageText)
        assertEquals("URGENT", out.priority)
    }

    @Test
    fun normalizeOutgoingMessage_blocksDirectToAllOrSelf() {
        val toAll = TeamChatEngine.normalizeOutgoingMessage("DIRECT", "ALL", "All", "Hi", "NORMAL", "u1")
        assertTrue(toAll.isFailure)

        val toBlank = TeamChatEngine.normalizeOutgoingMessage("DIRECT", " ", " ", "Hi", "NORMAL", "u1")
        assertTrue(toBlank.isFailure)

        val toSelf = TeamChatEngine.normalizeOutgoingMessage("DIRECT", "u1", "Me", "Hi", "NORMAL", "u1")
        assertTrue(toSelf.isFailure)

        val emptyText = TeamChatEngine.normalizeOutgoingMessage("GENERAL", "ALL", "All", "   ", "NORMAL", "u1")
        assertTrue(emptyText.isFailure)
    }

    @Test
    fun dmPrivacy_nonAdminCannotSeeThirdPartyDms_adminCan() {
        val privateDm = msg("m1", "DIRECT", "u1", "u2", text = "Confidential quote")
        val groupMsg = msg("m2", "QUALITY", "u1", "ALL", text = "Hydro test ready")

        assertTrue(TeamChatEngine.canViewMessage(groupMsg, myUid = "u3", isAdmin = false))
        assertFalse(TeamChatEngine.canViewMessage(privateDm, myUid = "u3", isAdmin = false))
        assertTrue(TeamChatEngine.canViewMessage(privateDm, myUid = "u1", isAdmin = false))
        assertTrue(TeamChatEngine.canViewMessage(privateDm, myUid = "u2", isAdmin = false))
        assertTrue(TeamChatEngine.canViewMessage(privateDm, myUid = "admin1", isAdmin = true))
    }

    @Test
    fun listOtherStaffDmThreads_groupsByPairForAdminOnly() {
        val msgs = listOf(
            msg("m1", "DIRECT", "u1", "u2", senderName = "Amit", recipientName = "Ravi", text = "Hi", seconds = 100L),
            msg("m2", "DIRECT", "u2", "u1", senderName = "Ravi", recipientName = "Amit", text = "Urgent valve", priority = "URGENT", seconds = 200L),
            msg("m3", "DIRECT", "admin1", "u1", senderName = "MD", recipientName = "Amit", text = "Mine", seconds = 300L)
        )
        assertTrue(TeamChatEngine.listOtherStaffDmThreads(msgs, "admin1", isAdmin = false).isEmpty())

        val threads = TeamChatEngine.listOtherStaffDmThreads(msgs, "admin1", isAdmin = true)
        assertEquals(1, threads.size)
        val pair = threads.first()
        assertEquals(2, pair.messageCount)
        assertEquals(1, pair.urgentCount)
        assertEquals("Urgent valve", pair.lastMessageText)
    }

    @Test
    fun sortAndFilter_handlesNullTimestampsSearchAndUrgentOnly() {
        val msgs = listOf(
            msg("m_pending", "GENERAL", "u1", text = "Pending hydro alert", priority = "URGENT", seconds = null),
            msg("m_late", "GENERAL", "u2", text = "Shift done", priority = "NORMAL", seconds = 2000L),
            msg("m_early", "GENERAL", "u1", text = "Hydro started", priority = "URGENT", seconds = 1000L),
            msg("m_other", "DISPATCH", "u2", text = "Hydro truck", priority = "URGENT", seconds = 1500L)
        )
        val filtered = TeamChatEngine.filterThreadMessages(
            messages = msgs,
            selectedChannel = "GENERAL",
            dmTargetUid = null,
            oversightPair = null,
            myUid = "u3",
            isAdmin = false,
            searchQuery = "hydro",
            urgentOnly = true
        )
        assertEquals(listOf("m_early", "m_pending"), filtered.map { it.id })
    }

    @Test
    fun computeUnreadByThread_excludesSelfAndReadMessages() {
        val msgs = listOf(
            msg("m1", "GENERAL", "u1", text = "Self", seconds = 100L),
            msg("m2", "GENERAL", "u2", text = "Old read", seconds = 100L),
            msg("m3", "GENERAL", "u2", text = "New unread", seconds = 200L),
            msg("m4", "DIRECT", "u2", "u1", text = "Incoming DM", seconds = 200L),
            msg("m5", "DIRECT", "u3", "u4", text = "Other DM", seconds = 200L),
            msg("m6", "PRODUCTION", "u2", text = "No timestamp unread", seconds = null),
            msg("m7", "QUALITY", "u2", text = "No timestamp already read", seconds = null)
        )
        val readMap = mapOf(
            "GENERAL" to 150_000L,
            "QUALITY" to 150_000L
        )
        val unread = TeamChatEngine.computeUnreadByThread(msgs, readMap, myUid = "u1")
        assertEquals(1, unread["GENERAL"])
        assertEquals(1, unread["DM:u2"])
        assertEquals(1, unread["PRODUCTION"])
        assertEquals(null, unread["QUALITY"])
    }
}
