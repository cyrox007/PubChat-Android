package ru.pubchat.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.pubchat.app.core.network.*
import ru.pubchat.app.core.realtime.*
import ru.pubchat.app.ui.theme.PubChatTheme

/** Actual composer with synthetic policy/attachment; no account, network or real file. */
@RunWith(AndroidJUnit4::class)
class PlainMessengerAttachmentTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @Test fun ordinarySendIsExplicitAndFailsClosedWhenModeOrPeerChanges() {
        val peer = PubChatApi.DialogSummary("peer", "Тест", null, null, null, null, 0)
        val dialog = mutableStateOf(peer)
        val ordinary = MessengerEncryptionStatus(ConversationSystemPolicy.OPTIONAL, ConversationEffectiveMode.PLAINTEXT, false)
        val protected = MessengerEncryptionStatus(ConversationSystemPolicy.OPTIONAL, ConversationEffectiveMode.E2EE, true)
        val policy = mutableStateOf(ordinary)
        val attachment = PlainMessageAttachment.prepare("owner","peer","fixture.pdf","application/pdf",byteArrayOf(1,2,3))
        val pending = mutableStateOf<PendingMessengerSend?>(null)
        var callbackCount = 0
        compose.setContent {
            PubChatTheme(darkTheme = false) {
                MessengerChatContent(dialog = dialog.value, messages = emptyList(),
                    decryptedE2ee = emptyMap(), onEncryptedPreview = { _, done -> done(null, null) },
                    e2eeReceiveError = null, onRetryE2ee = {}, pendingEncryptedIds = emptyList(), pendingEncryptedLoading = false,
                    onRetryPendingEncrypted = {}, currentAccountUid = "owner", connection = "connected", error = null,
                    encryption = policy.value, encryptionLoading = false, encryptionError = null, privacyExpanded = false, onClosePrivacy = {}, sending = false,
                    onEncryptionRetry = {}, directoryStatus = null, directoryBusy = false, directoryChanged = false,
                    onCheckDirectory = {}, onAcknowledgeDirectory = {}, onSaveAttachment = { _, _, done -> done(null) },
                    onPreviewAttachment = { _, done -> done(null, null) }, onEncryptedAttach = {}, draft = "", onDraft = {},
                    selectedUid = null, onSelect = {}, actionMode = null, actionDraft = "", onActionMode = {}, onActionDraft = {},
                    onSend = {}, onAction = {}, plainPending = pending.value, canSelectPlainAttachment = pending.value == null,
                    onSendPlainAttachment = { callbackCount++ }, onDiscardPlainAttachment = { pending.value = null })
            }
        }
        compose.onNodeWithContentDescription("Выбрать обычное вложение без E2EE").assertIsEnabled()
        compose.runOnIdle { pending.value = PendingMessengerSend("front","peer","",plainAttachment=attachment) }
        compose.onNodeWithText("fixture.pdf").assertIsDisplayed()
        compose.onNodeWithText("Отправить без E2EE").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, callbackCount); policy.value = protected }
        compose.onNodeWithText("Отправить без E2EE").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Отправить файл со сквозным шифрованием").assertIsNotEnabled()
        compose.runOnIdle { policy.value = ordinary; dialog.value = peer.copy(partnerUid="other") }
        compose.onNodeWithText("Отправить без E2EE").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(1, callbackCount); pending.value = null; policy.value = protected }
        compose.onNodeWithContentDescription("Отправить файл со сквозным шифрованием").assertIsEnabled()
        compose.onNodeWithContentDescription("Выбрать обычное вложение без E2EE").assertDoesNotExist()
    }
}
