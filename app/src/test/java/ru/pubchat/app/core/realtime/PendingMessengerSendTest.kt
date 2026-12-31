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

    @Test fun definitiveUploadErrorsReleaseRejectedAttachmentWithoutLosingTextDraft() {
        val errors = mapOf(
            "upload_content_mismatch" to "Содержимое файла не соответствует его типу",
            "upload_type_not_allowed" to "Этот тип файла не поддерживается",
            "upload_too_large" to "Файл превышает допустимый размер",
        )
        for ((code, reason) in errors) {
            val drafts = DraftMemory()
            drafts.write("peer", "Черновик до вложения")
            val book = PendingMessengerBook()
            val attachment = PlainMessageAttachment.prepare(
                "owner", "peer", "fixture.pdf", "application/pdf", byteArrayOf(1, 2, 3)
            )
            val pending = PendingMessengerSend("old-id", "peer", "", plainAttachment = attachment)
            assertTrue(code, book.stageAttachment(pending))
            assertTrue(code, book.begin(requireNotNull(book.get("peer"))))
            val failure = realtimeSendFailure("error", code)
            assertTrue(code, failure.definitive)
            assertEquals(reason, failure.message)
            assertTrue(code, book.fail("old-id", failure))
            assertFalse(requireNotNull(book.get("peer")).sending)
            assertEquals(reason, book.get("peer")?.rejectionReason)
            drafts.write("peer", "Новая редакция")
            assertFalse(book.discardUnsentOrRejectedAttachment("other", "old-id"))
            assertFalse(book.discardUnsentOrRejectedAttachment("peer", "wrong-id"))
            assertTrue(code, book.discardUnsentOrRejectedAttachment("peer", "old-id"))
            assertEquals("Новая редакция", drafts.read("peer"))
            assertNull(book.get("peer"))
            assertTrue(book.begin(PendingMessengerSend("new-id", "peer", drafts.read("peer"),
                draftSnapshot = drafts.snapshot("peer"))))
            assertFalse(book.confirm("old-id", "peer", drafts))
            assertEquals("new-id", book.get("peer")?.frontId)
            assertEquals("Новая редакция", drafts.read("peer"))
            assertTrue(book.confirm("new-id", "peer", drafts))
            assertEquals("", drafts.read("peer"))
        }
    }

    @Test fun uploadRejectionCannotReleaseAnEarlierUncertainAttachmentOrSpaceSend() {
        for (code in listOf("upload_content_mismatch", "upload_type_not_allowed", "upload_too_large")) {
            for (duplicate in listOf("duplicate_pending", "duplicate_ignored")) {
                assertFalse(realtimeSendFailure(duplicate, code).definitive)
            }
            val book = PendingMessengerBook()
            val file = PlainMessageAttachment.prepare("owner", "peer", "fixture.pdf", "application/pdf", byteArrayOf(1))
            val pending = PendingMessengerSend("original", "peer", "", plainAttachment = file)
            assertTrue(book.stageAttachment(pending))
            assertTrue(book.begin(requireNotNull(book.get("peer"))))
            assertTrue(book.uncertain("original", 1))
            assertTrue(book.begin(requireNotNull(book.get("peer"))))
            val failure = realtimeSendFailure("error", code)
            assertTrue(book.fail("original", failure))
            assertFalse(book.discardUnsentOrRejectedAttachment("peer", "original"))
            assertFalse(requireNotNull(book.get("peer")).retryBlocked)
            assertFalse(book.begin(PendingMessengerSend("different", "peer", "Новый")))
            assertEquals("original", book.get("peer")?.frontId)

            val drafts = DraftMemory()
            drafts.write("room", "Черновик")
            val first = RoomPendingSend("room-id", "room", "Черновик", null,
                draftSnapshot = drafts.snapshot("room")).begin()
            val rejected = requireNotNull(first.fail(failure))
            assertTrue(rejected.canDismiss)
            assertEquals("Черновик", drafts.read("room"))
            assertEquals("room-id", rejected.frontId)
            val uncertain = requireNotNull(first.fail(SendFailure("Нет подтверждения"), 1))
            val retry = uncertain.begin()
            assertNull(retry.fail(failure, 1))
            val rejectedRetry = requireNotNull(retry.fail(failure, 2))
            assertFalse(rejectedRetry.canDismiss)
            assertEquals("room-id", rejectedRetry.frontId)
            assertEquals("Черновик", drafts.read("room"))
            // The known permanent rejection must not become a retry with
            // an unversioned error. The old failed attempt stays dismissible.
            assertEquals(rejected, rejected.begin())
            assertTrue(requireNotNull(rejected.begin().fail(failure)).canDismiss)
        }
    }
    @Test fun permanentlyRejectedFileCannotBeRetriedEvenThroughStaleCallback() {
        for (code in listOf("upload_content_mismatch", "upload_type_not_allowed", "upload_too_large")) {
            val drafts = DraftMemory()
            drafts.write("peer", "Сохранённый текст")
            val book = PendingMessengerBook()
            val attachment = PlainMessageAttachment.prepare("owner", "peer", "bad.pdf", "application/pdf", byteArrayOf(1))
            val send = PendingMessengerSend("old", "peer", "", plainAttachment = attachment)
            assertTrue(book.stageAttachment(send))
            val staged = requireNotNull(book.get("peer"))
            assertTrue(book.begin(staged))
            val failure = realtimeSendFailure("error", code)
            assertTrue(book.fail("old", failure))
            val rejected = requireNotNull(book.get("peer"))
            assertFalse(code, book.begin(rejected))
            assertFalse(code, book.begin(staged))
            assertEquals(1, book.get("peer")?.attempt)
            assertEquals(failure.message, book.get("peer")?.rejectionReason)
            assertTrue(book.discardUnsentOrRejectedAttachment("peer", "old"))
            assertFalse(book.begin(staged))
            assertFalse(book.begin(rejected))
            assertEquals("Сохранённый текст", drafts.read("peer"))
            val newFile = PlainMessageAttachment.prepare("owner", "peer", "good.pdf", "application/pdf", byteArrayOf(2))
            assertTrue(book.stageAttachment(send.copy(frontId = "new", plainAttachment = newFile)))
            assertTrue(book.begin(requireNotNull(book.get("peer"))))
            assertFalse(book.confirm("old", "peer", drafts))
            assertTrue(book.confirm("new", "peer", drafts))
            assertEquals("Сохранённый текст", drafts.read("peer"))
        }
    }

    @Test fun permanentlyRejectedSpacePayloadCannotStartAnotherAttempt() {
        val room = RoomPendingSend("old", "room", "Черновик", null).begin()
        val failure = realtimeSendFailure("error", "upload_content_mismatch")
        val rejected = requireNotNull(room.fail(failure))
        assertTrue(rejected.canDismiss)
        assertEquals(rejected, rejected.begin())
        assertEquals(1, rejected.begin().attempt)
    }

    @Test fun locallyUnsentAttemptsDoNotMakeTheFirstActualUploadRejectionAmbiguous() {
        val book = PendingMessengerBook()
        val drafts = DraftMemory()
        drafts.write("peer", "Черновик")
        val file = PlainMessageAttachment.prepare("owner", "peer", "bad.pdf", "application/pdf", byteArrayOf(1))
        assertTrue(book.stageAttachment(PendingMessengerSend("fixed", "peer", "", plainAttachment = file)))
        repeat(2) { index ->
            assertTrue(book.begin(requireNotNull(book.get("peer"))))
            assertTrue(book.fail("fixed", SendFailure("Локальная политика", true, notDispatched = true), index + 1))
        }
        assertTrue(book.begin(requireNotNull(book.get("peer"))))
        assertTrue(book.fail("fixed", realtimeSendFailure("error", "upload_content_mismatch")))
        assertTrue(requireNotNull(book.get("peer")).retryBlocked)
        assertTrue(book.discardUnsentOrRejectedAttachment("peer", "fixed"))
        assertEquals("Черновик", drafts.read("peer"))
    }

    @Test fun localSpaceRejectionThenFirstActualServerRefusalIsDismissible() {
        val first = RoomPendingSend("room-id", "room", "Текст", null).begin()
        var writes = 0
        // Use the ordinary Space dispatch mapping, not a manually set origin flag.
        val failure = requireNotNull(dispatchSpaceText { writes++; false })
        val local = requireNotNull(first.fail(failure, first.attempt))
        val retry = local.begin()
        assertNull(dispatchSpaceText { writes++; true })
        val rejected = requireNotNull(retry.fail(realtimeSendFailure("error", "capability_restricted")))
        assertEquals(2, writes)
        assertEquals(first.frontId, rejected.frontId)
        assertTrue(rejected.canDismiss)
        assertTrue(local.currentAttemptNotDispatched)
        assertFalse(retry.priorTransportAttempt)
    }


    @Test fun spaceLocalFailureCannotResolveAnEarlierUncertainTransport() {
        val first = RoomPendingSend("fixed-room", "room", "Текст", null).begin()
        assertNull(dispatchSpaceText { true })
        val uncertain = requireNotNull(first.fail(SendFailure("Нет подтверждения"), first.attempt))
        val retry = uncertain.begin()
        val failure = requireNotNull(dispatchSpaceText { false })
        assertNull(retry.fail(failure, first.attempt))
        val locallyUnsent = requireNotNull(retry.fail(failure, retry.attempt))
        assertTrue(locallyUnsent.currentAttemptNotDispatched)
        assertTrue(locallyUnsent.priorUncertainAttempt)
        assertFalse(locallyUnsent.canDismiss)
        val third = locallyUnsent.begin()
        assertNull(dispatchSpaceText { true })
        val denied = requireNotNull(third.fail(realtimeSendFailure("error", "capability_restricted")))
        assertEquals(first.frontId, denied.frontId)
        assertEquals("uncertain", denied.status)
        assertFalse(denied.canDismiss)
    }

    @Test fun localFailureAfterUnknownTransportDoesNotReleaseIdentityEvenAfterFurtherRetry() {
        val book = PendingMessengerBook()
        val drafts = DraftMemory()
        drafts.write("peer", "Черновик")
        val file = PlainMessageAttachment.prepare("owner", "peer", "bad.pdf", "application/pdf", byteArrayOf(1))
        assertTrue(book.stageAttachment(PendingMessengerSend("fixed", "peer", "", plainAttachment = file)))
        assertTrue(book.begin(requireNotNull(book.get("peer"))))
        assertTrue(book.uncertain("fixed", 1))
        assertTrue(book.begin(requireNotNull(book.get("peer"))))
        val local = SendFailure("Политика изменилась", true, notDispatched = true)
        assertFalse(book.fail("fixed", local, 1)) // stale callback cannot relabel the current attempt
        assertTrue(book.fail("fixed", local, 2))
        assertTrue(requireNotNull(book.get("peer")).currentAttemptNotDispatched)
        assertTrue(requireNotNull(book.get("peer")).priorUncertainAttempt)
        assertTrue(book.begin(requireNotNull(book.get("peer"))))
        assertTrue(book.fail("fixed", realtimeSendFailure("error", "upload_content_mismatch")))
        assertNull(book.get("peer")?.rejectionReason)
        assertFalse(book.discardUnsentOrRejectedAttachment("peer", "fixed"))
        assertFalse(book.begin(PendingMessengerSend("other", "peer", "Новый")))
        drafts.write("peer", "Новая редакция")
        assertTrue(book.confirm("fixed", "peer", drafts))
        assertEquals("Новая редакция", drafts.read("peer"))
    }

}
