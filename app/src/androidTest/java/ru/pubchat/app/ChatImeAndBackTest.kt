package ru.pubchat.app

import android.graphics.Bitmap
import android.content.ContentValues
import android.os.Build
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.pubchat.app.core.network.ConversationEffectiveMode
import ru.pubchat.app.core.network.ConversationSystemPolicy
import ru.pubchat.app.core.network.MessengerEncryptionStatus
import ru.pubchat.app.core.network.PubChatApi
import ru.pubchat.app.ui.theme.PubChatTheme
import ru.pubchat.app.ui.theme.pubChatBackdrop
import java.io.File

/**
 * Runs actual SpaceChatContent and MessengerChatContent with synthetic state,
 * the same scaffold/IME modifier and BackHandler used by the signed-in shell.
 * No accounts, network, real messages or calls.
 */
@RunWith(AndroidJUnit4::class)
class ChatImeAndBackTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun imeBottom(): Int {
        var result = 0
        compose.runOnUiThread {
            result = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                ?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        }
        return result
    }

    private fun screenshot(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        // Semantics can become idle before the native compositor presents the
        // new frame. Wait for actual vsync, not a fixed sleep, before evidence.
        compose.waitForIdle()
        val presented = java.util.concurrent.CountDownLatch(1)
        compose.runOnUiThread {
            val decor = compose.activity.window.decorView
            decor.postOnAnimation { decor.postOnAnimation { presented.countDown() } }
        }
        assertTrue("Screenshot frame was not presented", presented.await(5, java.util.concurrent.TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        try {
            // Public MediaStore path on the disposable emulator survives AGP
            // uninstalling the test package. No storage permission or real
            // device data is involved.
            if (Build.VERSION.SDK_INT >= 29) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PubChat-CI")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
                try {
                    requireNotNull(resolver.openOutputStream(uri)).use {
                        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                    val published = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    resolver.update(uri, published, null, null)
                } catch (failure: Throwable) {
                    resolver.delete(uri, null, null)
                    throw failure
                }
            } else {
                val file = File(context.getExternalFilesDir("ui-qa"), "$name.png")
                file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            }
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun space320RealImeAndBack() = exercise(AppSection.SPACE, 320)
    @Test fun space390RealImeAndBack() = exercise(AppSection.SPACE, 390)
    @Test fun messenger320RealImeAndBack() = exercise(AppSection.MESSENGER_CHAT, 320)
    @Test fun messenger390RealImeAndBack() = exercise(AppSection.MESSENGER_CHAT, 390)
    @Test fun space360RealImeAndBack() = exercise(AppSection.SPACE, 360)
    @Test fun messenger412RealImeAndBack() = exercise(AppSection.MESSENGER_CHAT, 412)
    @Test fun messenger320LargeTextRealImeAndBack() = exercise(AppSection.MESSENGER_CHAT, 320, 1.3f)

    @Test fun listAndNavigation360() = exerciseListAndNavigation(360, 1f)
    @Test fun listAndNavigation412LargeText() = exerciseListAndNavigation(412, 1.3f)

    @Test fun lateAckAcrossRealDialogNavigationAndCompactPrivacy() {
        val drafts = ru.pubchat.app.core.DraftMemory(mutableStateMapOf())
        val sends = ru.pubchat.app.core.realtime.PendingMessengerBook(mutableStateMapOf())
        val dialogs = listOf(
            PubChatApi.DialogSummary("a", "Анна", "anna", null, null, null, 0),
            PubChatApi.DialogSummary("b", "Дмитрий", "dmitry", null, null, null, 0),
        )
        var encryption by mutableStateOf<MessengerEncryptionStatus?>(MessengerEncryptionStatus(
            ConversationSystemPolicy.OPTIONAL, ConversationEffectiveMode.PLAINTEXT, false))
        var encryptionError by mutableStateOf<String?>(null)
        var active by mutableStateOf<String?>("a")
        var sequence = 0
        compose.setContent {
            PubChatTheme(darkTheme = false) {
                var privacyExpanded by remember(active) { mutableStateOf(false) }
                NestedBackHandler(enabled = active != null) { active = null }
                Scaffold(topBar = { PubChatSectionHeader(
                    dialogs.firstOrNull { it.partnerUid == active }?.displayName ?: "Чаты",
                    listOfNotNull("В эфире", dialogs.firstOrNull { it.partnerUid == active }?.handle?.let { "@$it" }).joinToString(" · "),
                    connected = active != null,
                    onBack = if (active != null) ({ active = null }) else null,
                    onCall = if (active != null) ({ _ -> }) else null, callsEnabled = active != null,
                    privacy = if (active != null) messengerPrivacyHeader(encryption, false, encryptionError) else null,
                    privacyExpanded = privacyExpanded,
                    onPrivacyToggle = if (active != null) ({ privacyExpanded = !privacyExpanded }) else null) }) { padding ->
                    Box(Modifier.chatViewportInsets(padding).pubChatBackdrop()) {
                        val peer = active
                        if (peer == null) {
                            MessengerListContent(dialogs, false, null, emptyMap(), "", {}, false, {},
                                androidx.compose.foundation.lazy.rememberLazyListState(),
                                onOpen = { active = it.partnerUid }, onReload = {})
                        } else {
                            val pending = sends.get(peer)
                            MessengerChatContent(
                                dialog = dialogs.first { it.partnerUid == peer },
                                messages = emptyList(), decryptedE2ee = emptyMap(),
                                onEncryptedPreview = { _, done -> done(null, null) }, e2eeReceiveError = null,
                                onRetryE2ee = {}, pendingEncryptedIds = emptyList(),
                                pendingEncryptedLoading = false, onRetryPendingEncrypted = {},
                                currentAccountUid = "owner", connection = "connected", error = null,
                                encryption = encryption, encryptionLoading = false, encryptionError = encryptionError,
                                privacyExpanded = privacyExpanded, onClosePrivacy = { privacyExpanded = false },
                                sending = pending?.sending == true, onEncryptionRetry = {}, directoryStatus = null,
                                directoryBusy = false, directoryChanged = false, onCheckDirectory = {},
                                onAcknowledgeDirectory = {}, onSaveAttachment = { _, _, done -> done(null) },
                                onPreviewAttachment = { _, done -> done(null, null) }, onEncryptedAttach = {},
                                draft = drafts.read(peer), onDraft = { drafts.write(peer, it) },
                                selectedUid = null, onSelect = {}, actionMode = null, actionDraft = "",
                                onActionMode = {}, onActionDraft = {}, onAction = {},
                                onSend = {
                                    val snap = drafts.snapshot(peer)
                                    sends.begin(pending ?: ru.pubchat.app.core.realtime.PendingMessengerSend(
                                        "front-${++sequence}", peer, snap.text.trim(), draftSnapshot = snap))
                                },
                                onRetryPendingSend = pending?.takeIf { !it.sending }?.let { old -> { sends.begin(old); Unit } },
                                rejectedSendReason = pending?.rejectionReason,
                                onDismissRejectedSend = pending?.takeIf { it.rejectionReason != null }?.let { old ->
                                    { sends.dismissRejected(peer, old.frontId); Unit }
                                },
                            )
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("dm-privacy-status", useUnmergedTree = true).assertIsDisplayed().assertTextEquals("Без E2EE")
        compose.onNodeWithTag("dm-privacy-panel").assertDoesNotExist()
        compose.onNodeWithText("Проверить ключи устройств").assertDoesNotExist()
        screenshot("ux-r01-privacy-collapsed")
        compose.onNodeWithTag("dm-privacy-toggle").performClick()
        compose.onNodeWithText("Проверить ключи устройств").assertExists()
        screenshot("ux-r01-privacy-expanded")
        pressBack()
        compose.onNodeWithText("Проверить ключи устройств").assertDoesNotExist()
        compose.onNodeWithTag("dm-privacy-panel").assertDoesNotExist()
        // Compact header never hides real state: an unknown policy must still
        // show the actionable error and prevent sending, even while collapsed.
        compose.runOnIdle { encryption = null; encryptionError = "Не удалось проверить политику" }
        compose.onNodeWithTag("dm-privacy-status", useUnmergedTree = true).assertTextEquals("Режим неизвестен")
        compose.onNodeWithText("Не удалось проверить политику").assertIsDisplayed()
        compose.onNodeWithText("Повторить проверку шифрования").assertIsDisplayed()
        compose.onNodeWithContentDescription("Отправить сообщение").assertIsNotEnabled()
        screenshot("ux-r03-privacy-blocked")
        compose.runOnIdle {
            encryptionError = null
            encryption = MessengerEncryptionStatus(ConversationSystemPolicy.OPTIONAL, ConversationEffectiveMode.E2EE, true)
        }
        compose.onNodeWithTag("dm-privacy-status", useUnmergedTree = true).assertTextEquals("E2EE")
        compose.onNodeWithTag("dm-privacy-panel").assertDoesNotExist()
        compose.runOnIdle {
            encryption = MessengerEncryptionStatus(ConversationSystemPolicy.OPTIONAL, ConversationEffectiveMode.PLAINTEXT, false)
        }
        compose.onNodeWithTag("chat-composer-input").performClick().performTextInput("Первый")
        compose.onNodeWithContentDescription("Отправить сообщение").performClick()
        compose.onNodeWithContentDescription("Назад").performClick()
        compose.onNodeWithText("Дмитрий").performClick()
        compose.onNodeWithTag("chat-composer-input").performClick().performTextInput("Второй")
        compose.runOnIdle {
            assertTrue(sends.confirm("front-1", "a", drafts))
            assertEquals("", drafts.read("a"))
            assertEquals("Второй", drafts.read("b"))
        }
        compose.onNodeWithContentDescription("Назад").performClick()
        compose.onNodeWithText("Анна").performClick()
        compose.onNodeWithTag("chat-composer-input").assertIsDisplayed()
        compose.onNodeWithTag("chat-composer-input").performClick().performTextInput("Повтор")
        compose.onNodeWithContentDescription("Отправить сообщение").performClick()
        compose.runOnIdle { sends.uncertain("front-2") }
        compose.onNodeWithText("Повторить неподтверждённую отправку").performClick()
        compose.runOnIdle {
            assertEquals("front-2", sends.get("a")?.frontId)
            sends.uncertain("front-2")
        }
        compose.onNodeWithTag("chat-composer-input").performTextReplacement("Новая правка")
        compose.onNodeWithContentDescription("Назад").performClick()
        compose.runOnIdle { assertTrue(sends.confirm("front-2", "a", drafts)) }
        compose.onNodeWithText("Анна").performClick()
        compose.onNodeWithTag("chat-composer-input").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals("Новая правка", drafts.read("a"))
            assertEquals("Второй", drafts.read("b"))
            assertNull(sends.get("a"))
        }
        screenshot("ux-r01-late-ack-draft")
        compose.onNodeWithContentDescription("Отправить сообщение").performClick()
        compose.runOnIdle {
            assertTrue(sends.fail("front-3", ru.pubchat.app.core.realtime.SendFailure("Отправка запрещена", true), 1))
        }
        compose.onNodeWithText("Отправка отклонена. Черновик сохранён.").assertIsDisplayed()
        compose.onNodeWithTag("chat-composer-input").performTextReplacement("Другой текст")
        compose.onNodeWithTag("dismiss-rejected-send").performScrollTo().performClick()
        compose.runOnIdle { assertNull(sends.get("a")); assertEquals("Другой текст", drafts.read("a")) }
        compose.onNodeWithContentDescription("Отправить сообщение").performClick()
        compose.runOnIdle {
            assertEquals("front-4", sends.get("a")?.frontId)
            assertFalse(sends.confirm("front-3", "a", drafts))
            sends.uncertain("front-4", 1)
        }
        compose.onNodeWithTag("dismiss-rejected-send").assertDoesNotExist()
        compose.onNodeWithText("Повторить неподтверждённую отправку").performClick()
        compose.runOnIdle {
            assertEquals("front-4", sends.get("a")?.frontId)
            sends.fail("front-4", ru.pubchat.app.core.realtime.SendFailure("Поздний отказ", true), 2)
        }
        compose.onNodeWithTag("dismiss-rejected-send").assertDoesNotExist()
        compose.runOnIdle {
            assertTrue(sends.confirm("front-4", "a", drafts))
            assertEquals("", drafts.read("a"))
            assertEquals("Второй", drafts.read("b"))
        }
    }

    @Test fun spaceConfirmedRejectionKeepsDraftAndUnknownRetryKeepsIdentity() {
        val memory = ru.pubchat.app.core.DraftMemory(mutableStateMapOf())
        val room = PubChatApi.SpaceSummary("space", "Тестовое пространство", null, null, null, "active", "member", null)
        memory.write("space", "Черновик")
        var pending by mutableStateOf(ru.pubchat.app.core.realtime.RoomPendingSend(
            "room-1", "space", "Черновик", null, draftSnapshot = memory.snapshot("space"))
            .begin().fail(ru.pubchat.app.core.realtime.SendFailure("Отправка отклонена сервером", true), 1))
        var sequence = 1
        compose.setContent {
            PubChatTheme(darkTheme = false) {
                val current = pending
                val local = current?.let {
                    PubChatApi.ChatMessage(uid = "local:${it.frontId}", frontId = it.frontId, content = it.text,
                        senderUid = "owner", senderName = "Тест", createdAt = it.createdAt, contentType = "text",
                        deliveryState = it.status)
                }
                SpaceChatContent(room, listOfNotNull(local), "owner", "connected", null,
                    memory.read("space"), { memory.write("space", it) }, null, current?.status == "sending",
                    {}, {}, {}, {}, { _, _, done -> done(null) }, { _, done -> done(null, null) },
                    {}, { pending = pending?.begin() },
                    onSend = {
                        if (pending == null) pending = ru.pubchat.app.core.realtime.RoomPendingSend(
                            "room-${++sequence}", "space", memory.read("space"), null,
                            draftSnapshot = memory.snapshot("space")).begin()
                    }, rejectedSendReason = current?.rejectionReason,
                    onDismissRejectedSend = current?.takeIf { it.canDismiss }?.let { captured ->
                        { if (pending?.frontId == captured.frontId && pending?.canDismiss == true) pending = null }
                    })
            }
        }
        compose.onNodeWithContentDescription("Отправка отклонена", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("dismiss-rejected-send").assertIsDisplayed()
        compose.onNodeWithTag("chat-composer-input").performClick().performTextReplacement("Новая редакция")
        compose.onNodeWithTag("dismiss-rejected-send").performClick()
        compose.runOnIdle { assertNull(pending); assertEquals("Новая редакция", memory.read("space")) }
        compose.onNodeWithContentDescription("Отправить сообщение").performClick()
        compose.runOnIdle {
            assertEquals("room-2", pending?.frontId)
            pending = pending?.fail(ru.pubchat.app.core.realtime.SendFailure("Неизвестно"), 1)
        }
        compose.onNodeWithTag("dismiss-rejected-send").assertDoesNotExist()
        compose.onNodeWithText("Нет подтверждения отправки · Повторить").performClick()
        compose.runOnIdle {
            assertEquals("room-2", pending?.frontId)
            pending = pending?.fail(ru.pubchat.app.core.realtime.SendFailure("Отказ после неопределённой попытки", true), 2)
            assertFalse(requireNotNull(pending).canDismiss)
        }
        compose.onNodeWithTag("dismiss-rejected-send").assertDoesNotExist()
        compose.onNodeWithContentDescription("Отправка не подтверждена", useUnmergedTree = true).assertExists()
    }

    /** First refusal comes from the actual unconnected controller while the
     * composer still sees connected. Retry and correlated server rejection
     * are deterministic synthetic events; no account or network is needed. */
    @Test fun spaceUnqueuedFirstAttemptThenServerRefusalDoesNotBlockNextDraft() {
        lateinit var controller: AppController
        compose.activityRule.scenario.onActivity { controller = AppController(it) }
        try {
            val drafts = ru.pubchat.app.core.DraftMemory(mutableStateMapOf())
            val room = PubChatApi.SpaceSummary("space-local", "Локальный отказ", null, null, null, "active", "member", null)
            val owner = "owner-fixture"
            drafts.write(room.uid, "Первое сообщение")
            drafts.write("other-room", "Чужой черновик")
            var pending by mutableStateOf<ru.pubchat.app.core.realtime.RoomPendingSend?>(null)
            var sequence = 0
            var actualQueued: Boolean? = null
            val attempts = mutableListOf<String>()
            fun dispatch() {
                val started = requireNotNull(pending).begin()
                pending = started
                attempts += started.frontId
                val failure = ru.pubchat.app.core.realtime.dispatchSpaceText {
                    if (started.frontId == "room-1" && started.attempt == 1) {
                        // This is the real sendSpaceMessage false branch, using
                        // the same dispatch mapping as sendPendingRoom.
                        controller.sendSpaceMessage(started.text, owner, "Тест", frontId = started.frontId)
                            .also { actualQueued = it }
                    } else true // synthetic acceptance of the later transport attempt
                }
                if (failure != null) pending = started.fail(failure, started.attempt)
            }

            compose.setContent {
                PubChatTheme(darkTheme = false) {
                    val current = pending
                    val local = current?.let {
                        PubChatApi.ChatMessage(uid = "local:${it.frontId}", frontId = it.frontId, content = it.text,
                            senderUid = owner, senderName = "Тест", createdAt = it.createdAt,
                            contentType = "text", deliveryState = it.status)
                    }
                    SpaceChatContent(room, listOfNotNull(local), owner, "connected", null,
                        drafts.read(room.uid), { drafts.write(room.uid, it) }, null, current?.status == "sending",
                        {}, {}, {}, {}, { _, _, done -> done(null) }, { _, done -> done(null, null) },
                        {}, ::dispatch, onSend = {
                            if (pending == null) {
                                val snap = drafts.snapshot(room.uid)
                                pending = ru.pubchat.app.core.realtime.RoomPendingSend(
                                    "room-${++sequence}", room.uid, snap.text, null, draftSnapshot = snap)
                                dispatch()
                            }
                        }, rejectedSendReason = current?.rejectionReason,
                        onDismissRejectedSend = current?.takeIf { it.canDismiss }?.let { captured ->
                            { if (pending?.frontId == captured.frontId && pending?.canDismiss == true) pending = null }
                        })
                }
            }

            compose.onNodeWithContentDescription("Отправить сообщение").performClick()
            compose.runOnIdle {
                assertEquals(false, actualQueued)
                val first = requireNotNull(pending)
                assertEquals("room-1", first.frontId)
                assertEquals("rejected", first.status)
                assertTrue(first.currentAttemptNotDispatched)
                assertTrue(first.canDismiss)
            }
            compose.onNodeWithText("Повторить отправку").performClick()
            compose.runOnIdle {
                assertEquals(listOf("room-1", "room-1"), attempts)
                val retry = requireNotNull(pending)
                assertEquals(2, retry.attempt)
                assertFalse(retry.priorTransportAttempt)
                assertFalse(retry.priorUncertainAttempt)
                pending = retry.fail(ru.pubchat.app.core.realtime.realtimeSendFailure("error", "capability_restricted"))
                assertTrue(requireNotNull(pending).canDismiss)
            }
            compose.onNodeWithContentDescription("Отправка отклонена", useUnmergedTree = true).assertExists()
            compose.onNodeWithTag("chat-composer-input").performTextReplacement("Новая редакция")
            compose.onNodeWithTag("dismiss-rejected-send").performClick()
            compose.runOnIdle {
                assertNull(pending)
                assertEquals("Новая редакция", drafts.read(room.uid))
                assertEquals("Чужой черновик", drafts.read("other-room"))
            }
            compose.onNodeWithContentDescription("Отправить сообщение").performClick()
            compose.runOnIdle {
                assertEquals(listOf("room-1", "room-1", "room-2"), attempts)
                val next = requireNotNull(pending)
                assertEquals("room-2", next.frontId)
                assertEquals("Новая редакция", next.text)
                assertEquals("sending", next.status)
                assertEquals("Чужой черновик", drafts.read("other-room"))
            }
        } finally {
            compose.runOnUiThread { controller.close() }
        }
    }

    /**
     * R03-P2: exercise the real native Space composer, retry button and Back
     * through a real unconnected AppController for the second attempt. The
     * accepted first socket queue, disconnect and eventual server frame are
     * deliberately deterministic synthetic events (no login/network).
     * All pending, draft and canonical-message transitions use production
     * helpers exactly as AuthenticatedShell does.
     */
    @Test fun spaceReopenManualRetryLocalRejectionThenLateAckKeepsOriginalId() {
        lateinit var controller: AppController
        compose.activityRule.scenario.onActivity {
            it.enableEdgeToEdge()
            it.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            controller = AppController(it)
        }
        try {
            val drafts = ru.pubchat.app.core.DraftMemory(mutableStateMapOf())
            val pendingByRoom = mutableStateMapOf<String, ru.pubchat.app.core.realtime.RoomPendingSend>()
            val room = PubChatApi.SpaceSummary("room-p2", "Пространство P2",
                null, null, null, "active", "member", null)
            val owner = "owner-fixture"
            val front = "same-front-p2"
            drafts.write(room.uid, "Первое сообщение")
            drafts.write("other-room", "Чужой черновик")
            var active by mutableStateOf(true)
            var connection by mutableStateOf("connected")
            var messages by mutableStateOf<List<PubChatApi.ChatMessage>>(emptyList())
            var error by mutableStateOf<String?>(null)
            var localRetryQueued: Boolean? = null
            val dispatched = mutableListOf<String>()

            fun optimistic(pending: ru.pubchat.app.core.realtime.RoomPendingSend) = PubChatApi.ChatMessage(
                uid = "local:${pending.frontId}", frontId = pending.frontId, content = pending.text,
                senderUid = owner, senderName = "Тест", createdAt = pending.createdAt,
                contentType = "text", deliveryState = pending.status)
            fun updatePending(updated: ru.pubchat.app.core.realtime.RoomPendingSend) {
                pendingByRoom[updated.roomUid] = updated
                if (active) messages = ru.pubchat.app.core.network.mergeCanonicalMessage(messages, optimistic(updated))
            }
            fun markFailure(frontId: String, failure: ru.pubchat.app.core.realtime.SendFailure, attempt: Int? = null) {
                val current = pendingByRoom[room.uid]?.takeIf { it.frontId == frontId } ?: return
                current.fail(failure, attempt)?.let { updatePending(it); error = failure.message }
            }
            fun dispatch() {
                val current = pendingByRoom[room.uid] ?: return
                val started = current.begin()
                updatePending(started)
                dispatched += started.frontId
                if (dispatched.size == 1) return // first socket accepted, ACK intentionally delayed
                // This invokes the actual sendSpaceMessage path (no underlying
                // socket); a false result is definitive for THIS attempt only.
                val failure = ru.pubchat.app.core.realtime.dispatchSpaceText {
                    controller.sendSpaceMessage(started.text, owner, "Тест", frontId = started.frontId)
                        .also { localRetryQueued = it }
                }
                if (failure != null) markFailure(started.frontId, failure, started.attempt)
            }
            fun receiveOwnAck(frame: org.json.JSONObject) {
                val incoming = requireNotNull(ru.pubchat.app.core.network.parseChatMessage(frame))
                if (active) messages = ru.pubchat.app.core.network.mergeCanonicalMessage(messages, incoming)
                val waiting = pendingByRoom[room.uid] ?: return
                if (incoming.senderUid != owner || incoming.frontId != waiting.frontId || incoming.uid.startsWith("local:")) return
                waiting.draftSnapshot?.let { drafts.clearIfUnchanged(waiting.roomUid, it) }
                pendingByRoom.remove(waiting.roomUid)
                error = null
            }
            fun backToList() {
                pendingByRoom[room.uid]?.takeIf { it.status == "sending" }?.let {
                    pendingByRoom[room.uid] = it.copy(status = "uncertain")
                }
                controller.closeSpace()
                active = false
            }
            compose.setContent {
                PubChatTheme(darkTheme = false) {
                    NestedBackHandler(enabled = active) { backToList() }
                    Scaffold(topBar = { PubChatSectionHeader(
                        if (active) room.name else "Пространства",
                        if (active) "Подключение" else "Список",
                        onBack = if (active) ({ backToList() }) else null) }) { padding ->
                        Box(Modifier.chatViewportInsets(padding).pubChatBackdrop()) {
                            if (!active) {
                                TextButton(onClick = {
                                    active = true
                                    connection = "connected" // fixture signals reconnected UI before local retry
                                    messages = pendingByRoom[room.uid]?.let { listOf(optimistic(it)) }.orEmpty()
                                }) { Text(room.name) }
                            } else {
                                val pending = pendingByRoom[room.uid]
                                SpaceChatContent(room, messages, owner, connection, error, drafts.read(room.uid),
                                    { drafts.write(room.uid, it) }, null, pending?.status == "sending",
                                    {}, {}, {}, {}, { _, _, done -> done(null) }, { _, done -> done(null, null) },
                                    {}, ::dispatch, onSend = {
                                        if (pendingByRoom[room.uid] == null && drafts.read(room.uid).isNotBlank()) {
                                            val snap = drafts.snapshot(room.uid)
                                            updatePending(ru.pubchat.app.core.realtime.RoomPendingSend(
                                                front, room.uid, snap.text, null, draftSnapshot = snap))
                                            dispatch()
                                        }
                                    }, rejectedSendReason = pending?.rejectionReason,
                                    onDismissRejectedSend = pending?.takeIf { it.canDismiss }?.let { captured ->
                                        { if (pendingByRoom[room.uid]?.frontId == captured.frontId &&
                                            pendingByRoom[room.uid]?.canDismiss == true) pendingByRoom.remove(room.uid) }
                                    })
                            }
                        }
                    }
                }
            }
            compose.onNodeWithContentDescription("Отправить сообщение").performClick()
            compose.runOnIdle {
                assertEquals(listOf(front), dispatched)
                assertEquals("sending", pendingByRoom[room.uid]?.status)
                connection = "disconnected"
                markFailure(front, ru.pubchat.app.core.realtime.SendFailure("Соединение прервалось"), 1)
            }
            compose.onNodeWithContentDescription("Отправка не подтверждена", useUnmergedTree = true).assertExists()
            pressBack()
            compose.onNodeWithText(room.name).performClick()
            compose.onNodeWithTag("chat-bubble-local:$front", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithText("Нет подтверждения отправки · Повторить").performClick()
            compose.runOnIdle {
                assertEquals(listOf(front, front), dispatched)
                assertEquals(false, localRetryQueued)
                val retained = requireNotNull(pendingByRoom[room.uid])
                assertTrue(retained.priorUncertainAttempt)
                assertTrue(retained.currentAttemptNotDispatched)
                assertEquals(front, retained.frontId)
                assertEquals(2, retained.attempt)
                assertEquals("uncertain", retained.status)
                assertFalse(retained.canDismiss)
            }
            compose.onNodeWithTag("dismiss-rejected-send").assertDoesNotExist()
            compose.onNodeWithContentDescription("Отправка не подтверждена", useUnmergedTree = true).assertExists()
            compose.onNodeWithTag("chat-composer-input").performClick().performTextReplacement("Новая редакция")
            compose.onNodeWithContentDescription("Отправить сообщение").performClick()
            compose.runOnIdle {
                assertEquals(listOf(front, front), dispatched)
                assertEquals("Новая редакция", drafts.read(room.uid))
                // Delayed own canonical frame (server persisted attempt 1).
                val ack = org.json.JSONObject().put("uid", "server-p2-canonical").put("frontId", front)
                    .put("content", "Первое сообщение").put("content_type", "text")
                    .put("sender", org.json.JSONObject().put("uid", owner).put("name", "Тест"))
                receiveOwnAck(ack)
                receiveOwnAck(ack) // retransmitted canonical frame is not a second bubble
                assertNull(pendingByRoom[room.uid])
                assertEquals(listOf("server-p2-canonical"), messages.map { it.uid })
                assertEquals("sent", messages.single().deliveryState)
                assertEquals("Новая редакция", drafts.read(room.uid))
                assertEquals("Чужой черновик", drafts.read("other-room"))
            }
            compose.onNodeWithText("Первое сообщение").assertIsDisplayed()
            compose.onNodeWithContentDescription("Отправлено", useUnmergedTree = true).assertExists()
            compose.onNodeWithText("Нет подтверждения отправки · Повторить").assertDoesNotExist()
        } finally {
            compose.runOnUiThread { controller.close() }
        }
    }

    private fun exerciseListAndNavigation(width: Int, fontScale: Float) {
        val dialogs = listOf(
            PubChatApi.DialogSummary("fixture-a", "Анна — тест", "anna", null, "Макеты готовы", null, 2),
            PubChatApi.DialogSummary("fixture-b", "Дмитрий — тест", "dmitry", null, "Спасибо", null, 0),
        )
        var selected by mutableStateOf(AppSection.MESSENGER)
        var opened by mutableStateOf<String?>(null)
        compose.setContent {
            PubChatTheme(darkTheme = false) {
                val density = androidx.compose.ui.platform.LocalDensity.current
                CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, fontScale)) {
                    var query by remember { mutableStateOf("") }
                    var unread by remember { mutableStateOf(false) }
                    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Scaffold(Modifier.width(width.dp).fillMaxHeight(),
                            topBar = { PubChatSectionHeader("Чаты", "В эфире") },
                            bottomBar = { RootChatNavigation(selected, 2) { selected = it } }) { padding ->
                            Box(Modifier.chatViewportInsets(padding).pubChatBackdrop()) {
                                MessengerListContent(dialogs, false, null, emptyMap(), query, { query = it }, unread, { unread = it }, listState,
                                    onOpen = { opened = it.partnerUid }, onReload = {})
                            }
                        }
                    }
                }
            }
        }
        val names = listOf("Пространства", "Люди", "Чаты", "Активность", "Профиль")
        val minTouch = compose.activity.resources.displayMetrics.density * 48 - 2
        for (name in names) {
            val node = compose.onNode(hasContentDescription(name) and hasClickAction())
            node.assertIsDisplayed()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertTrue("Navigation target $name: $bounds", bounds.width >= minTouch && bounds.height >= minTouch)
        }
        compose.onNode(hasContentDescription("Люди") and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(AppSection.PEOPLE, selected) }
        compose.onNode(hasContentDescription("Чаты") and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(AppSection.MESSENGER, selected) }
        compose.onNodeWithText("Анна — тест").assertIsDisplayed()
        compose.onNodeWithText("Дмитрий — тест").assertIsDisplayed()
        screenshot("ux-list-$width-font-$fontScale")
        compose.onNodeWithText("Непрочитанные").performClick()
        compose.onNodeWithText("Анна — тест").assertIsDisplayed()
        compose.onNodeWithText("Дмитрий — тест").assertDoesNotExist()
        compose.onNodeWithText("Все", substring = false).performClick()
        compose.onNodeWithText("Дмитрий — тест").performClick()
        compose.runOnIdle { assertEquals("fixture-b", opened) }
    }

    private fun exercise(initialSection: AppSection, width: Int, fontScale: Float = 1f) {
        compose.activityRule.scenario.onActivity {
            it.enableEdgeToEdge()
            it.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        fun message(number: Int) = PubChatApi.ChatMessage("synthetic-$number", "Проверка сообщения $number",
            "fixture", "Тест", "2026-01-01T10:00:00Z", "text")
        var messages by mutableStateOf((1..25).map(::message))
        val room = PubChatApi.SpaceSummary("fixture-room", "Тестовое пространство", null, null, null, "active", "member", null)
        val dialog = PubChatApi.DialogSummary("fixture-peer", "Тестовый собеседник", "fixture", null, null, null, 0)
        val encryption = MessengerEncryptionStatus(ConversationSystemPolicy.OPTIONAL,
            ConversationEffectiveMode.PLAINTEXT, false)
        val destination = appBackDestination(initialSection, AppSection.PEOPLE)
        val kind = (if(initialSection == AppSection.SPACE) "space" else "dm") + if (fontScale > 1f) "-large-text" else ""
        var calls = emptyList<Boolean>()
        var section by mutableStateOf(initialSection)
        var actualHeader by mutableStateOf(false)
        compose.setContent {
            PubChatTheme(darkTheme = false) {
                val density = androidx.compose.ui.platform.LocalDensity.current
                CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, fontScale)) {
                var draft by remember { mutableStateOf("") }
                var privacyExpanded by remember(section) { mutableStateOf(false) }
                var dialogVisible by remember { mutableStateOf(false) }
                NestedBackHandler(enabled = appBackDestination(section, AppSection.PEOPLE) != null && !dialogVisible) {
                    section = appBackDestination(section, AppSection.PEOPLE) ?: section
                }
                if (dialogVisible) AlertDialog(
                    onDismissRequest = { dialogVisible = false },
                    title = { Text("Тестовый диалог") },
                    confirmButton = { TextButton(onClick = { dialogVisible = false }) { Text("Закрыть") } },
                )
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Scaffold(
                        modifier = Modifier.width(width.dp).fillMaxHeight(),
                        topBar = {
                            if (actualHeader) PubChatSectionHeader(
                                title = if (initialSection == AppSection.SPACE) room.name else dialog.displayName,
                                subtitle = if (initialSection == AppSection.SPACE) "● В эфире" else "В эфире · @fixture", connected = true,
                                onBack = { section = destination ?: section },
                                showInfo = initialSection == AppSection.SPACE,
                                onInfo = if (initialSection == AppSection.SPACE) { { dialogVisible = true } } else null,
                                onCall = if (initialSection == AppSection.MESSENGER_CHAT) ({ video -> calls = calls + video }) else null,
                                callsEnabled = true,
                                privacy = if (initialSection == AppSection.MESSENGER_CHAT) messengerPrivacyHeader(encryption, false, null) else null,
                                privacyExpanded = privacyExpanded, onPrivacyToggle = if (initialSection == AppSection.MESSENGER_CHAT)
                                    ({ privacyExpanded = !privacyExpanded }) else null,
                            ) else Row(Modifier.fillMaxWidth().statusBarsPadding().height(48.dp)) {
                                Text("Раздел: ${section.name}", Modifier.weight(1f))
                                TextButton(onClick = { dialogVisible = true }) { Text("Диалог") }
                            }
                        },
                    ) { padding ->
                        Box(Modifier.chatViewportInsets(padding).pubChatBackdrop()) {
                            if (section == AppSection.SPACE) {
                                SpaceChatContent(room, messages, "fixture", "connected", null, draft,
                                    { draft = it }, null, false, {}, {}, {}, {},
                                    { _, _, done -> done(null) }, { _, done -> done(null, null) },
                                    {}, {}, {})
                            } else if (section == AppSection.MESSENGER_CHAT) {
                                MessengerChatContent(
                                    dialog = dialog, messages = messages,
                                    decryptedE2ee = emptyMap(), onEncryptedPreview = { _, done -> done(null, null) },
                                    e2eeReceiveError = null, onRetryE2ee = {}, pendingEncryptedIds = emptyList(),
                                    pendingEncryptedLoading = false, onRetryPendingEncrypted = {},
                                    currentAccountUid = "fixture", connection = "connected", error = null,
                                    encryption = encryption, encryptionLoading = false, encryptionError = null,
                                    privacyExpanded = privacyExpanded, onClosePrivacy = { privacyExpanded = false },
                                    sending = false, onEncryptionRetry = {}, directoryStatus = null,
                                    directoryBusy = false, directoryChanged = false, onCheckDirectory = {},
                                    onAcknowledgeDirectory = {}, onSaveAttachment = { _, _, done -> done(null) },
                                    onPreviewAttachment = { _, done -> done(null, null) },
                                    onEncryptedAttach = {}, canSelectPlainAttachment = true, draft = draft, onDraft = { draft = it },
                                    selectedUid = null, onSelect = {}, actionMode = null, actionDraft = "",
                                    onActionMode = {}, onActionDraft = {}, onSend = {}, onAction = {},
                                )
                            } else Text("Список: ${section.name}")
                        }
                    }
                }
                }
            }
        }
        compose.onNodeWithText("Проверка сообщения 25").assertIsDisplayed()
        compose.onNodeWithTag("chat-composer-input").assertIsDisplayed()
        screenshot("$kind-$width-before-ime")
        compose.onNodeWithTag("chat-composer-input").performClick().performTextInput("Тест")
        compose.waitUntil(15_000) { imeBottom() > 0 }
        compose.onNodeWithTag("chat-composer-input").assertIsDisplayed()
        compose.onNodeWithContentDescription("Отправить сообщение").assertIsDisplayed()
        compose.onNodeWithText("Проверка сообщения 25").assertIsDisplayed()

        // Actual native keyboard in CI: full composer and send control above its top edge.
        var decorHeight = 0
        compose.runOnUiThread { decorHeight = compose.activity.window.decorView.height }
        val imeTop = decorHeight - imeBottom()
        val composerBounds = compose.onNodeWithTag("chat-composer-input").fetchSemanticsNode().boundsInRoot
        val sendBounds = compose.onNodeWithContentDescription("Отправить сообщение").fetchSemanticsNode().boundsInRoot
        assertTrue("Composer behind IME: $composerBounds, imeTop=$imeTop", composerBounds.bottom <= imeTop + 2)
        assertTrue("Send control behind IME: $sendBounds, imeTop=$imeTop", sendBounds.bottom <= imeTop + 2)
        screenshot("$kind-$width-ime-geometry")
        val minTouch = 48 * compose.activity.resources.displayMetrics.density - 2
        assertTrue("Composer touch height: ${composerBounds.height}px, required ${minTouch}px", composerBounds.height >= minTouch)
        assertTrue("Send touch height: ${sendBounds.height}px, required ${minTouch}px", sendBounds.height >= minTouch)
        compose.runOnIdle { messages = messages + message(26) }
        compose.onNodeWithText("Проверка сообщения 26").assertIsDisplayed()
        screenshot("$kind-$width-ime")
        pressBack()
        compose.waitUntil(15_000) { imeBottom() == 0 }
        compose.onNodeWithText("Раздел: ${initialSection.name}").assertIsDisplayed()
        compose.onNodeWithText("Проверка сообщения 26").assertIsDisplayed()
        compose.onNodeWithTag("chat-composer-input").assertIsDisplayed()
        // An intentional reading position is not reset when a new message arrives.
        compose.onNodeWithTag("chat-history").performScrollToIndex(10)
        compose.onNodeWithText("Проверка сообщения 26").assertIsNotDisplayed()
        compose.runOnIdle { messages = messages + message(27) }
        compose.onNodeWithText("Проверка сообщения 27").assertIsNotDisplayed()
        // Native dialog consumes its own Back; next Back returns to the list.
        compose.onNodeWithText("Диалог").performClick()
        compose.onNodeWithText("Тестовый диалог").assertIsDisplayed()
        pressBack()
        compose.onNodeWithText("Тестовый диалог").assertDoesNotExist()
        compose.onNodeWithText("Раздел: ${initialSection.name}").assertIsDisplayed()
        pressBack()
        compose.onNodeWithText("Список: ${destination?.name}").assertIsDisplayed()
        // After the original IME/Back checks, render the actual production
        // header on the same synthetic chat. This is native UI, not a mock.
        compose.runOnIdle { section = initialSection; actualHeader = true }
        compose.onNodeWithTag("pubchat-section-header").assertIsDisplayed()
        compose.onNodeWithText("Проверка сообщения 27").assertIsDisplayed()
        val header = compose.onNodeWithTag("pubchat-section-header").fetchSemanticsNode().boundsInRoot
        val attachmentName = if (initialSection == AppSection.SPACE)
            "Добавить файл, голосовое или видеосообщение" else "Выбрать обычное вложение без E2EE"
        val attachment = compose.onNodeWithContentDescription(attachmentName).fetchSemanticsNode().boundsInRoot
        val input = compose.onNodeWithTag("chat-composer-input").fetchSemanticsNode().boundsInRoot
        val send = compose.onNodeWithContentDescription("Отправить сообщение").fetchSemanticsNode().boundsInRoot
        val px = compose.activity.resources.displayMetrics.density
        assertTrue("Attachment touch target: $attachment", attachment.height >= minTouch && attachment.width >= minTouch)
        assertTrue("Composer controls share bottom alignment", kotlin.math.abs(attachment.bottom - input.bottom) <= 2 * px &&
            kotlin.math.abs(send.bottom - input.bottom) <= 2 * px)
        if (initialSection == AppSection.MESSENGER_CHAT) {
            compose.onNodeWithTag("dm-privacy-panel").assertDoesNotExist()
            val history = compose.onNodeWithTag("chat-history").fetchSemanticsNode().boundsInRoot
            assertTrue("No separate call or privacy row between header $header and history $history",
                kotlin.math.abs(history.top - header.bottom) <= 2 * px)
            val toggle = compose.onNodeWithTag("dm-privacy-toggle").assertHasClickAction()
            val toggleBounds = toggle.fetchSemanticsNode().boundsInRoot
            assertTrue("Privacy target remains 48dp", toggleBounds.height >= minTouch && toggleBounds.width >= minTouch &&
                toggleBounds.bottom <= header.bottom)
            compose.onNodeWithTag("dm-privacy-status", useUnmergedTree = true).assertIsDisplayed().assertTextEquals("Без E2EE")
            toggle.performClick()
            val privacy = compose.onNodeWithTag("dm-privacy-panel").fetchSemanticsNode().boundsInRoot
            assertTrue("Expanded privacy starts immediately below header", kotlin.math.abs(privacy.top - header.bottom) <= 2 * px)
            pressBack()
            compose.onNodeWithTag("dm-privacy-panel").assertDoesNotExist()
            for (label in listOf("Голосовой звонок", "Видеозвонок")) {
                val node = compose.onNodeWithContentDescription(label).assertIsDisplayed()
                val bounds = node.fetchSemanticsNode().boundsInRoot
                assertTrue("Call control remains 48dp and within header", bounds.width >= minTouch &&
                    bounds.height >= minTouch && bounds.top >= header.top && bounds.bottom <= header.bottom)
                node.performClick()
            }
            compose.runOnIdle { assertEquals(listOf(false, true), calls) }
        }
        screenshot("ux-$kind-$width-real-header")
        compose.onNodeWithTag("chat-composer-input").performClick()
        compose.waitUntil(15_000) { imeBottom() > 0 }
        compose.onNodeWithText("Проверка сообщения 27").assertIsDisplayed()
        compose.onNodeWithTag("chat-composer-input").assertIsDisplayed()
        screenshot("ux-$kind-$width-real-header-ime")
        if (initialSection == AppSection.MESSENGER_CHAT) {
            val history = compose.onNodeWithTag("chat-history").getUnclippedBoundsInRoot()
            val count = if (fontScale == 1f) 4 else 3
            (27 downTo 28-count).forEach { number ->
                val bubble = compose.onNodeWithTag("chat-bubble-synthetic-$number", useUnmergedTree = true)
                    .getUnclippedBoundsInRoot()
                assertTrue("Complete bubble $number: $bubble within $history",
                    bubble.top >= history.top && bubble.bottom <= history.bottom)
            }
        }
        // Compact resting composer stays a full touch target; long input
        // grows naturally while the latest bubble remains anchored.
        val single = compose.onNodeWithTag("chat-composer-input").fetchSemanticsNode().boundsInRoot
        assertTrue("Resting composer is one compact line: $single",
            single.height >= minTouch && single.height <= 56 * px)
        compose.onNodeWithTag("chat-composer-input").performTextReplacement(
            "Первая строка\nВторая строка\nТретья строка")
        val multi = compose.onNodeWithTag("chat-composer-input").fetchSemanticsNode().boundsInRoot
        assertTrue("Multiline composer grows above IME", multi.height > single.height && multi.bottom <= single.bottom + 2 * px)
        compose.onNodeWithText("Проверка сообщения 27").assertIsDisplayed()
        screenshot("ux-$kind-$width-multiline")
        pressBack()
        compose.waitUntil(15_000) { imeBottom() == 0 }
    }
}
