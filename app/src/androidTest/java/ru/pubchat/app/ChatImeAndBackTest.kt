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
        val encryption = MessengerEncryptionStatus(ConversationSystemPolicy.OPTIONAL, ConversationEffectiveMode.PLAINTEXT, false)
        var active by mutableStateOf<String?>("a")
        var sequence = 0
        compose.setContent {
            PubChatTheme(darkTheme = false) {
                NestedBackHandler(enabled = active != null) { active = null }
                Scaffold(topBar = { PubChatSectionHeader(
                    dialogs.firstOrNull { it.partnerUid == active }?.displayName ?: "Чаты",
                    listOfNotNull("В эфире", dialogs.firstOrNull { it.partnerUid == active }?.handle?.let { "@$it" }).joinToString(" · "),
                    connected = active != null,
                    onBack = if (active != null) ({ active = null }) else null,
                    onCall = if (active != null) ({ _ -> }) else null, callsEnabled = active != null) }) { padding ->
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
                                encryption = encryption, encryptionLoading = false, encryptionError = null,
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
                            )
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("dm-privacy-status").assertIsDisplayed()
        compose.onNodeWithText("Обычный чат · без E2EE").assertIsDisplayed()
        compose.onNodeWithText("Проверить ключи устройств").assertDoesNotExist()
        screenshot("ux-r01-privacy-collapsed")
        compose.onNodeWithTag("dm-privacy-toggle").performClick()
        compose.onNodeWithText("Проверить ключи устройств").assertExists()
        screenshot("ux-r01-privacy-expanded")
        pressBack()
        compose.onNodeWithText("Проверить ключи устройств").assertDoesNotExist()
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
                                    sending = false, onEncryptionRetry = {}, directoryStatus = null,
                                    directoryBusy = false, directoryChanged = false, onCheckDirectory = {},
                                    onAcknowledgeDirectory = {}, onSaveAttachment = { _, _, done -> done(null) },
                                    onPreviewAttachment = { _, done -> done(null, null) },
                                    onEncryptedAttach = {}, draft = draft, onDraft = { draft = it },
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
            "Добавить файл, голосовое или видеосообщение" else "Отправить файл со сквозным шифрованием"
        val attachment = compose.onNodeWithContentDescription(attachmentName).fetchSemanticsNode().boundsInRoot
        val input = compose.onNodeWithTag("chat-composer-input").fetchSemanticsNode().boundsInRoot
        val send = compose.onNodeWithContentDescription("Отправить сообщение").fetchSemanticsNode().boundsInRoot
        val px = compose.activity.resources.displayMetrics.density
        assertTrue("Attachment touch target: $attachment", attachment.height >= minTouch && attachment.width >= minTouch)
        assertTrue("Composer controls share bottom alignment", kotlin.math.abs(attachment.bottom - input.bottom) <= 2 * px &&
            kotlin.math.abs(send.bottom - input.bottom) <= 2 * px)
        if (initialSection == AppSection.MESSENGER_CHAT) {
            val privacy = compose.onNodeWithTag("dm-privacy-panel").fetchSemanticsNode().boundsInRoot
            assertTrue("No separate call row between header $header and privacy $privacy",
                kotlin.math.abs(privacy.top - header.bottom) <= 2 * px)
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
        pressBack()
        compose.waitUntil(15_000) { imeBottom() == 0 }
    }
}
