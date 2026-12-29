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
    @Test fun confirmedRejectionCanBeDismissedWithoutClearingNewDraftOrPeer() {
        val drafts = DraftMemory()
        val book = PendingMessengerBook()
        drafts.write("a", "Отказанный")
        val first = PendingMessengerSend("rejected", "a", "Отказанный", draftSnapshot = drafts.snapshot("a"))
        assertTrue(book.begin(first))
        assertTrue(book.fail("rejected", SendFailure("Политика", true), 1))
        assertEquals("Политика", book.get("a")?.rejectionReason)
        drafts.write("a", "Новая редакция")
        drafts.write("b", "Другой диалог")
        assertFalse(book.dismissRejected("b", "rejected"))
        assertTrue(book.dismissRejected("a", "rejected"))
        assertEquals("Новая редакция", drafts.read("a"))
        assertEquals("Другой диалог", drafts.read("b"))
        val next = first.copy(frontId = "new", text = drafts.read("a"), draftSnapshot = drafts.snapshot("a"))
        assertTrue(book.begin(next))
        assertFalse(book.confirm("rejected", "a", drafts))
        assertEquals("Новая редакция", drafts.read("a"))
        assertEquals("new", book.get("a")?.frontId)
    }

    @Test fun laterDenialCannotEraseAnEarlierUnknownDelivery() {
        val drafts = DraftMemory()
        drafts.write("peer", "Текст")
        val book = PendingMessengerBook()
        val pending = PendingMessengerSend("fixed", "peer", "Текст", draftSnapshot = drafts.snapshot("peer"))
        assertTrue(book.begin(pending))
        book.uncertain("fixed", 1)
        assertFalse(book.dismissRejected("peer", "fixed"))
        assertTrue(book.begin(requireNotNull(book.get("peer"))))
        assertTrue(book.fail("fixed", SendFailure("Отказ", true), 2))
        assertNull(book.get("peer")?.rejectionReason)
        assertFalse(book.dismissRejected("peer", "fixed"))
        assertFalse(book.begin(pending.copy(frontId = "other")))
        drafts.write("peer", "Новый")
        assertTrue(book.confirm("fixed", "peer", drafts))
        assertEquals("Новый", drafts.read("peer"))
    }

    @Test fun oldUnversionedRejectionCannotReleaseRetriedSend() {
        val book = PendingMessengerBook()
        val pending = PendingMessengerSend("fixed", "peer", "Текст")
        assertTrue(book.begin(pending))
        assertTrue(book.fail("fixed", SendFailure("Отказ", true), 1))
        assertTrue(book.begin(requireNotNull(book.get("peer"))))
        assertTrue(book.fail("fixed", SendFailure("Поздний кадр отказа", true)))
        assertFalse(book.dismissRejected("peer", "fixed"))
        assertFalse(book.uncertain("fixed", 1))
    }

    @Test fun exactProtocolFailureTypesAndRoomRejectionAreFailClosed() {
        listOf("dm_not_allowed", "conversation_requires_e2ee", "capability_restricted",
            "reply_target_unavailable", "unsupported_content_type").forEach {
            assertTrue(realtimeSendFailure("error", it).definitive)
        }
        listOf("space_message_failed", "message_send_failed", "unknown").forEach {
            assertFalse(realtimeSendFailure("error", it).definitive)
        }
        assertFalse(realtimeSendFailure("duplicate_pending", "dm_not_allowed").definitive)
        val first = RoomPendingSend("id", "space", "Текст", null).begin()
        val refused = requireNotNull(first.fail(realtimeSendFailure("error", "capability_restricted"), 1))
        assertTrue(refused.canDismiss)
        assertEquals("id", refused.frontId)
        val unknown = requireNotNull(first.fail(SendFailure("Неизвестно"), 1))
        assertFalse(unknown.canDismiss)
        val retry = unknown.begin()
        assertNull(retry.fail(SendFailure("Старый callback", true), 1))
        assertFalse(requireNotNull(retry.fail(SendFailure("Отказ", true), 2)).canDismiss)
        assertFalse(requireNotNull(refused.begin().fail(SendFailure("Старый кадр", true))).canDismiss)
    }
    @Test fun ordinaryAttachmentAcknowledgementDoesNotClearTextDraftOrPermitUnknownDiscard() {
        val drafts = DraftMemory()
        drafts.write("peer", "Текстовый черновик")
        val book = PendingMessengerBook()
        val file = PlainMessageAttachment.prepare("owner", "peer", "fixture.pdf", "application/pdf", byteArrayOf(1,2,3))
        val send = PendingMessengerSend("attachment", "peer", "", plainAttachment = file)
        assertTrue(book.stageAttachment(send))
        assertFalse(book.confirm("attachment", "peer", drafts))
        assertTrue(book.begin(requireNotNull(book.get("peer"))))
        assertTrue(book.uncertain("attachment", 1))
        assertFalse(book.discardUnsentOrRejectedAttachment("peer", "attachment"))
        assertFalse(book.begin(PendingMessengerSend("new", "peer", "Другой")))
        assertTrue(book.begin(requireNotNull(book.get("peer"))))
        assertEquals("attachment", book.get("peer")?.frontId)
        assertTrue(book.confirm("attachment", "peer", drafts))
        assertEquals("Текстовый черновик", drafts.read("peer"))
    }
}
