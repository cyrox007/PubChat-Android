package ru.pubchat.app.core.realtime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import ru.pubchat.app.core.DraftMemory
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingMessengerSendTest {
    @Test
    fun onlyMatchingServerEchoCanConfirmSend() {
        val pending = PendingMessengerSend("request-1", "peer-1", "Привет")
        assertTrue(pending.matchesEcho("request-1", "peer-1"))
        assertFalse(pending.matchesEcho("request-2", "peer-1"))
        assertFalse(pending.matchesEcho("request-1", "peer-2"))
    }

    @Test
    fun draftIsOnlyClearedIfUserHasNotEditedIt() {
        val pending = PendingMessengerSend("request-1", "peer-1", "Привет")
        assertTrue(pending.shouldClearDraft("  Привет  "))
        assertFalse(pending.shouldClearDraft("Привет, ещё текст"))
    }
    @Test
    fun encryptedRetryKeepsOriginalFrontIdOnlyForIdenticalDraftAndPeer() {
        val pending = PendingMessengerSend("fixed-front-id", "peer-1", "Привет", encrypted = true)
        assertTrue(pending.canRetryEncrypted("peer-1", "  Привет  "))
        assertFalse(pending.canRetryEncrypted("peer-2", "Привет"))
        assertFalse(pending.canRetryEncrypted("peer-1", "Новый текст"))
        assertFalse(PendingMessengerSend("plain", "peer-1", "Привет")
            .canRetryEncrypted("peer-1", "Привет"))
        assertTrue(pending.matchesEcho("fixed-front-id", "peer-1"))
    }
    @Test fun peerSwitchAndLateAcknowledgementClearOnlyExactSentRevision() {
        val drafts = DraftMemory()
        val book = PendingMessengerBook()
        drafts.write("a", "Первый")
        val a = PendingMessengerSend("front-a", "a", "Первый", draftSnapshot = drafts.snapshot("a"))
        assertTrue(book.begin(a))
        drafts.write("b", "Второй")
        val b = PendingMessengerSend("front-b", "b", "Второй", draftSnapshot = drafts.snapshot("b"))
        assertTrue(book.begin(b))
        assertFalse(book.begin(a.copy(frontId = "new-id")))
        assertTrue(book.confirm("front-a", "a", drafts))
        assertEquals("", drafts.read("a"))
        assertEquals("Второй", drafts.read("b"))
        assertEquals("front-b", book.get("b")?.frontId)
        assertNull(book.get("a"))
        drafts.write("b", "Правка")
        drafts.write("b", "Второй")
        assertTrue(book.confirm("front-b", "b", drafts))
        assertEquals("Второй", drafts.read("b"))
    }

    @Test fun disconnectAndDuplicateRetainOriginalIdForExplicitRetry() {
        val book = PendingMessengerBook()
        val pending = PendingMessengerSend("fixed", "peer", "Текст")
        assertTrue(book.begin(pending))
        book.disconnectPlain()
        assertFalse(requireNotNull(book.get("peer")).sending)
        val previousAttempt = requireNotNull(book.get("peer")).attempt
        assertTrue(book.begin(requireNotNull(book.get("peer"))))
        assertFalse(book.uncertain("fixed", previousAttempt))
        assertTrue(requireNotNull(book.get("peer")).sending)
        book.uncertain("fixed")
        assertEquals("fixed", book.get("peer")?.frontId)
        assertFalse(book.begin(pending.copy(frontId = "new")))
        assertFalse(book.confirm("new", "peer", DraftMemory()))
    }
}
