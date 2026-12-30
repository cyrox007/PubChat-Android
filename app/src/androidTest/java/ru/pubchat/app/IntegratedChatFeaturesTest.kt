package ru.pubchat.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.pubchat.app.core.DraftMemory
import ru.pubchat.app.core.crypto.E2eeInboundPayload
import ru.pubchat.app.core.network.*
import ru.pubchat.app.core.realtime.*
import ru.pubchat.app.ui.theme.PubChatTheme
import ru.pubchat.app.ui.theme.pubChatBackdrop

/** Combined native screens; deterministic state, file bytes and ACKs only, no actual transport. */
@RunWith(AndroidJUnit4::class)
class IntegratedChatFeaturesTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun ordinaryAttachmentAcrossPeersIsExplicitAndAckNeverClearsTextDraft() {
        val owner = "owner"
        val peerA = PubChatApi.DialogSummary("a", "Анна", "a", null, null, null, 0)
        val peerB = PubChatApi.DialogSummary("b", "Борис", "b", null, null, null, 0)
        val ordinary = MessengerEncryptionStatus(ConversationSystemPolicy.OPTIONAL, ConversationEffectiveMode.PLAINTEXT, false)
        val protectedMode = MessengerEncryptionStatus(ConversationSystemPolicy.OPTIONAL, ConversationEffectiveMode.E2EE, true)
        var dialog by mutableStateOf(peerA)
        var policy by mutableStateOf(ordinary)
        val drafts = DraftMemory(mutableStateMapOf())
        drafts.write("a", "Текст А")
        drafts.write("b", "Текст Б")
        val book = PendingMessengerBook(mutableStateMapOf())
        val file = PlainMessageAttachment.prepare(owner, "a", "fixture.pdf", "application/pdf", byteArrayOf(1, 2, 3))
        assertTrue(book.stageAttachment(PendingMessengerSend("file-fixed", "a", "", plainAttachment = file)))
        val dispatched = mutableListOf<String>()
        compose.setContent {
            PubChatTheme(darkTheme = false) {
                val active = dialog.partnerUid
                val pending = book.get(active)
                MessengerChatContent(dialog, emptyList(), emptyMap(), { _, done -> done(null, null) },
                    e2eeReceiveError = null, onRetryE2ee = {}, pendingEncryptedIds = emptyList(),
                    pendingEncryptedLoading = false, onRetryPendingEncrypted = {}, currentAccountUid = owner,
                    connection = "connected", error = null, encryption = policy, encryptionLoading = false,
                    encryptionError = null, privacyExpanded = false, onClosePrivacy = {},
                    sending = pending?.sending == true, onEncryptionRetry = {}, directoryStatus = null,
                    directoryBusy = false, directoryChanged = false, onCheckDirectory = {},
                    onAcknowledgeDirectory = {}, onSaveAttachment = { _, _, done -> done(null) },
                    onPreviewAttachment = { _, done -> done(null, null) }, onEncryptedAttach = {},
                    draft = drafts.read(active), onDraft = { drafts.write(active, it) },
                    selectedUid = null, onSelect = {}, actionMode = null, actionDraft = "",
                    onActionMode = {}, onActionDraft = {}, onSend = { fail("Text must not dispatch with staged file") },
                    onAction = {}, plainPending = pending?.takeIf { it.plainAttachment != null },
                    canSelectPlainAttachment = pending == null && !book.hasPlainAttachment(),
                    onSendPlainAttachment = {
                        val entry = requireNotNull(book.get(active))
                        check(entry.plainAttachment?.matches(owner, active) == true && policy.canUseLegacyTransport)
                        assertTrue(book.begin(entry))
                        dispatched += entry.frontId
                    }, onDiscardPlainAttachment = {
                        book.get(active)?.let { book.discardUnsentOrRejectedAttachment(active, it.frontId) }
                    })
            }
        }
        compose.onNodeWithText("fixture.pdf").assertIsDisplayed()
        compose.onNodeWithContentDescription("Отправить сообщение").assertIsNotEnabled()
        compose.onNodeWithText("Отправить без E2EE").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf("file-fixed"), dispatched)
            assertTrue(book.uncertain("file-fixed", 1))
        }
        compose.onNodeWithText("Снять ожидание").assertIsNotEnabled()
        compose.runOnIdle { policy = protectedMode }
        compose.onNodeWithText("Повторить отправку").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Отправить файл со сквозным шифрованием").assertIsNotEnabled()
        compose.runOnIdle { dialog = peerB; policy = ordinary }
        compose.onNodeWithText("fixture.pdf").assertDoesNotExist()
        compose.onNodeWithContentDescription("Выбрать обычное вложение без E2EE").assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals("Текст Б", drafts.read("b"))
            assertFalse(book.confirm("file-fixed", "b", drafts))
            dialog = peerA
        }
        compose.onNodeWithText("Повторить отправку").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf("file-fixed", "file-fixed"), dispatched)
            assertTrue(book.get("a")!!.priorUncertainAttempt)
            assertTrue(book.fail("file-fixed", realtimeSendFailure("error", "upload_content_mismatch")))
            assertNull(book.get("a")?.rejectionReason)
        }
        compose.onNodeWithText("Удалить вложение").assertDoesNotExist()
        compose.onNodeWithText("Снять ожидание").assertIsNotEnabled()
        compose.runOnIdle {
            drafts.write("a", "Новая редакция А")
            assertTrue(book.confirm("file-fixed", "a", drafts))
            assertNull(book.get("a"))
            assertEquals("Новая редакция А", drafts.read("a"))
            assertEquals("Текст Б", drafts.read("b"))
        }
        compose.onNodeWithText("fixture.pdf").assertDoesNotExist()
        compose.onNodeWithContentDescription("Отправить сообщение").assertIsEnabled()
    }

    @Test fun permanentUploadRejectionRemovesRetryButKeepsDraftAndPicker() = exerciseRejectedUpload(localFirst = false)

    @Test fun locallyUnsentUploadRetryUsesSameIdAndPermanentRejectionReleasesComposer() =
        exerciseRejectedUpload(localFirst = true)

    private fun exerciseRejectedUpload(localFirst: Boolean) {
        val owner = "owner"
        val peer = PubChatApi.DialogSummary("peer", "Собеседник", "peer", null, null, null, 0)
        val ordinary = MessengerEncryptionStatus(ConversationSystemPolicy.OPTIONAL, ConversationEffectiveMode.PLAINTEXT, false)
        val drafts = DraftMemory(mutableStateMapOf())
        drafts.write("peer", "Черновик")
        val book = PendingMessengerBook(mutableStateMapOf())
        val file = PlainMessageAttachment.prepare(owner, "peer", "fixture.pdf", "application/pdf", byteArrayOf(1))
        assertTrue(book.stageAttachment(PendingMessengerSend("file-fixed", "peer", "", plainAttachment = file)))
        val dispatched = mutableListOf<String>()
        compose.setContent {
            PubChatTheme(darkTheme = false) {
                val pending = book.get("peer")
                MessengerChatContent(peer, emptyList(), emptyMap(), { _, done -> done(null, null) },
                    e2eeReceiveError = null, onRetryE2ee = {}, pendingEncryptedIds = emptyList(),
                    pendingEncryptedLoading = false, onRetryPendingEncrypted = {}, currentAccountUid = owner,
                    connection = "connected", error = null, encryption = ordinary, encryptionLoading = false,
                    encryptionError = null, privacyExpanded = false, onClosePrivacy = {},
                    sending = pending?.sending == true, onEncryptionRetry = {}, directoryStatus = null,
                    directoryBusy = false, directoryChanged = false, onCheckDirectory = {},
                    onAcknowledgeDirectory = {}, onSaveAttachment = { _, _, done -> done(null) },
                    onPreviewAttachment = { _, done -> done(null, null) }, onEncryptedAttach = {},
                    draft = drafts.read("peer"), onDraft = { drafts.write("peer", it) },
                    selectedUid = null, onSelect = {}, actionMode = null, actionDraft = "",
                    onActionMode = {}, onActionDraft = {}, onSend = {
                        val text = drafts.snapshot("peer")
                        assertTrue(book.begin(PendingMessengerSend("text-new", "peer", text.text, draftSnapshot = text)))
                        dispatched += "text-new"
                    }, onAction = {}, plainPending = pending?.takeIf { it.plainAttachment != null },
                    canSelectPlainAttachment = pending == null && !book.hasPlainAttachment(),
                    onSendPlainAttachment = {
                        val entry = requireNotNull(book.get("peer"))
                        assertTrue(book.begin(entry))
                        dispatched += entry.frontId
                    }, onDiscardPlainAttachment = {
                        book.get("peer")?.let { book.discardUnsentOrRejectedAttachment("peer", it.frontId) }
                    })
            }
        }
        compose.onNodeWithText("Отправить без E2EE").assertIsEnabled().performClick()
        if (localFirst) {
            // Exact callback: the policy preflight rejected before dispatch.
            compose.runOnIdle {
                assertTrue(book.fail("file-fixed", SendFailure("Политика изменилась", true, notDispatched = true), 1))
                assertEquals(listOf("file-fixed"), dispatched)
            }
            compose.onNodeWithText("Политика изменилась").assertIsDisplayed()
            compose.onNodeWithText("Повторить отправку").assertIsEnabled().performClick()
        }
        val expectedAttempts = if (localFirst) listOf("file-fixed", "file-fixed") else listOf("file-fixed")
        compose.runOnIdle {
            assertTrue(book.fail("file-fixed", realtimeSendFailure("error", "upload_content_mismatch")))
            assertEquals(expectedAttempts, dispatched)
        }
        compose.onNodeWithText("Повторить отправку").assertDoesNotExist()
        compose.onNodeWithText("Удалить вложение").assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("Выбрать обычное вложение без E2EE").assertIsEnabled()
        compose.onNodeWithTag("chat-composer-input").assertTextEquals("Черновик")
        compose.onNodeWithContentDescription("Отправить сообщение").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(expectedAttempts + "text-new", dispatched)
            assertFalse(book.confirm("file-fixed", "peer", drafts))
            assertTrue(book.confirm("text-new", "peer", drafts))
        }
    }

    @Test fun canonicalReplayReportAndSafetyDisclosureKeepTheirBoundaries() {
        val owner = "owner"
        val peer = PubChatApi.DialogSummary("peer", "Собеседник", "peer", null, null, null, 0)
        val ordinary = MessengerEncryptionStatus(ConversationSystemPolicy.OPTIONAL, ConversationEffectiveMode.PLAINTEXT, false)
        val protectedMode = MessengerEncryptionStatus(ConversationSystemPolicy.OPTIONAL, ConversationEffectiveMode.E2EE, true)
        val message = PubChatApi.ChatMessage("a0f3437e-f2c8-449e-985d-427efa4c63bc", "Повтор сообщения",
            "peer", "Собеседник", null, "text", receiverUid = owner, frontId = "correlation")
        val replay = mergeCanonicalMessage(listOf(message), message).single()
        assertEquals("sent", replay.deliveryState)
        var messages by mutableStateOf(listOf(replay))
        var policy by mutableStateOf(ordinary)
        var privacy by mutableStateOf(false)
        var selected by mutableStateOf<String?>(null)
        var reported: MessageReportTarget? = null
        var compared = 0
        compose.setContent {
            PubChatTheme(darkTheme = false) {
                Scaffold(topBar = { PubChatSectionHeader("Собеседник", "В эфире · @peer", connected = true,
                    onBack = {}, privacy = messengerPrivacyHeader(policy, false, null), privacyExpanded = privacy,
                    onPrivacyToggle = { privacy = !privacy }) }) { padding ->
                    Box(Modifier.chatViewportInsets(padding).pubChatBackdrop()) {
                        MessengerChatContent(peer, messages, messages.filter { it.contentType == "e2ee" }
                            .associate { it.uid to E2eeInboundPayload.Text("Защищённый текст") },
                            { _, done -> done(null, null) }, e2eeReceiveError = null, onRetryE2ee = {},
                            pendingEncryptedIds = emptyList(), pendingEncryptedLoading = false,
                            onRetryPendingEncrypted = {}, currentAccountUid = owner, connection = "connected",
                            error = null, encryption = policy, encryptionLoading = false, encryptionError = null,
                            privacyExpanded = privacy, onClosePrivacy = { privacy = false }, sending = false,
                            onEncryptionRetry = {}, directoryStatus = null, directoryBusy = false, directoryChanged = false,
                            onCheckDirectory = {}, onAcknowledgeDirectory = {}, onSaveAttachment = { _, _, done -> done(null) },
                            onPreviewAttachment = { _, done -> done(null, null) }, onEncryptedAttach = {}, draft = "",
                            onDraft = {}, selectedUid = selected, onSelect = { selected = it },
                            actionMode = null, actionDraft = "", onActionMode = {}, onActionDraft = {},
                            onSend = {}, onAction = {}, onReport = { reported = it },
                            onCompareSafetyNumbers = { compared++ }, canSelectPlainAttachment = true)
                    }
                }
            }
        }
        compose.onNodeWithText("Повтор сообщения").performClick()
        compose.onNodeWithText("Пожаловаться").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(message.uid, reported?.uid)
            assertEquals(MessageReportSource.MESSENGER, reported?.source)
        }
        for (state in listOf("sending", "uncertain", "rejected")) {
            compose.runOnIdle { messages = listOf(message.copy(deliveryState = state)); selected = message.uid }
            compose.onNodeWithText("Пожаловаться").assertDoesNotExist()
        }
        compose.runOnIdle {
            messages = listOf(message.copy(contentType = "e2ee"))
            selected = message.uid
            policy = protectedMode
        }
        compose.onNodeWithText("Пожаловаться").assertDoesNotExist()
        compose.onNodeWithText("Сравнить коды устройств").assertDoesNotExist()
        compose.onNodeWithTag("dm-privacy-toggle").performClick()
        compose.onNodeWithText("Сравнить коды устройств").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1, compared)
            assertEquals(message.uid, reported?.uid)
        }
    }
}
