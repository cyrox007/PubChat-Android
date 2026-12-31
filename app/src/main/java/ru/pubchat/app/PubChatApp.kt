package ru.pubchat.app

import ru.pubchat.app.core.calls.shouldShowCallDialog
import ru.pubchat.app.core.calls.IncomingCallPermissionRequest
import ru.pubchat.app.core.calls.IncomingPermissionDecision
import ru.pubchat.app.core.calls.incomingPermissionDecision
import ru.pubchat.app.core.media.SpaceVoiceRecorder
import ru.pubchat.app.core.auth.AuthFormRules
import androidx.compose.foundation.layout.imePadding

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.app.Activity
import android.media.MediaPlayer
import android.content.pm.PackageManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Badge
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import ru.pubchat.app.core.DraftMemory
import ru.pubchat.app.core.DraftIdentity
import ru.pubchat.app.core.realtime.SendFailure
import ru.pubchat.app.core.realtime.dispatchSpaceText
import ru.pubchat.app.core.realtime.RoomPendingSend
import ru.pubchat.app.core.unreadAfterMessage
import ru.pubchat.app.core.realtime.PendingMessengerBook
import androidx.compose.runtime.key
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import ru.pubchat.app.core.push.AppVisibleSpace
import ru.pubchat.app.core.push.foregroundSpaceReplyCandidate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.widthIn
import ru.pubchat.app.core.network.PubChatApi
import ru.pubchat.app.core.network.mergeCanonicalMessage
import ru.pubchat.app.core.network.messageRowKey
import ru.pubchat.app.core.network.isSameMessage
import ru.pubchat.app.core.network.MessengerEncryptionStatus
import ru.pubchat.app.core.crypto.PeerDirectoryInspection
import ru.pubchat.app.core.crypto.E2eeInboundPayload
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTransformGestures
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import ru.pubchat.app.core.realtime.PendingMessengerSend
import ru.pubchat.app.ui.components.SocialAvailabilityControls
import ru.pubchat.app.ui.components.FriendshipHubContent
import ru.pubchat.app.ui.components.PubChatEmptyState
import ru.pubchat.app.ui.components.PubChatListSkeleton
import ru.pubchat.app.ui.components.RoomMessageCard
import ru.pubchat.app.ui.components.CreateSpaceDialog
import ru.pubchat.app.ui.components.SpaceInvitationsDialog
import ru.pubchat.app.ui.theme.pubChatBackdrop
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import ru.pubchat.app.ui.components.RoomControlPanel

enum class AppSection { SPACES, PEOPLE, FRIENDSHIPS, MESSENGER, PROFILE, PERSON, SPACE, MESSENGER_CHAT, NOTIFICATIONS }

@Composable
fun PubChatApp(controller: AppController, deepLink: PubChatDeepLink? = null, onDeepLinkConsumed: () -> Unit = {}, incomingAction: IncomingCallAction? = null, onCallActionConsumed: () -> Unit = {}) {
    LaunchedEffect(controller) { controller.startBootstrap() }

    when (val current = controller.uiState) {
        AppState.Booting -> LoadingScreen()
        AppState.Recovering -> LoadingScreen(
            retry = {
                controller.updateUiState(AppState.Booting)
                controller.bootstrap(controller::updateUiState)
            },
            exit = {
                controller.updateUiState(AppState.Booting)
                controller.logout(controller::updateUiState)
            },
        )
        is AppState.SignedOut -> AuthScreen(
            controller = controller,
            error = current.error,
            onLogin = { identifier, password -> controller.login(identifier, password, controller::updateUiState) },
            onRegister = { handle, name, email, password, intent -> controller.register(handle, name, email, password, intent, controller::updateUiState) },
        )
        is AppState.SignedIn -> {
            // Keep only the signed-in account's session memory; distinct immutable Personas
            // have separate drafts/pending records even if a handle is renamed.
            val scopes = remember(current.accountUid) { linkedMapOf<DraftIdentity, ChatDraftScope>() }
            val identity = DraftIdentity(current.accountUid, current.personaUid)
            val firstSection = if (scopes.isEmpty()) AppSection.SPACES else AppSection.PROFILE
            val memory = scopes.getOrPut(identity) { ChatDraftScope() }
            key(identity) {
                AuthenticatedShell(current, controller, memory, firstSection, deepLink, onDeepLinkConsumed, incomingAction, onCallActionConsumed, controller::updateUiState)
            }
        }
    }
}

@Composable
private fun LoadingScreen(retry: (() -> Unit)? = null, exit: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxSize().background(
            androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(colors.background, colors.primaryContainer, colors.background)
            )
        ), contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(
                Modifier.size(88.dp).clip(RoundedCornerShape(26.dp)).background(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(colors.primary, androidx.compose.ui.graphics.Color(0xFF06C7EC))
                    )
                ), contentAlignment = Alignment.Center,
            ) {
                Text("P", fontSize = 50.sp, fontWeight = FontWeight.ExtraBold, color = androidx.compose.ui.graphics.Color.White)
            }
            Text("PubChat", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
            Text("Люди. Сообщества. Больше возможностей.", color = colors.onSurfaceVariant)
            if (retry == null) {
                CircularProgressIndicator(modifier = Modifier.size(30.dp), strokeWidth = 3.dp)
                Text("Восстанавливаем сеанс…", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            } else {
                Text(
                    "Не удалось восстановить сеанс. Проверьте подключение и повторите попытку. Вход сохранён.",
                    modifier = Modifier.padding(horizontal = 24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = colors.onSurfaceVariant,
                )
                Button(onClick = retry) { Text("Повторить") }
                if (exit != null) TextButton(onClick = exit) { Text("Выйти из аккаунта") }
            }
        }
    }
}

@Composable
private fun AuthScreen(
    controller: AppController,
    error: String?,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String, String, String) -> Unit,
) {
    val form=controller.authForm
    val registration by form::registration
    var identifier by form::identifier
    var handle by form::handle
    var name by form::name
    var email by form::email
    var password by form::password
    var confirmation by form::confirmation
    var intent by form::intent
    val submitting by form::submitting
    val registrationPolicy by form::registrationPolicy
    var retrySeconds by remember { mutableStateOf(form.remainingSeconds()) }
    fun refreshPolicy() {
        val generation=form.beginPolicyRequest() ?: return
        controller.loadRegistrationPolicy { form.completePolicyRequest(generation,it) }
    }
    LaunchedEffect(registration) {
        if (registration) refreshPolicy()
    }
    LaunchedEffect(form.retryUntilElapsed) {
        do {
            retrySeconds=form.remainingSeconds()
            if(retrySeconds>0) kotlinx.coroutines.delay(250)
        } while(retrySeconds>0)
    }
    val violatesPolicy = AuthFormRules.violatesPolicy(password,registrationPolicy)
    var handleAvailability by remember { mutableStateOf<Boolean?>(null) }
    var handleChecking by remember { mutableStateOf(false) }
    var handleCheckError by remember { mutableStateOf(false) }
    LaunchedEffect(registration, handle) {
        handleAvailability = null
        handleCheckError = false
        handleChecking = false
        if (!registration || !AuthFormRules.validHandle(handle)) return@LaunchedEffect
        handleChecking = true
        kotlinx.coroutines.delay(450)
        val checkedHandle = handle
        controller.checkHandleAvailability(checkedHandle) { available, _ ->
            if (registration && handle == checkedHandle) {
                handleAvailability = available
                handleCheckError = available == null
                handleChecking = false
            }
        }
    }
    val canSubmit = retrySeconds == 0L && form.canSubmit(handleAvailability,handleChecking)
    val registrationHint = if (registration) {
        AuthFormRules.registrationHint(handle, name, password)
    } else null

    fun selectMode(nextRegistration: Boolean) {
        form.selectMode(nextRegistration)
    }

    NestedBackHandler(enabled = registration && !submitting) { selectMode(false) }

    fun submit() {
        if (!form.beginSubmission(handleAvailability,handleChecking)) return
        if (registration) {
            onRegister(handle.trim(), name.trim(), email.trim(), password, intent)
        } else {
            onLogin(identifier.trim(), password)
        }
    }

    Scaffold { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().imePadding().padding(insets),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Top,
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        Modifier.size(60.dp).clip(RoundedCornerShape(18.dp))
                            .background(androidx.compose.ui.graphics.Brush.linearGradient(
                                listOf(MaterialTheme.colorScheme.primary, androidx.compose.ui.graphics.Color(0xFF06C7EC))
                            )),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("P", fontWeight = FontWeight.ExtraBold, fontSize = 36.sp,
                            color = androidx.compose.ui.graphics.Color.White)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("PubChat", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("Люди. Сообщества. Возможности.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    if (registration) "Создать аккаунт" else "С возвращением!",
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                )
                Text(
                    if (registration) "Присоединяйся к сообществу людей и возможностей."
                    else "Войди в свой аккаунт, чтобы продолжить общение.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    androidx.compose.material3.FilterChip(
                        selected = !registration,
                        onClick = { selectMode(false) },
                        label = {
                            Text("Вход", Modifier.fillMaxWidth(),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        },
                        enabled = !submitting,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    )
                    androidx.compose.material3.FilterChip(
                        selected = registration,
                        onClick = { selectMode(true) },
                        label = {
                            Text("Регистрация", Modifier.fillMaxWidth(),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        },
                        enabled = !submitting,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
            if (!registration) {
                item {
                    OutlinedTextField(
                        identifier, { identifier = it.take(255) }, Modifier.fillMaxWidth(),
                        label = { Text("Логин или email") }, singleLine = true,
                        enabled = !submitting,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        password, { password = it }, Modifier.fillMaxWidth(),
                        label = { Text("Пароль") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true,
                        enabled = !submitting,
                    )
                }
            } else {
                item {
                    OutlinedTextField(
                        handle, { handle = it.take(32) }, Modifier.fillMaxWidth(),
                        label = { Text("Имя пользователя") },
                        supportingText = { Text("3–32 символа: латиница, цифры, . и _") },
                        singleLine = true, enabled = !submitting,
                        isError = handle.isNotEmpty() && !AuthFormRules.validHandle(handle),
                    )
                    if (handleChecking) Text("Проверяем username…", style = MaterialTheme.typography.bodySmall)
                    else if (handleAvailability == false) Text("Этот username занят", color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                    else if (handleAvailability == true) Text("✓ Username предварительно свободен",
                        style = MaterialTheme.typography.bodySmall)
                    else if (handleCheckError) Text("Доступность не удалось проверить; сервер проверит при регистрации",
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        name, { name = it.take(80) }, Modifier.fillMaxWidth(),
                        label = { Text("Имя в профиле (необязательно)") },
                        singleLine = true, enabled = !submitting,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        email, { email = it.take(254) }, Modifier.fillMaxWidth(),
                        label = { Text("Email (необязательно)") },
                        supportingText = {
                            if (email.isNotBlank()) Text(
                                if (AuthFormRules.validOptionalEmail(email)) "✓ Формат email корректен"
                                else "Проверьте формат email")
                        },
                        isError = email.isNotBlank() && !AuthFormRules.validOptionalEmail(email),
                        singleLine = true, enabled = !submitting,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        password, { password = it }, Modifier.fillMaxWidth(),
                        label = { Text("Пароль") },
                        supportingText = { Text(when {
                            registrationPolicy?.maxUtf8Bytes == 72 -> "До 72 байт UTF-8, без нулевого символа. Сейчас ${AuthFormRules.passwordBytes(password)} байт; кириллица и emoji занимают несколько байтов."
                            registrationPolicy != null -> "От 8 до 128 символов"
                            else -> "От 8 до 128 символов. Требование сервера пока не подтверждено."
                        }) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true, enabled = !submitting,
                        isError = violatesPolicy || (password.isNotEmpty() && AuthFormRules.passwordCharacters(password) !in 8..128),
                    )
                    if (violatesPolicy) {
                        TextButton(onClick = { refreshPolicy() }) { Text("Обновить требования сервера") }
                    }
                    if (password.isNotEmpty()) {
                        val strength = AuthFormRules.passwordStrength(password)
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { strength / 4f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "Надёжность: " + when (strength) {
                                0, 1 -> "низкая"
                                2 -> "средняя"
                                3 -> "хорошая"
                                else -> "высокая"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        confirmation, { confirmation = it }, Modifier.fillMaxWidth(),
                        label = { Text("Повтор пароля") },
                        supportingText = {
                            if (confirmation.isNotEmpty()) Text(
                                if (AuthFormRules.passwordConfirmationMatches(password, confirmation))
                                    "✓ Пароли совпадают" else "Пароли не совпадают")
                        },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true,
                        enabled = !submitting,
                        isError = confirmation.isNotEmpty() &&
                            !AuthFormRules.passwordConfirmationMatches(password, confirmation),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Намерение общения", fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.titleSmall)
                    androidx.compose.foundation.layout.FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf("open" to "Общение", "meet" to "Знакомства",
                            "friends" to "Друзья").forEach { (value, label) ->
                            androidx.compose.material3.FilterChip(
                                selected = intent == value,
                                onClick = { intent = value },
                                label = { Text(label) },
                                enabled = !submitting,
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    if (registrationHint != null) {
                        Text(registrationHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            item {
                if (!error.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(error, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = ::submit,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    enabled = canSubmit,
                ) {
                    if (submitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (submitting) "Подключаем…" else if (retrySeconds > 0) "Повторить через $retrySeconds с" else if (registration) "Создать аккаунт" else "Войти")
                }
            }
        }
    }
}

private class ChatDraftScope {
    val rooms = DraftMemory(mutableStateMapOf())
    val messenger = DraftMemory(mutableStateMapOf())
    val dmSends = PendingMessengerBook(mutableStateMapOf())
    val roomSends = mutableStateMapOf<String, RoomPendingSend>()
}

@Composable
private fun AuthenticatedShell(state: AppState.SignedIn, controller: AppController, memory: ChatDraftScope, firstSection: AppSection, deepLink: PubChatDeepLink?, onDeepLinkConsumed: () -> Unit, incomingAction: IncomingCallAction?, onCallActionConsumed: () -> Unit, onState: (AppState) -> Unit) {
    var section by remember { mutableStateOf(firstSection) }
    val shellAlive = remember { AtomicBoolean(true) }
    val sendScope = rememberCoroutineScope()
    var reportTarget by remember(state.accountUid) { mutableStateOf<ru.pubchat.app.core.network.MessageReportTarget?>(null) }
    var people by remember { mutableStateOf<List<PubChatApi.PersonSummary>>(emptyList()) }
    var peopleLoading by remember { mutableStateOf(false) }
    var peopleError by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var peopleIntent by remember { mutableStateOf("all") }
    var peopleAvailableNow by remember { mutableStateOf(false) }
    var myAvailability by remember { mutableStateOf<PubChatApi.SocialAvailability?>(null) }
    var availabilityBusy by remember { mutableStateOf(false) }
    var availabilityError by remember { mutableStateOf<String?>(null) }
    var friendshipTab by remember { mutableStateOf("incoming") }
    var friendshipRows by remember { mutableStateOf<List<PubChatApi.FriendshipEntry>>(emptyList()) }
    var friendshipTotal by remember { mutableStateOf(0) }
    var friendshipLoading by remember { mutableStateOf(false) }
    var friendshipLoadingMore by remember { mutableStateOf(false) }
    var friendshipBusyUid by remember { mutableStateOf<String?>(null) }
    var friendshipError by remember { mutableStateOf<String?>(null) }
    var friendshipGeneration by remember { mutableStateOf(0) }
    var personReturnSection by remember { mutableStateOf(AppSection.PEOPLE) }
    var person by remember { mutableStateOf<PubChatApi.PersonSummary?>(null) }
    var personRelationship by remember { mutableStateOf<PubChatApi.SocialRelationship?>(null) }
    var personRelationLoading by remember { mutableStateOf(false) }
    var personRelationBusy by remember { mutableStateOf(false) }
    var personRelationError by remember { mutableStateOf<String?>(null) }
    var activeSpace by remember { mutableStateOf<PubChatApi.SpaceSummary?>(null) }
    var showRoomPanel by remember { mutableStateOf(false) }
    var roomReply by remember { mutableStateOf<PubChatApi.ChatMessage?>(null) }
    val roomPending = activeSpace?.uid?.let { memory.roomSends[it] }
    var messages by remember { mutableStateOf<List<PubChatApi.ChatMessage>>(emptyList()) }
    var connection by remember { mutableStateOf("idle") }
    var chatError by remember { mutableStateOf<String?>(null) }
    val roomDrafts = memory.rooms
    var draft by roomDrafts.forTarget { activeSpace?.uid }

    var dialogs by remember { mutableStateOf<List<PubChatApi.DialogSummary>>(emptyList()) }
    var dialogsLoading by remember { mutableStateOf(false) }
    var messengerError by remember { mutableStateOf<String?>(null) }
    var messengerConnection by remember { mutableStateOf("idle") }
    var activeDialog by remember { mutableStateOf<PubChatApi.DialogSummary?>(null) }
    var dmPrivacyExpanded by remember(activeDialog?.partnerUid) { mutableStateOf(false) }
    var conversations by remember { mutableStateOf<Map<String, List<PubChatApi.ChatMessage>>>(emptyMap()) }
    var e2eeDecrypted by remember { mutableStateOf<Map<String, Map<String, E2eeInboundPayload>>>(emptyMap()) }
    var e2eeReceiveError by remember { mutableStateOf<String?>(null) }
    var onlineStatuses by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    val messengerDrafts = memory.messenger
    var dmDraft by messengerDrafts.forTarget { activeDialog?.partnerUid }
    var dialogQuery by remember(state.accountUid, state.personaUid) { mutableStateOf("") }
    var unreadDialogOnly by remember(state.accountUid, state.personaUid) { mutableStateOf(false) }
    val dialogListState = rememberLazyListState()
    val dmPending = memory.dmSends.get(activeDialog?.partnerUid)
    val dmOtherBusy = remember { mutableStateMapOf<String, Boolean>() }
    val dmSending = dmPending?.sending == true || activeDialog?.partnerUid?.let { dmOtherBusy[it] == true } == true
    var durableE2eePending by remember { mutableStateOf<List<String>>(emptyList()) }
    var durableE2eeLoading by remember { mutableStateOf(false) }
    var dmEncryption by remember { mutableStateOf<MessengerEncryptionStatus?>(null) }
    var dmEncryptionLoading by remember { mutableStateOf(false) }
    var dmEncryptionError by remember { mutableStateOf<String?>(null) }
    var dmDirectoryInspection by remember { mutableStateOf<PeerDirectoryInspection?>(null) }
    var dmDirectoryMessage by remember { mutableStateOf<String?>(null) }
    var dmDirectoryBusy by remember { mutableStateOf(false) }
    var safetyDialogPeer by remember(state.accountUid) { mutableStateOf<String?>(null) }
    var dmEncryptionGeneration by remember { mutableStateOf(0) }
    var selectedMessageUid by remember { mutableStateOf<String?>(null) }
    var actionMode by remember { mutableStateOf<String?>(null) }
    var actionDraft by remember { mutableStateOf("") }
    var callPhase by remember { mutableStateOf("idle") }
    var callPeer by remember { mutableStateOf<String?>(null) }
    var callMode by remember { mutableStateOf("audio") }
    var callMuted by remember { mutableStateOf(false) }
    var callSpeaker by remember { mutableStateOf(false) }
    var callCameraEnabled by remember { mutableStateOf(true) }
    val callActivity = LocalContext.current as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    var notices by remember { mutableStateOf<List<PubChatApi.Notice>>(emptyList()) }
    var foreground by remember { mutableStateOf(true) }
    var observedSpaceReplies by remember(state.accountUid) { mutableStateOf<Set<String>?>(null) }
    var activeReplyAlert by remember(state.accountUid) { mutableStateOf<PubChatApi.Notice?>(null) }
    val liveSection by rememberUpdatedState(section)
    val liveSpaceUid by rememberUpdatedState(activeSpace?.uid)
    SideEffect {
        AppVisibleSpace.spaceUid = if (section == AppSection.SPACE) activeSpace?.uid else null
    }
    var noticesLoading by remember { mutableStateOf(false) }
    var noticesError by remember { mutableStateOf<String?>(null) }
    var birthdayRemindersEnabled by remember { mutableStateOf(false) }
    var birthdayRemindersBusy by remember { mutableStateOf(false) }
    var birthdayRemindersError by remember { mutableStateOf<String?>(null) }

    fun isActiveDialog(peer: String): Boolean =
        shellAlive.get() && section == AppSection.MESSENGER_CHAT && activeDialog?.partnerUid == peer

    fun closeMessengerForNavigation() {
        memory.dmSends.disconnectPlain()
        controller.closeMessenger()
    }

    fun closeSpaceForNavigation() {
        activeSpace?.uid?.let { uid ->
            memory.roomSends[uid]?.takeIf { it.status == "sending" }?.let {
                memory.roomSends[uid] = it.copy(status = "uncertain")
            }
        }
        controller.closeSpace()
    }

    DisposableEffect(controller, lifecycleOwner) {
        shellAlive.set(true)
        val onStatus: (String, String?, String) -> Unit = { phase, peer, mode ->
            callPhase = phase
            if (peer != null) callPeer = peer
            if (phase == "incoming" || phase == "outgoing") { callSpeaker = mode == "video"; callCameraEnabled = true; callMuted = false }
            callMode = mode
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    foreground = true
                    AppVisibleSpace.foreground = true
                    controller.setForeground(true)
                    controller.connectCalls(onStatus)
                }
                Lifecycle.Event.ON_STOP -> {
                    foreground = false
                    AppVisibleSpace.foreground = false
                    controller.setForeground(false)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        AppVisibleSpace.foreground = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        foreground = AppVisibleSpace.foreground
        controller.connectCalls(onStatus)
        onDispose {
            shellAlive.set(false)
            AppVisibleSpace.foreground = false
            AppVisibleSpace.spaceUid = null
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.disconnectCalls()
            closeSpaceForNavigation()
            closeMessengerForNavigation()
        }
    }

    // Durable inbox is the foreground fallback if FCM is unavailable or a
    // device delays Firebase delivery. Keep polling read-only, lifecycle-scoped,
    // and do not show an old unread notification as if it just arrived.
    fun acceptNotificationSnapshot(items: List<PubChatApi.Notice>, error: String?) {
        if (error != null) return
        notices = items
        val replyItems = items.filter { it.kind == "space_reply" }
        val previous = observedSpaceReplies
        if (previous != null) {
            val fresh = foregroundSpaceReplyCandidate(
                items, previous, liveSpaceUid,
                viewingRoom = liveSection == AppSection.SPACE,
                viewingActivity = liveSection == AppSection.NOTIFICATIONS,
            )
            if (fresh != null) activeReplyAlert = fresh
        }
        observedSpaceReplies = (previous.orEmpty().toList() + replyItems.map { it.uid })
            .takeLast(200).toSet()
    }

    LaunchedEffect(controller, state.accountUid, foreground) {
        if (!foreground) return@LaunchedEffect
        while (isActive) {
            controller.pollNotifications { items, error ->
                if (isActive) acceptNotificationSnapshot(items, error)
            }
            delay(15_000L)
        }
    }

    LaunchedEffect(activeReplyAlert?.uid) {
        if (activeReplyAlert != null) {
            delay(8_000L)
            activeReplyAlert = null
        }
    }

    // Reading the quoted conversation should clear its personal alerts,
    // not leave a stale Activity badge after the user already saw the reply.
    LaunchedEffect(section, activeSpace?.uid, notices) {
        val roomUid = activeSpace?.uid
        if (section == AppSection.SPACE && roomUid != null) {
            val received = notices.filter { it.kind == "space_reply" && !it.read && it.targetUid == roomUid }
            if (received.isNotEmpty()) {
                val ids = received.map { it.uid }.toSet()
                notices = notices.map { if (it.uid in ids) it.copy(read = true) else it }
                received.forEach { item -> controller.markNotificationRead(item.uid) { /* Retry on next refresh */ } }
            }
        }
    }

    fun loadNotices() {
        controller.loadBirthdayRemindersPreference { enabled, error ->
            if (enabled != null) birthdayRemindersEnabled = enabled
            birthdayRemindersError = error
        }
        noticesLoading = true
        controller.loadNotifications { loaded, error ->
            notices = loaded
            noticesError = error
            noticesLoading = false
        }
    }

    fun reloadPersonRelationship(accountUid: String) {
        personRelationLoading = true
        personRelationError = null
        controller.loadRelationship(accountUid) { relation, error ->
            if (person?.accountUid == accountUid) {
                personRelationship = relation
                personRelationError = error
                personRelationLoading = false
            }
        }
    }

    fun applyPersonRelation(
        action: (String, PubChatApi.SocialRelationship, (PubChatApi.SocialRelationship?, String?) -> Unit) -> Unit,
    ) {
        val uid = person?.accountUid ?: return
        val relation = personRelationship ?: return
        if (personRelationBusy || personRelationLoading) return
        personRelationBusy = true
        personRelationError = null
        action(uid, relation) { updated, error ->
            if (person?.accountUid == uid) {
                personRelationBusy = false
                if (updated != null) personRelationship = updated
                else personRelationError = error ?: "Не удалось обновить связь"
            }
        }
    }

    fun loadFriendships(append: Boolean = false) {
        if (append && (friendshipLoading || friendshipLoadingMore)) return
        val selected = friendshipTab
        val generation = ++friendshipGeneration
        if (append) friendshipLoadingMore = true else {
            friendshipLoading = true
            friendshipRows = emptyList()
            friendshipTotal = 0
            friendshipError = null
        }
        val offset = if (append) friendshipRows.size else 0
        controller.loadFriendships(selected, offset) { page, error ->
            if (generation == friendshipGeneration && selected == friendshipTab) {
                friendshipLoading = false
                friendshipLoadingMore = false
                if (page != null) {
                    friendshipRows = if (append) {
                        val known = friendshipRows.map { it.accountUid }.toSet()
                        friendshipRows + page.rows.filterNot { it.accountUid in known }
                    } else page.rows
                    friendshipTotal = page.total
                    friendshipError = null
                } else friendshipError = error ?: "Не удалось загрузить список"
            }
        }
    }

    fun friendshipAction(accountUid: String, action: String) {
        if (friendshipBusyUid != null) return
        friendshipBusyUid = accountUid
        friendshipError = null
        controller.friendAction(accountUid, action) { relationship, error ->
            friendshipBusyUid = null
            if (relationship != null && error == null) loadFriendships()
            else friendshipError = error ?: "Не удалось обработать заявку"
        }
    }

    fun setBirthdayReminders(enabled: Boolean) {
        if (birthdayRemindersBusy) return
        birthdayRemindersBusy = true
        birthdayRemindersError = null
        controller.setBirthdayRemindersPreference(enabled) { saved, error ->
            birthdayRemindersBusy = false
            if (saved != null) {
                birthdayRemindersEnabled = saved
                loadNotices()
            } else birthdayRemindersError = error ?: "Не удалось обновить настройку"
        }
    }

    fun loadPeople() {
        peopleLoading = true
        peopleError = null
        controller.loadPeople(search, peopleIntent.takeUnless { it == "all" }, peopleAvailableNow) { result, error ->
            // A transient refresh failure must not erase the last visible directory.
            if (error == null) people = result
            peopleError = error
            peopleLoading = false
        }
    }

    fun loadAvailability() {
        controller.loadSocialAvailability { loaded, error ->
            myAvailability = loaded
            availabilityError = error
        }
    }

    fun setAvailability(intent: String, duration: Int, note: String) {
        if (availabilityBusy) return
        availabilityBusy = true
        availabilityError = null
        controller.updateSocialAvailability(intent, duration, note) { loaded, error ->
            availabilityBusy = false
            if (error != null) availabilityError = error
            else { myAvailability = loaded; loadPeople() }
        }
    }

    fun clearAvailability() {
        if (availabilityBusy) return
        availabilityBusy = true
        controller.clearSocialAvailability { error ->
            availabilityBusy = false
            if (error != null) availabilityError = error
            else { myAvailability = null; loadPeople() }
        }
    }

    fun roomLocalMessage(pending: RoomPendingSend) = PubChatApi.ChatMessage(
        uid = "local:${pending.frontId}", frontId = pending.frontId, content = pending.text,
        senderUid = state.accountUid, senderName = state.displayName,
        createdAt = pending.createdAt, contentType = "text",
        replyToUid = pending.replyUid, replyContent = pending.replyContent,
        replySenderName = pending.replySenderName, deliveryState = pending.status,
    )

    fun confirmRoom(pending: RoomPendingSend) {
        if (memory.roomSends[pending.roomUid]?.frontId != pending.frontId) return
        val cleared = pending.draftSnapshot?.let { roomDrafts.clearIfUnchanged(pending.roomUid, it) } == true
        memory.roomSends.remove(pending.roomUid)
        if (shellAlive.get() && activeSpace?.uid == pending.roomUid && section == AppSection.SPACE) {
            if (cleared && roomReply?.uid == pending.replyUid) roomReply = null
            chatError = null
        }
    }

    fun failRoom(roomUid: String, frontId: String, failure: SendFailure, attempt: Int? = null) {
        val current = memory.roomSends[roomUid]?.takeIf { it.frontId == frontId } ?: return
        val updated = current.fail(failure, attempt) ?: return
        memory.roomSends[roomUid] = updated
        if (shellAlive.get() && activeSpace?.uid == roomUid && section == AppSection.SPACE) {
            messages = messages.map { item ->
                if (item.frontId == frontId && item.uid.startsWith("local:"))
                    item.copy(deliveryState = updated.status) else item
            }
            chatError = failure.message
        }
    }

    fun openSpace(space: PubChatApi.SpaceSummary) {
        closeSpaceForNavigation()
        roomReply = null
        showRoomPanel = false
        closeMessengerForNavigation()
        section = AppSection.SPACE
        activeSpace = space
        messages = memory.roomSends[space.uid]?.let { listOf(roomLocalMessage(it)) }.orEmpty()
        chatError = null
        connection = "connecting"
        controller.openSpace(
            space.uid,
            onReady = { if (activeSpace?.uid == space.uid) activeSpace = it },
            onInitialMessages = { history ->
                if (activeSpace?.uid == space.uid) {
                    val unsaved = messages.filter { it.uid.startsWith("local:") }
                    messages = history + unsaved.filterNot { local -> history.any { isSameMessage(it, local) } }
                    memory.roomSends[space.uid]?.let { pending ->
                        if (history.any { it.senderUid == state.accountUid && it.frontId == pending.frontId }) confirmRoom(pending)
                    }
                }
            },
            onMessage = { incoming ->
                if (activeSpace?.uid == space.uid) messages = mergeMessage(messages, incoming)
                val pending = memory.roomSends[space.uid]
                if (pending != null && incoming.senderUid == state.accountUid &&
                    incoming.frontId == pending.frontId && !incoming.uid.startsWith("local:")) confirmRoom(pending)
            },
            onConnection = {
                if (activeSpace?.uid == space.uid) connection = it
                if (it == "disconnected" || it == "reconnecting") {
                    memory.roomSends[space.uid]?.takeIf { it.status == "sending" }?.let { pending ->
                        failRoom(space.uid, pending.frontId, SendFailure(
                            "Соединение прервалось. Проверьте историю или повторите с тем же ID."), pending.attempt)
                    }
                }
            },
            onError = { if (activeSpace?.uid == space.uid) chatError = it },
            onSendFailed = { frontId, failure ->
                if (memory.roomSends[space.uid]?.frontId == frontId) failRoom(space.uid, frontId, failure)
                else if (activeSpace?.uid == space.uid) chatError = failure.message
            },
        )
    }

    fun sendPendingRoom(pending: RoomPendingSend) {
        if (activeSpace?.uid != pending.roomUid) return
        val current = memory.roomSends[pending.roomUid]?.takeIf { it.frontId == pending.frontId } ?: return
        if (connection != "connected") {
            if (current.attempt == 0) failRoom(current.roomUid, current.frontId,
                SendFailure("Соединение ещё не готово. Сообщение не отправлено.", true, notDispatched = true), current.attempt)
            return
        }
        // The initial optimistic record has attempt 0. Never double-dispatch an active attempt.
        if (current.retryBlocked || (current.attempt > 0 && current.status == "sending")) return
        val started = current.begin()
        memory.roomSends[pending.roomUid] = started
        val attempt = started.attempt
        messages = messages.map { item ->
            if (item.frontId == pending.frontId && item.uid.startsWith("local:"))
                item.copy(deliveryState = "sending") else item
        }
        sendScope.launch {
            delay(25_000)
            if (memory.roomSends[pending.roomUid]?.status == "sending")
                failRoom(pending.roomUid, pending.frontId, SendFailure(
                    "Нет подтверждения сервера. Проверьте историю или повторите с тем же ID."), attempt)
        }
        if (pending.replyUid != null) {
            controller.replyRoomMessage(pending.replyUid, pending.text, pending.frontId) { saved, failure ->
                if (saved != null && saved.frontId == pending.frontId && saved.senderUid == state.accountUid) {
                    if (shellAlive.get() && activeSpace?.uid == pending.roomUid) messages = mergeMessage(messages, saved)
                    confirmRoom(pending)
                } else failRoom(pending.roomUid, pending.frontId,
                    failure ?: SendFailure("Ответ не подтверждён сервером"), attempt)
            }
        } else {
            val failure = dispatchSpaceText {
                controller.sendSpaceMessage(pending.text, state.accountUid, state.displayName, frontId = pending.frontId)
            }
            if (failure != null) failRoom(pending.roomUid, pending.frontId, failure, attempt)
            else chatError = null
        }
    }

    fun decryptDialogMessages(peerUid: String, items: List<PubChatApi.ChatMessage>) {
        val cacheKey = state.accountUid + ":" + peerUid
        val remaining = items.filter { it.contentType == "e2ee" &&
            it.senderUid == peerUid && e2eeDecrypted[cacheKey]?.containsKey(it.uid) != true }
        if (remaining.isEmpty()) return
        val owner = state.accountUid
        controller.decryptMessengerHistory(owner, peerUid, remaining) { decoded, failure ->
            if (state.accountUid == owner) {
                if (decoded.isNotEmpty()) {
                    e2eeDecrypted = e2eeDecrypted + (cacheKey to
                        (e2eeDecrypted[cacheKey].orEmpty() + decoded))
                    if (isActiveDialog(peerUid)) decoded.keys.forEach { uid ->
                        controller.markPrivateRead(uid)
                    }
                }
                if (isActiveDialog(peerUid)) e2eeReceiveError = failure
            }
        }
    }

    fun connectMessenger(peerUid: String? = activeDialog?.partnerUid) {
        memory.dmSends.disconnectPlain()
        controller.connectMessenger(
            activePeerUid = peerUid,
            dialogUids = dialogs.map { it.partnerUid },
            currentAccountUid = state.accountUid,
            onConversation = { uid, incoming ->
                conversations = conversations + (uid to incoming)
                val pending = memory.dmSends.get(uid)
                if (pending != null && incoming.any { it.senderUid == state.accountUid && it.frontId == pending.frontId }) {
                    if (memory.dmSends.confirm(pending.frontId, uid, messengerDrafts) && isActiveDialog(uid)) messengerError = null
                }
                decryptDialogMessages(uid, incoming)
                if (isActiveDialog(uid)) incoming.filter { it.contentType != "e2ee" && it.senderUid != state.accountUid && !it.isRead }.forEach { controller.markPrivateRead(it.uid) }
            },
            onMessage = { uid, incoming ->
                val previous = conversations[uid].orEmpty()
                val duplicate = previous.any { isSameMessage(it, incoming) }
                conversations = conversations + (uid to mergeMessage(previous, incoming))
                if (incoming.contentType == "e2ee") decryptDialogMessages(uid, listOf(incoming))
                val own = incoming.senderUid == state.accountUid
                if (incoming.contentType != "e2ee" && isActiveDialog(uid) && !own) controller.markPrivateRead(incoming.uid)
                dialogs = dialogs.map { dialog ->
                    if (dialog.partnerUid == uid) dialog.copy(lastMessage = incoming.content,
                        unreadCount = unreadAfterMessage(dialog.unreadCount, own, isActiveDialog(uid), duplicate)) else dialog
                }
            },
            onRead = { messageUid ->
                conversations = conversations.mapValues { (_, list) -> list.map { if (it.uid == messageUid) it.copy(isRead = true) else it } }
            },
            onStatuses = { onlineStatuses = onlineStatuses + it },
            onConnection = {
                messengerConnection = it
                // Preserve the same frontId for plaintext retries after an
                // ambiguous disconnect; never silently send a fresh UUID.
                if (it == "disconnected" || it == "restricted" || it == "reconnecting") {
                    memory.dmSends.disconnectPlain()
                }
            },
            onError = { messengerError = it },
            onSendConfirmed = { frontId, peerUid ->
                if (memory.dmSends.confirm(frontId, peerUid, messengerDrafts) && isActiveDialog(peerUid)) messengerError = null
            },
            onSendFailed = { frontId, failure ->
                val pending = memory.dmSends.find(frontId)
                if (pending != null && !pending.encrypted && memory.dmSends.fail(frontId, failure)) {
                    if (isActiveDialog(pending.peerUid)) {
                        messengerError = failure.message
                        if (!failure.definitive) controller.requestConversation(pending.peerUid)
                    }
                }
            },
        )
    }

    fun loadDialogsAndConnect(openPeer: String? = null, synthetic: PubChatApi.DialogSummary? = null) {
        dialogsLoading = true
        messengerError = null
        controller.loadDialogs { loaded, error ->
            dialogsLoading = false
            messengerError = error
            // Keep existing conversations on a recoverable network failure.
            if (error == null) dialogs = if (synthetic != null && loaded.none { it.partnerUid == synthetic.partnerUid }) listOf(synthetic) + loaded else loaded
            val target = openPeer?.let { uid -> dialogs.find { it.partnerUid == uid } ?: synthetic }
            activeDialog = target
            connectMessenger(target?.partnerUid)
            if (target != null) section = AppSection.MESSENGER_CHAT
        }
    }

    fun openNotice(notice: PubChatApi.Notice) {
        controller.markNotificationRead(notice.uid) { error ->
            if (error == null) notices = notices.map { if (it.uid == notice.uid) it.copy(read = true) else it }
            else noticesError = error
        }
        if (activeReplyAlert?.uid == notice.uid) activeReplyAlert = null
        val target = notice.targetUid ?: return
        when (notice.surface) {
            "space", "room" -> {
                if (runCatching { java.util.UUID.fromString(target) }.isSuccess) {
                    openSpace(state.spaces.find { it.uid == target } ?: PubChatApi.SpaceSummary(
                        target, "Пространство", null, null, null, null, null, null
                    ))
                }
            }
            "messenger", "dm" -> loadDialogsAndConnect(target)
        }
    }

    fun openDialog(dialog: PubChatApi.DialogSummary) {
        activeDialog = dialog.copy(unreadCount = 0)
        dialogs = dialogs.map { if (it.partnerUid == dialog.partnerUid) it.copy(unreadCount = 0) else it }
        selectedMessageUid = null
        actionMode = null
        // Draft and pending frontId are scoped to this peer; do not reset on reopen.
        durableE2eePending = emptyList()
        durableE2eeLoading = true
        controller.recoverEncryptedPendingIds(state.accountUid, dialog.partnerUid) { ids, failure ->
            if (activeDialog?.partnerUid == dialog.partnerUid) {
                durableE2eePending = ids
                durableE2eeLoading = false
                if (failure != null) messengerError = failure
            }
        }
        dmDirectoryInspection = null
        dmDirectoryMessage = null
        dmDirectoryBusy = false
        e2eeReceiveError = null
        section = AppSection.MESSENGER_CHAT
        if (messengerConnection == "connected") controller.requestConversation(dialog.partnerUid) else connectMessenger(dialog.partnerUid)
    }

    fun inspectDirectory() {
        val peer = activeDialog?.partnerUid ?: return
        if (dmDirectoryBusy) return
        dmDirectoryBusy = true
        dmDirectoryInspection = null
        dmDirectoryMessage = null
        controller.inspectPeerDirectory(state.accountUid, peer) { inspection, failure ->
            if (activeDialog?.partnerUid == peer) {
                dmDirectoryBusy = false
                dmDirectoryInspection = inspection
                dmDirectoryMessage = failure ?: if (inspection?.requiresAcknowledgement == true) {
                    "Состав или ключи устройств изменились. Подтвердите, что заметили изменение. Это НЕ проверка личности."
                } else "Контрольная сумма и история каталога устройств проверены. Личность собеседника не подтверждена."
            }
        }
    }

    fun acknowledgeDirectory() {
        val peer = activeDialog?.partnerUid ?: return
        val displayed = dmDirectoryInspection?.takeIf { it.requiresAcknowledgement } ?: return
        if (dmDirectoryBusy) return
        dmDirectoryBusy = true
        controller.acknowledgePeerDirectoryChange(state.accountUid, peer, displayed) { accepted, failure ->
            if (activeDialog?.partnerUid == peer) {
                dmDirectoryBusy = false
                dmDirectoryInspection = null
                dmDirectoryMessage = if (accepted) "Изменение списка замечено и сохранено. Сверьте safety number отдельно."
                    else (failure ?: "Состав устройств изменился, обновите проверку.")
            }
        }
    }

    fun checkMessengerEncryption(peerUid: String) {
        val generation = ++dmEncryptionGeneration
        dmEncryption = null
        dmEncryptionError = null
        dmEncryptionLoading = true
        controller.loadMessengerEncryption(peerUid) { status, failure ->
            if (generation == dmEncryptionGeneration && activeDialog?.partnerUid == peerUid) {
                dmEncryption = status
                dmEncryptionError = failure
                dmEncryptionLoading = false
            }
        }
    }

    fun sendPendingMessenger(pending: PendingMessengerSend) {
        val peer = pending.peerUid
        if (!isActiveDialog(peer) || dmOtherBusy[peer] == true ||
            messengerConnection != "connected" || dmEncryptionLoading || dmEncryptionError != null) return
        val currentMode = dmEncryption?.effectiveMode == ru.pubchat.app.core.network.ConversationEffectiveMode.E2EE
        val ready = if (currentMode) dmEncryption?.cryptoReady == true else dmEncryption?.canUseLegacyTransport == true
        if (!ready || currentMode != pending.encrypted || durableE2eeLoading || durableE2eePending.isNotEmpty()) {
            messengerError = "Сначала подтвердите текущую политику и незавершённые защищённые отправки."
            return
        }
        if (memory.dmSends.get(peer)?.sending == true || !memory.dmSends.begin(pending)) return
        val attempt = requireNotNull(memory.dmSends.get(peer)).attempt
        messengerError = null
        if (!pending.encrypted) sendScope.launch {
            delay(25_000)
            if (memory.dmSends.get(peer)?.sending == true &&
                memory.dmSends.uncertain(pending.frontId, attempt) && isActiveDialog(peer)) {
                messengerError = "Нет подтверждения сервера. Можно повторить с тем же ID."
            }
        }
        val completed: (Boolean, SendFailure?) -> Unit = { accepted, failure ->
            if (accepted && pending.encrypted) {
                if (memory.dmSends.confirm(pending.frontId, peer, messengerDrafts) && isActiveDialog(peer)) messengerError = null
            } else if (!accepted) {
                val result = failure ?: SendFailure("Сообщение не подтверждено")
                if (memory.dmSends.fail(pending.frontId, result, attempt) && isActiveDialog(peer)) {
                    messengerError = result.message
                    checkMessengerEncryption(peer)
                    if (pending.encrypted && memory.dmSends.get(peer)?.rejectionReason == null) {
                        durableE2eeLoading = true
                        controller.recoverEncryptedPendingIds(state.accountUid, peer) { ids, error ->
                            if (isActiveDialog(peer)) {
                                durableE2eePending = ids
                                durableE2eeLoading = false
                                if (error != null) messengerError = error
                            }
                        }
                    }
                }
            }
            // Plaintext is confirmed solely by the matching server echo/history.
        }
        if (pending.encrypted) controller.sendEncryptedPrivateMessage(
            state.accountUid, peer, pending.text, pending.frontId, completed)
        else controller.sendPrivateMessage(peer, pending.text, pending.frontId, completed)
    }

    LaunchedEffect(activeDialog?.partnerUid) {
        activeDialog?.partnerUid?.let(::checkMessengerEncryption)
    }

    LaunchedEffect(deepLink) {
        if (deepLink != null) {
            when (deepLink.kind) {
                "spaces" -> openSpace(state.spaces.find { it.uid == deepLink.uid } ?: PubChatApi.SpaceSummary(
                    deepLink.uid, "Пространство", null, null, null, null, null, null
                ))
                "messenger" -> {
                    section = AppSection.MESSENGER
                    loadDialogsAndConnect(deepLink.uid)
                }
                "inbox" -> {
                    section = AppSection.MESSENGER
                    loadDialogsAndConnect()
                }
            }
            onDeepLinkConsumed()
        }
    }

    var pendingOutgoingCall by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val outgoingCallPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        val pending = pendingOutgoingCall
        pendingOutgoingCall = null
        if (pending != null) {
            val permissions = if (pending.second)
                listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
            else listOf(Manifest.permission.RECORD_AUDIO)
            if (permissions.all { granted[it] == true ||
                    callActivity?.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
                controller.startCall(pending.first, pending.second)
            } else {
                messengerError = "Для звонка необходимо разрешить доступ к микрофону" +
                    if (pending.second) " и камере." else "."
            }
        }
    }

    fun startOutgoingCall(peer: String, video: Boolean) {
        val activity = callActivity ?: run {
            messengerError = "Невозможно запросить разрешения на звонок"
            return
        }
        val needed = if (video) listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
            else listOf(Manifest.permission.RECORD_AUDIO)
        val missing = needed.filter { activity.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) controller.startCall(peer, video)
        else {
            pendingOutgoingCall = peer to video
            outgoingCallPermissionLauncher.launch(missing.toTypedArray())
        }
    }

    var pendingIncomingPermission by remember(state.accountUid) { mutableStateOf<IncomingCallPermissionRequest?>(null) }
    var incomingPermissionError by remember(state.accountUid, controller.pendingCallUid(), callPeer, callMode) { mutableStateOf<String?>(null) }
    val incomingPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        val pending = pendingIncomingPermission
        pendingIncomingPermission = null
        if (pending != null) {
            fun grantedPermission(permission: String) = granted[permission] == true ||
                callActivity?.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
            when (incomingPermissionDecision(pending, state.accountUid, controller.pendingCallUid(),
                callMode == "video", foreground && callPhase == "incoming",
                grantedPermission(Manifest.permission.RECORD_AUDIO), grantedPermission(Manifest.permission.CAMERA))) {
                IncomingPermissionDecision.ACCEPT -> controller.acceptCall(pending.callUid)
                IncomingPermissionDecision.DENIED -> incomingPermissionError =
                    "Для ответа необходим доступ к микрофону" + if (pending.video) " и камере." else "."
                IncomingPermissionDecision.STALE -> Unit // Never answer a replacement or ended call.
            }
        }
    }

    fun answerIncoming(expectedUid: String?) {
        val activity = callActivity ?: run { incomingPermissionError = "Не удалось запросить разрешения на звонок"; return }
        if (!foreground || callPhase != "incoming" || expectedUid == null || !controller.isPendingCall(expectedUid) ||
            pendingIncomingPermission != null || pendingOutgoingCall != null) return
        val video = callMode == "video"
        incomingPermissionError = null
        val needed = if (video) listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
            else listOf(Manifest.permission.RECORD_AUDIO)
        val missing = needed.filter { activity.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) controller.acceptCall(expectedUid)
        else {
            pendingIncomingPermission = IncomingCallPermissionRequest(state.accountUid, expectedUid, video)
            runCatching { incomingPermissionLauncher.launch(missing.toTypedArray()) }.onFailure {
                pendingIncomingPermission = null
                incomingPermissionError = "Не удалось запросить разрешения на звонок"
            }
        }
    }

    LaunchedEffect(incomingAction, callPhase, callPeer, foreground) {
        val pending = incomingAction ?: return@LaunchedEffect
        if (callPhase != "incoming" || !foreground) return@LaunchedEffect
        // The notification must still correspond to the fresh authenticated offer.
        if (!controller.isPendingCall(pending.callUid)) {
            onCallActionConsumed()
            return@LaunchedEffect
        }
        when (pending.kind) {
            "decline" -> { controller.endCall(decline = true); onCallActionConsumed() }
            "answer" -> { answerIncoming(pending.callUid); onCallActionConsumed() }
        }
    }

    if (shouldShowCallDialog(callPhase, callPeer)) {
        AlertDialog(
            onDismissRequest = { if (callPhase == "error" || callPhase == "disconnected") { controller.endCall(); callPhase = "idle" } },
            title = { Text(if (callMode == "video") "Видеозвонок PubChat" else "Голосовой звонок PubChat") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Участник: ${callPeer ?: "PubChat"}")
                    Text(when (callPhase) {
                        "incoming" -> "Входящий вызов"
                        "outgoing" -> "Вызываем…"
                        "connecting" -> "Соединяем…"
                        "reconnecting" -> "Восстанавливаем соединение…"
                        "active" -> "На связи · WebRTC DTLS-SRTP"
                        "error", "disconnected" -> "Не удалось установить соединение"
                        else -> "Подключение…"
                    })
                    if (callPhase == "incoming") incomingPermissionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Text("Медиа шифруется транспортом WebRTC. Проверенного E2EE звонка пока нет.",
                        style = MaterialTheme.typography.bodySmall)
                    if (callMode == "video" && callPhase in listOf("connecting", "video_track", "active")) {
                        val eglContext = controller.callVideoContext()
                        if (eglContext != null) {
                            val androidContext = LocalContext.current
                            val renderer = remember(eglContext) {
                                org.webrtc.SurfaceViewRenderer(androidContext).apply {
                                    init(eglContext, null)
                                    setMirror(false)
                                }
                            }
                            DisposableEffect(renderer) {
                                controller.attachRemoteVideo(renderer)
                                onDispose {
                                    controller.detachRemoteVideo(renderer)
                                    renderer.release()
                                }
                            }
                            AndroidView(factory = { renderer }, modifier = Modifier.fillMaxWidth().height(200.dp))
                        }
                    }
                    if (callPhase == "active" || callPhase == "video_track") {
                        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { callMuted = !callMuted; controller.setCallMuted(callMuted) }) {
                                Text(if (callMuted) "Включить микрофон" else "Выключить микрофон")
                            }
                            TextButton(onClick = { callSpeaker = !callSpeaker; controller.setCallSpeaker(callSpeaker) }) {
                                Text(if (callSpeaker) "Разговорный" else "Динамик")
                            }
                            if (callMode == "video") TextButton(onClick = { callCameraEnabled = !callCameraEnabled; controller.setCallCamera(callCameraEnabled) }) {
                                Text(if (callCameraEnabled) "Выключить камеру" else "Включить камеру")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (callPhase == "incoming") {
                    TextButton(onClick = { answerIncoming(controller.pendingCallUid()) },
                        enabled = pendingIncomingPermission == null && pendingOutgoingCall == null) {
                        Text(if (pendingIncomingPermission != null) "Проверяем разрешения…" else "Ответить")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { controller.endCall(decline = callPhase == "incoming"); callPhase = "idle" }) {
                    Text(if (callPhase == "incoming") "Отклонить" else "Завершить")
                }
            },
        )
    }

    fun navigateBack() {
        val destination = appBackDestination(section, personReturnSection) ?: return
        if (section == AppSection.MESSENGER_CHAT && selectedMessageUid != null) {
            selectedMessageUid = null
            actionMode = null
            actionDraft = ""
            return
        }
        when (section) {
            AppSection.SPACE -> { closeSpaceForNavigation(); activeSpace = null }
            AppSection.PERSON -> if (destination == AppSection.FRIENDSHIPS) loadFriendships()
            AppSection.MESSENGER_CHAT -> activeDialog = null
            else -> Unit
        }
        section = destination
    }
    NestedBackHandler(enabled = appBackDestination(section, personReturnSection) != null && !showRoomPanel) {
        navigateBack()
    }
    reportTarget?.let { target ->
        ru.pubchat.app.ui.components.MessageReportDialog(state.accountUid, target, controller) { reportTarget = null }
    }
    val canCompareSafety = section == AppSection.MESSENGER_CHAT &&
        ru.pubchat.app.ui.components.safetyNumberUiAvailable(dmEncryption, dmEncryptionLoading, dmEncryptionError,
            dmDirectoryInspection?.requiresAcknowledgement == true) && !dmDirectoryBusy
    LaunchedEffect(canCompareSafety, activeDialog?.partnerUid) {
        if (!canCompareSafety || safetyDialogPeer != activeDialog?.partnerUid) safetyDialogPeer = null
    }
    safetyDialogPeer?.takeIf { canCompareSafety && it == activeDialog?.partnerUid }?.let { peer ->
        ru.pubchat.app.ui.components.SafetyNumberDialog(state.accountUid, peer,
            load = { done -> controller.loadPeerSafetyNumbers(state.accountUid, peer, done) },
            onDismiss = { safetyDialogPeer = null })
    }
    if (showRoomPanel) activeSpace?.let { space ->
        RoomControlPanel(space, state.accountUid, controller,
            onClose = { showRoomPanel = false },
            onChanged = { activeSpace = it },
            onLeft = { showRoomPanel = false; closeSpaceForNavigation(); activeSpace = null; section = AppSection.SPACES; controller.reload(state, onState) })
    }

    Scaffold(
        topBar = {
            val backAvailable = appBackDestination(section, personReturnSection) != null
            PubChatSectionHeader(
                title = when (section) {
                    AppSection.SPACES -> "Пространства"
                    AppSection.PEOPLE -> "Люди"
                    AppSection.FRIENDSHIPS -> "Друзья и заявки"
                    AppSection.MESSENGER -> "Чаты"
                    AppSection.NOTIFICATIONS -> "Активность"
                    AppSection.PROFILE -> "Профиль"
                    AppSection.PERSON -> person?.displayName ?: "Образ"
                    AppSection.SPACE -> activeSpace?.name ?: "Пространство"
                    AppSection.MESSENGER_CHAT -> activeDialog?.displayName ?: "Разговор"
                },
                subtitle = when (section) {
                    AppSection.SPACE -> "● ${connectionLabel(connection)}"
                    AppSection.MESSENGER -> connectionLabel(messengerConnection)
                    AppSection.MESSENGER_CHAT -> listOfNotNull(connectionLabel(messengerConnection),
                        activeDialog?.handle?.let { "@$it" }).joinToString(" · ")
                    else -> "@${state.handle}"
                },
                connected = (section == AppSection.SPACE && connection == "connected") ||
                    (section == AppSection.MESSENGER_CHAT && messengerConnection == "connected"),
                backLabel = if (section == AppSection.SPACE) "К списку пространств" else "Назад",
                onBack = if (backAvailable) ::navigateBack else null,
                showInfo = section == AppSection.SPACE,
                onInfo = if (section == AppSection.SPACE && activeSpace != null) { { showRoomPanel = true } } else null,
                onLogout = if (section == AppSection.PROFILE) { { controller.logout(onState) } } else null,
                onCall = if (section == AppSection.MESSENGER_CHAT) ({ video ->
                    activeDialog?.partnerUid?.let { startOutgoingCall(it, video) }
                }) else null,
                callsEnabled = activeDialog != null && messengerConnection == "connected",
                privacy = if (section == AppSection.MESSENGER_CHAT)
                    messengerPrivacyHeader(dmEncryption, dmEncryptionLoading, dmEncryptionError) else null,
                privacyExpanded = dmPrivacyExpanded,
                onPrivacyToggle = if (section == AppSection.MESSENGER_CHAT) ({ dmPrivacyExpanded = !dmPrivacyExpanded }) else null,
            )
        },
        bottomBar = {
            if (section !in listOf(AppSection.SPACE, AppSection.PERSON, AppSection.MESSENGER_CHAT)) {
                RootChatNavigation(section, notices.count { !it.read }) { destination ->
                    when (destination) {
                        AppSection.SPACES -> { closeMessengerForNavigation(); section = AppSection.SPACES }
                        AppSection.PEOPLE -> { closeMessengerForNavigation(); section = AppSection.PEOPLE; loadPeople(); loadAvailability() }
                        AppSection.MESSENGER -> { section = AppSection.MESSENGER; loadDialogsAndConnect() }
                        AppSection.NOTIFICATIONS -> { closeMessengerForNavigation(); section = AppSection.NOTIFICATIONS; loadNotices() }
                        AppSection.PROFILE -> { closeMessengerForNavigation(); section = AppSection.PROFILE }
                        else -> Unit
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.chatViewportInsets(padding).pubChatBackdrop()) {
            Crossfade(targetState = section, animationSpec = tween(180), label = "Разделы PubChat") { visibleSection ->
              when (visibleSection) {
                AppSection.SPACES -> SpacesContent(state, controller, onState, ::openSpace)
                AppSection.PEOPLE -> PeopleContent(
                    people, peopleLoading, peopleError, search, { search = it },
                    peopleIntent, peopleAvailableNow,
                    onIntentChange = { peopleIntent = it; loadPeople() },
                    onAvailableChange = { peopleAvailableNow = it; loadPeople() },
                    availability = myAvailability,
                    availabilityBusy = availabilityBusy,
                    availabilityError = availabilityError,
                    onSaveAvailability = ::setAvailability,
                    onClearAvailability = ::clearAvailability,
                    onSearch = ::loadPeople,
                    onFriendships = { section = AppSection.FRIENDSHIPS; loadFriendships() },
                ) { selected ->
                    personReturnSection = AppSection.PEOPLE
                    personRelationship = null
                    personRelationError = null
                    controller.loadProfile(selected.accountUid) { loaded, error ->
                        if (loaded != null) {
                            person = loaded
                            section = AppSection.PERSON
                            reloadPersonRelationship(loaded.accountUid)
                        } else peopleError = error
                    }
                }
                AppSection.FRIENDSHIPS -> FriendshipHubContent(
                    tab = friendshipTab,
                    rows = friendshipRows,
                    total = friendshipTotal,
                    loading = friendshipLoading,
                    loadingMore = friendshipLoadingMore,
                    error = friendshipError,
                    busyUid = friendshipBusyUid,
                    onTab = { selected ->
                        if (selected != friendshipTab) {
                            friendshipTab = selected
                            loadFriendships()
                        }
                    },
                    onReload = { loadFriendships() },
                    onMore = { loadFriendships(append = true) },
                    onOpen = { row ->
                        personReturnSection = AppSection.FRIENDSHIPS
                        personRelationship = null
                        personRelationError = null
                        controller.loadProfile(row.accountUid) { loaded, error ->
                            if (loaded != null) {
                                person = loaded
                                section = AppSection.PERSON
                                reloadPersonRelationship(loaded.accountUid)
                            } else friendshipError = error
                        }
                    },
                    onAction = ::friendshipAction,
                )
                AppSection.MESSENGER -> MessengerListContent(dialogs, dialogsLoading, messengerError, onlineStatuses,
                    query = dialogQuery, onQuery = { dialogQuery = it }, unreadOnly = unreadDialogOnly,
                    onUnreadOnly = { unreadDialogOnly = it }, listState = dialogListState, onOpen = ::openDialog, onReload = { loadDialogsAndConnect() })
                AppSection.NOTIFICATIONS -> NotificationContent(
                    notices = notices,
                    loading = noticesLoading,
                    error = noticesError,
                    onReload = ::loadNotices,
                    onOpen = ::openNotice,
                    onReadAll = {
                        controller.markAllNotificationsRead { error ->
                            if (error == null) notices = notices.map { it.copy(read = true) }
                            else noticesError = error
                        }
                    },
                    birthdayEnabled = birthdayRemindersEnabled,
                    birthdayBusy = birthdayRemindersBusy,
                    birthdayError = birthdayRemindersError,
                    onBirthdayToggle = ::setBirthdayReminders,
                )
                AppSection.PROFILE -> ru.pubchat.app.ui.components.ProfilePanel(state, controller, onState)
                AppSection.PERSON -> PersonContent(
                    person = person,
                    relationship = personRelationship,
                    loading = personRelationLoading,
                    busy = personRelationBusy,
                    error = personRelationError,
                    onReload = { person?.accountUid?.let(::reloadPersonRelationship) },
                    onFollow = {
                        applyPersonRelation { uid, relation, done ->
                            controller.setFollowing(uid, relation.following, done)
                        }
                    },
                    onFriendAction = { action ->
                        applyPersonRelation { uid, _, done -> controller.friendAction(uid, action, done) }
                    },
                    onBlock = {
                        applyPersonRelation { uid, relation, done ->
                            controller.setBlocked(uid, relation.blockedByMe, done)
                        }
                    },
                    onMessage = { target ->
                        val synthetic = PubChatApi.DialogSummary(target.accountUid, target.displayName, target.handle, target.avatar, null, null, 0)
                        loadDialogsAndConnect(target.accountUid, synthetic)
                    },
                )
                AppSection.SPACE -> SpaceChatContent(activeSpace, messages, state.accountUid, connection, chatError, draft, { draft = it },
                    reply = roomReply, sending = roomPending?.status == "sending",
                    onReply = { roomReply = it }, onCancelReply = { roomReply = null },
                    onAttach = { uri -> controller.sendSpaceAttachment(uri, state.accountUid, state.displayName) { error -> chatError = error } },
                    onVoiceNote = { file -> controller.sendSpaceVoiceNote(file, state.accountUid, state.displayName) { error -> chatError = error } },
                    onVoiceError = { error -> chatError = error },
                    onReport = { target -> reportTarget = target },
                    onSaveAttachment = { attachment, destination, done ->
                        controller.saveAttachment(attachment, destination, done)
                    },
                    onPreviewAttachment = { attachment, done ->
                        controller.previewAttachment(attachment, done)
                    },
                    onRetryPending = roomPending?.takeIf { !it.retryBlocked && it.status in setOf("uncertain", "rejected") }?.let { captured ->
                        { sendPendingRoom(captured) }
                    },
                    rejectedSendReason = roomPending?.rejectionReason,
                    onDismissRejectedSend = roomPending?.takeIf { it.canDismiss }?.let { captured ->
                        {
                            val uid = captured.roomUid
                            val current = memory.roomSends[uid]
                            if (current != null && current.frontId == captured.frontId && current.canDismiss) {
                                memory.roomSends.remove(uid)
                                if (activeSpace?.uid == uid) {
                                    messages = messages.filterNot { it.uid == "local:${captured.frontId}" }
                                    chatError = null
                                }
                            }
                        }
                    },
                    onSend = send@{
                        val spaceUid = activeSpace?.uid ?: return@send
                        val sentDraft = roomDrafts.snapshot(spaceUid)
                        if (sentDraft.text.isBlank()) return@send
                        if (memory.roomSends[spaceUid] != null) {
                            chatError = "Сначала завершите предыдущую отправку; новый черновик сохранён."
                            return@send
                        }
                        val frontId = java.util.UUID.randomUUID().toString()
                        val pending = RoomPendingSend(
                            frontId = frontId, roomUid = spaceUid,
                            text = sentDraft.text.trim(), replyUid = roomReply?.uid,
                            draftSnapshot = sentDraft, replyContent = roomReply?.content,
                            replySenderName = roomReply?.senderName,
                        )
                        memory.roomSends[spaceUid] = pending
                        messages = mergeMessage(messages, roomLocalMessage(pending))
                        sendPendingRoom(pending)
                    }
                )
                AppSection.MESSENGER_CHAT -> MessengerChatContent(
                    dialog = activeDialog,
                    onReport = { target -> reportTarget = target },
                    messages = conversations[activeDialog?.partnerUid].orEmpty(),
                    decryptedE2ee = e2eeDecrypted[state.accountUid + ":" + activeDialog?.partnerUid].orEmpty(),
                    onEncryptedPreview = { attachment, done ->
                        controller.previewEncryptedAttachment(attachment, done)
                    },
                    e2eeReceiveError = e2eeReceiveError,
                    onRetryE2ee = { activeDialog?.partnerUid?.let { uid ->
                        decryptDialogMessages(uid, conversations[uid].orEmpty())
                    } },
                    pendingEncryptedIds = durableE2eePending,
                    pendingEncryptedLoading = durableE2eeLoading,
                    onRetryPendingEncrypted = { frontId ->
                        val peerUid = activeDialog?.partnerUid
                        if (peerUid != null && !dmSending) {
                            dmOtherBusy[peerUid] = true
                            controller.sendEncryptedPrivateMessage(state.accountUid, peerUid, "", frontId) { accepted, failure ->
                                dmOtherBusy.remove(peerUid)
                                if (accepted) memory.dmSends.confirm(frontId, peerUid, messengerDrafts)
                                if (isActiveDialog(peerUid)) {
                                    if (accepted) {
                                        durableE2eePending = durableE2eePending - frontId
                                        messengerError = null
                                    } else messengerError = failure?.message ?: "Подтверждение E2EE пока не получено"
                                }
                            }
                        }
                    },
                    currentAccountUid = state.accountUid,
                    connection = messengerConnection,
                    error = messengerError,
                    encryption = dmEncryption,
                    encryptionLoading = dmEncryptionLoading,
                    encryptionError = dmEncryptionError,
                    privacyExpanded = dmPrivacyExpanded,
                    onClosePrivacy = { dmPrivacyExpanded = false },
                    sending = dmSending,
                    onEncryptionRetry = { activeDialog?.partnerUid?.let(::checkMessengerEncryption) },
                    directoryStatus = dmDirectoryMessage,
                    directoryBusy = dmDirectoryBusy,
                    directoryChanged = dmDirectoryInspection?.requiresAcknowledgement == true,
                    onCheckDirectory = ::inspectDirectory,
                    onAcknowledgeDirectory = ::acknowledgeDirectory,
                    onCompareSafetyNumbers = { if (canCompareSafety) safetyDialogPeer = activeDialog?.partnerUid },
                    onSaveAttachment = { attachment, destination, done ->
                        controller.saveAttachment(attachment, destination, done)
                    },
                    onPreviewAttachment = { attachment, done ->
                        controller.previewAttachment(attachment, done)
                    },
                    onEncryptedAttach = { uri ->
                        val peer = activeDialog?.partnerUid
                        if (peer != null && !dmSending) {
                            if (durableE2eeLoading || durableE2eePending.isNotEmpty() ||
                                dmPending != null) {
                                messengerError = "Сначала завершите сохранённые E2EE-отправки."
                            } else if (dmEncryption?.effectiveMode !=
                                ru.pubchat.app.core.network.ConversationEffectiveMode.E2EE ||
                                dmEncryption?.cryptoReady != true) {
                                messengerError = "Шифрование ещё не подтверждено. Файл не отправлен."
                            } else {
                                dmOtherBusy[peer] = true
                                messengerError = null
                                val front = java.util.UUID.randomUUID().toString()
                                controller.sendEncryptedPrivateAttachment(
                                    state.accountUid, peer, uri, front) { accepted, reason ->
                                    dmOtherBusy.remove(peer)
                                    if (isActiveDialog(peer)) {
                                        messengerError = if (accepted) null else reason
                                        if (!accepted) {
                                            // Retry uses the immutable durable batch, not the file picker.
                                            controller.recoverEncryptedPendingIds(
                                                state.accountUid, peer) { ids, error ->
                                                if (isActiveDialog(peer)) {
                                                    durableE2eePending = ids
                                                    if (error != null) messengerError = error
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                    plainPending = dmPending?.takeIf { it.plainAttachment != null },
                    canSelectPlainAttachment = dmPending == null && !memory.dmSends.hasPlainAttachment(),
                    onPreparePlainAttachment = prepare@{ peer, uri ->
                        if (!isActiveDialog(peer) || dmSending || memory.dmSends.get(peer) != null ||
                            memory.dmSends.hasPlainAttachment() || dmEncryption?.canUseLegacyTransport != true ||
                            dmEncryptionLoading || dmEncryptionError != null || durableE2eeLoading || durableE2eePending.isNotEmpty()) return@prepare
                        val owner = state.accountUid
                        val generation = dmEncryptionGeneration
                        dmOtherBusy[peer] = true
                        messengerError = null
                        controller.preparePlainPrivateAttachment(owner, peer, uri) { attachment, error ->
                            dmOtherBusy.remove(peer)
                            if (isActiveDialog(peer)) {
                                if (attachment != null && generation == dmEncryptionGeneration &&
                                    dmEncryption?.canUseLegacyTransport == true && !dmEncryptionLoading && dmEncryptionError == null &&
                                    memory.dmSends.stageAttachment(PendingMessengerSend(
                                        java.util.UUID.randomUUID().toString(), peer, "", plainAttachment = attachment))) {
                                    messengerError = null
                                } else messengerError = error ?: "Диалог или режим изменился. Вложение не отправлено."
                            }
                        }
                    },
                    onSendPlainAttachment = sendFile@{
                        val peer = activeDialog?.partnerUid ?: return@sendFile
                        val pending = memory.dmSends.get(peer) ?: return@sendFile
                        val attachment = pending.plainAttachment ?: return@sendFile
                        val owner = state.accountUid
                        if (!isActiveDialog(peer) || dmSending || !attachment.matches(owner, peer) ||
                            dmEncryption?.canUseLegacyTransport != true || dmEncryptionLoading || dmEncryptionError != null ||
                            durableE2eeLoading || durableE2eePending.isNotEmpty() || !memory.dmSends.begin(pending)) return@sendFile
                        val attempt = requireNotNull(memory.dmSends.get(peer)).attempt
                        messengerError = null
                        val generation = dmEncryptionGeneration
                        sendScope.launch {
                            delay(25_000)
                            if (memory.dmSends.get(peer)?.sending == true &&
                                memory.dmSends.uncertain(pending.frontId, attempt) && isActiveDialog(peer))
                                messengerError = "Подтверждение файла не получено. Проверьте историю или повторите ту же отправку."
                        }
                        controller.sendPlainPrivateAttachment(owner, peer, attachment, pending.frontId, stillCurrent = {
                            isActiveDialog(peer) && memory.dmSends.get(peer)?.let {
                                it.frontId == pending.frontId && it.attempt == attempt && it.sending
                            } == true && generation == dmEncryptionGeneration && dmEncryption?.canUseLegacyTransport == true &&
                                !dmEncryptionLoading && dmEncryptionError == null
                        }) { queued, error ->
                            if (!queued && memory.dmSends.fail(pending.frontId, SendFailure(error ?: "Файл не отправлен", true, notDispatched = true), attempt)
                                && isActiveDialog(peer)) {
                                messengerError = error ?: "Файл не отправлен"
                                checkMessengerEncryption(peer)
                            }
                        }
                    },
                    onDiscardPlainAttachment = {
                        activeDialog?.partnerUid?.let { peer ->
                            memory.dmSends.get(peer)?.let { pending ->
                                if (memory.dmSends.discardUnsentOrRejectedAttachment(peer, pending.frontId))
                                    messengerError = null
                            }
                        }
                    },
                    draft = dmDraft,
                    onDraft = { dmDraft = it },
                    selectedUid = selectedMessageUid,
                    onSelect = { selectedMessageUid = if (selectedMessageUid == it) null else it; actionMode = null; actionDraft = "" },
                    actionMode = actionMode,
                    actionDraft = actionDraft,
                    onActionMode = { actionMode = it; actionDraft = conversations[activeDialog?.partnerUid].orEmpty().find { msg -> msg.uid == selectedMessageUid }?.content.orEmpty() },
                    onActionDraft = { actionDraft = it },
                    onSend = {
                        val peer = activeDialog?.partnerUid ?: return@MessengerChatContent
                        val sentDraft = messengerDrafts.snapshot(peer)
                        if (sentDraft.text.isBlank() || dmSending) return@MessengerChatContent
                        val old = memory.dmSends.get(peer)
                        if (old != null && (old.plainAttachment != null || old.text != sentDraft.text.trim())) {
                            messengerError = "Сначала подтвердите предыдущую отправку; новый черновик сохранён."
                            return@MessengerChatContent
                        }
                        val encrypted = dmEncryption?.effectiveMode == ru.pubchat.app.core.network.ConversationEffectiveMode.E2EE
                        sendPendingMessenger(old ?: PendingMessengerSend(
                            java.util.UUID.randomUUID().toString(), peer, sentDraft.text.trim(),
                            encrypted, sentDraft, sending = false))
                    },
                    onRetryPendingSend = dmPending?.takeIf { it.plainAttachment == null && !it.sending && !it.retryBlocked && durableE2eePending.isEmpty() }?.let { pending ->
                        { sendPendingMessenger(pending) }
                    },
                    rejectedSendReason = dmPending?.takeIf { it.plainAttachment == null }?.rejectionReason,
                    onDismissRejectedSend = dmPending?.takeIf { it.plainAttachment == null && it.rejectionReason != null && !it.sending &&
                        !durableE2eeLoading && durableE2eePending.isEmpty() }?.let { captured ->
                        {
                            if (memory.dmSends.dismissRejected(captured.peerUid, captured.frontId) &&
                                isActiveDialog(captured.peerUid)) messengerError = null
                        }
                    },
                    onAction = { action ->
                        val uid = selectedMessageUid ?: return@MessengerChatContent
                        val done: (String?) -> Unit = { error -> messengerError = error; if (error == null) { actionMode = null; actionDraft = ""; selectedMessageUid = null } }
                        when (action) {
                            "reply" -> {
                                val peerUid = activeDialog?.partnerUid
                                val sentText = actionDraft
                                messengerError = null
                                if (peerUid == null) return@MessengerChatContent
                                controller.replyPrivateMessage(peerUid, uid, sentText) { created, error ->
                                    messengerError = error
                                    if (created != null && peerUid != null) {
                                        conversations = conversations + (peerUid to mergeMessage(conversations[peerUid].orEmpty(), created))
                                        dialogs = dialogs.map { dialog ->
                                            if (dialog.partnerUid == peerUid) dialog.copy(lastMessage = created.content) else dialog
                                        }
                                        if (selectedMessageUid == uid && actionDraft == sentText) {
                                            actionMode = null
                                            actionDraft = ""
                                            selectedMessageUid = null
                                        }
                                    }
                                }
                            }
                            "edit" -> activeDialog?.partnerUid?.let { peerUid ->
                                controller.editPrivateMessage(peerUid, uid, actionDraft, done)
                            } ?: run { messengerError = "Не выбран собеседник" }
                            "delete" -> controller.deletePrivateMessage(uid, done)
                            "react" -> controller.reactPrivateMessage(uid, "👍", done)
                            "forward" -> dialogs.firstOrNull { it.partnerUid != activeDialog?.partnerUid }?.let { controller.forwardPrivateMessage(uid, it.partnerUid, done) }
                                ?: run { messengerError = "Нет другого диалога для пересылки" }
                        }
                    },
                )
              }
            }
            AnimatedVisibility(
                visible = foreground && activeReplyAlert != null,
                modifier = Modifier.align(Alignment.TopCenter).padding(12.dp),
                enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { -it / 2 },
                exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 2 },
            ) {
                val notice = activeReplyAlert
                if (notice != null) Card(
                    modifier = Modifier.fillMaxWidth().clickable { openNotice(notice) },
                    elevation = CardDefaults.cardElevation(defaultElevation = 7.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(notice.title, style = MaterialTheme.typography.titleSmall)
                            Text(notice.body, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        }
                        TextButton(onClick = { openNotice(notice) }) { Text("Открыть") }
                        IconButton(
                            onClick = { activeReplyAlert = null },
                            modifier = Modifier.size(40.dp).semantics { contentDescription = "Закрыть уведомление" },
                        ) { Text("×", fontSize = 24.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavButton(label: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) Button(onClick = onClick) { Text(label) } else TextButton(onClick = onClick) { Text(label) }
}

@Composable
private fun SpacesContent(state: AppState.SignedIn, controller: AppController, onState: (AppState) -> Unit, onOpen: (PubChatApi.SpaceSummary) -> Unit) {
    var categories by remember { mutableStateOf<List<PubChatApi.SpaceCategory>>(emptyList()) }
    var categoryError by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var categoryMenuOpen by remember { mutableStateOf(false) }
    var createSpaceOpen by remember { mutableStateOf(false) }
    var invitationsOpen by remember { mutableStateOf(false) }
    var filteredSpaces by remember { mutableStateOf<List<PubChatApi.SpaceSummary>?>(null) }
    var filterBusy by remember { mutableStateOf(false) }
    var filterError by remember { mutableStateOf<String?>(null) }

    fun fetchCategories() {
        controller.loadSpaceCategories { loaded, error ->
            if (error == null) categories = loaded
            categoryError = error
        }
    }
    fun fetchFiltered(slug: String) {
        filterBusy = true
        filterError = null
        filteredSpaces = emptyList()
        controller.loadSpacesForCategory(slug) { result, error ->
            if (selectedCategory == slug) {
                filterBusy = false
                if (result != null) filteredSpaces = result else filterError = error ?: "Не удалось загрузить категорию"
            }
        }
    }
    fun refreshCatalog() {
        if (selectedCategory != null) fetchFiltered(selectedCategory!!)
        else controller.reload(state, onState)
    }
    LaunchedEffect(Unit) { fetchCategories() }
    val visibleSpaces = if (selectedCategory == null) state.spaces else filteredSpaces.orEmpty()
    val visibleError = if (selectedCategory == null) state.error else filterError
    val visibleLoading = if (selectedCategory == null) state.loading else filterBusy

    Column(Modifier.fillMaxSize()) {
        if (visibleLoading && visibleSpaces.isEmpty()) {
            Column(Modifier.padding(16.dp)) {
                Text("Открывай своё", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Пространства по интересам", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PubChatListSkeleton()
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("Открывай своё", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("Найди пространство для общения и новых идей",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("В каталоге: ${visibleSpaces.size}", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary)
                        Button(
                            onClick = { createSpaceOpen = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            enabled = !visibleLoading,
                        ) { Text("＋ Создать пространство") }
                        OutlinedButton(
                            onClick = { invitationsOpen = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) { Text("✉ Входящие приглашения") }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box {
                                OutlinedButton(
                                    onClick = { categoryMenuOpen = true },
                                    enabled = !visibleLoading && categories.isNotEmpty(),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(categories.find { it.slug == selectedCategory }?.name ?: "Все категории",
                                        maxLines = 1)
                                }
                                androidx.compose.material3.DropdownMenu(
                                    expanded = categoryMenuOpen,
                                    onDismissRequest = { categoryMenuOpen = false },
                                ) {
                                    androidx.compose.material3.DropdownMenuItem(
                                        text = { Text("Все категории") },
                                        onClick = {
                                            categoryMenuOpen = false
                                            selectedCategory = null
                                            filteredSpaces = null
                                            filterError = null
                                            controller.reload(state, onState)
                                        },
                                    )
                                    categories.forEach { item ->
                                        androidx.compose.material3.DropdownMenuItem(
                                            text = { Text(item.name) },
                                            onClick = {
                                                categoryMenuOpen = false
                                                if (selectedCategory != item.slug) {
                                                    selectedCategory = item.slug
                                                    fetchFiltered(item.slug)
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                            if (selectedCategory != null) {
                                TextButton(onClick = {
                                    selectedCategory = null
                                    filteredSpaces = null
                                    filterError = null
                                    controller.reload(state, onState)
                                }) { Text("Сбросить") }
                            }
                        }
                        categoryError?.let {
                            Text("Категории недоступны: $it", color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { fetchCategories() }) { Text("Повторить категории") }
                        }
                        if (visibleLoading) {
                            androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                }
                if (!visibleError.isNullOrBlank()) item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (visibleSpaces.isEmpty()) "Каталог недоступен" else "Не удалось обновить пространства",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontWeight = FontWeight.SemiBold)
                            Text(visibleError, color = MaterialTheme.colorScheme.onErrorContainer)
                            if (visibleSpaces.isNotEmpty()) {
                                Text("Показаны ранее загруженные пространства.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer)
                            }
                            OutlinedButton(onClick = { refreshCatalog() }, enabled = !visibleLoading) {
                                Text("Повторить")
                            }
                        }
                    }
                }
                if (visibleSpaces.isEmpty() && !visibleLoading && visibleError.isNullOrBlank()) item {
                    PubChatEmptyState(
                        title = if (selectedCategory != null) "В категории пока нет пространств" else "Пока нет пространств",
                        explanation = if (selectedCategory != null) "Выберите другую категорию или сбросьте фильтр."
                            else "Здесь появятся сообщества по вашим интересам.",
                        actionLabel = if (selectedCategory != null) "Все категории" else "Обновить",
                        onAction = {
                            if (selectedCategory != null) {
                                selectedCategory = null
                                filteredSpaces = null
                                controller.reload(state, onState)
                            } else refreshCatalog()
                        },
                    )
                }
                items(visibleSpaces, key = PubChatApi.SpaceSummary::uid) { space ->
                    Card(
                        Modifier.fillMaxWidth().clickable(onClickLabel = "Открыть пространство ${space.name}") { onOpen(space) },
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp, pressedElevation = 2.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .55f)),
                    ) {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Top) {
                            Box(
                                Modifier.size(58.dp).clip(RoundedCornerShape(16.dp)).background(
                                    androidx.compose.ui.graphics.Brush.linearGradient(listOf(
                                        MaterialTheme.colorScheme.primary,
                                        androidx.compose.ui.graphics.Color(0xFF06C7EC),
                                    ))
                                ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(painterResource(R.drawable.ic_spaces), contentDescription = null,
                                    tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(28.dp))
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(space.name, style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold)
                                Text(if (space.isActiveMember) "Вы участник" else "Не участник",
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                space.purpose?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelMedium)
                                }
                                if (space.categorySlugs.isNotEmpty()) {
                                    Text(space.categorySlugs.joinToString(" · ") { slug ->
                                        categories.find { it.slug == slug }?.name ?: slug
                                    }, style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 2)
                                }
                                space.description?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3, style = MaterialTheme.typography.bodyMedium)
                                }
                                Text(if (space.isActiveMember) "Открыть разговор →" else "Перейти к пространству →",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                item {
                    OutlinedButton(onClick = { refreshCatalog() },
                        modifier = Modifier.fillMaxWidth(), enabled = !visibleLoading) {
                        Text(if (visibleLoading) "Обновляем…" else "Обновить каталог")
                    }
                }
            }
        }
    }
    if (invitationsOpen) {
        SpaceInvitationsDialog(
            controller = controller,
            onDismiss = { invitationsOpen = false },
            onAccepted = { confirmedSpace ->
                invitationsOpen = false
                selectedCategory = null
                filteredSpaces = null
                filterError = null
                controller.reload(state, onState)
                onOpen(confirmedSpace)
            },
        )
    }
    if (createSpaceOpen) {
        CreateSpaceDialog(
            categories = categories,
            categoryError = categoryError,
            onRetryCategories = ::fetchCategories,
            onCreate = controller::createSpace,
            onCreated = { created ->
                createSpaceOpen = false
                selectedCategory = null
                filteredSpaces = null
                filterError = null
                controller.reload(state, onState)
                onOpen(created)
            },
            onDismiss = { createSpaceOpen = false },
        )
    }
}

@Composable
private fun PeopleContent(
    people: List<PubChatApi.PersonSummary>,
    loading: Boolean,
    error: String?,
    query: String,
    onQuery: (String) -> Unit,
    intent: String,
    availableNow: Boolean,
    onIntentChange: (String) -> Unit,
    onAvailableChange: (Boolean) -> Unit,
    availability: PubChatApi.SocialAvailability?,
    availabilityBusy: Boolean,
    availabilityError: String?,
    onSaveAvailability: (String, Int, String) -> Unit,
    onClearAvailability: () -> Unit,
    onSearch: () -> Unit,
    onFriendships: () -> Unit,
    onOpen: (PubChatApi.PersonSummary) -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedButton(onClick = onFriendships, modifier = Modifier.fillMaxWidth()) { Text("Друзья и заявки") }
        SocialAvailabilityControls(
            intent = intent,
            availableNow = availableNow,
            onIntentChange = onIntentChange,
            onAvailableChange = onAvailableChange,
            availability = availability,
            busy = availabilityBusy,
            error = availabilityError,
            onSave = onSaveAvailability,
            onClear = onClearAvailability,
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, onQuery, Modifier.weight(1f), label = { Text("Имя или @handle") }, singleLine = true)
            TextButton(onClick = onSearch) { Text("Найти") }
        }
        if (loading && people.isNotEmpty()) {
            androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        error?.let { message ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (people.isEmpty()) "Каталог людей недоступен" else "Не удалось обновить список",
                        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer)
                    Text(message, color = MaterialTheme.colorScheme.onErrorContainer)
                    if (people.isNotEmpty()) Text("Показаны предыдущие результаты поиска.",
                        color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onSearch, enabled = !loading) { Text("Повторить") }
                }
            }
        }
        if (loading && people.isEmpty()) PubChatListSkeleton()
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
            if (people.isEmpty() && error == null && !loading) item {
                PubChatEmptyState(title = "Никого не найдено",
                    explanation = "Попробуйте изменить фильтры или имя в поиске.",
                    actionLabel = "Обновить", onAction = onSearch)
            }
            items(people, key = PubChatApi.PersonSummary::accountUid) { person ->
                Card(Modifier.fillMaxWidth().clickable { onOpen(person) }, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ru.pubchat.app.ui.components.UserAvatar(person.displayName, person.avatar)
                            Column(Modifier.weight(1f)) {
                        Text(person.displayName, fontWeight = FontWeight.SemiBold)
                        person.handle?.let { Text("@$it", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                        person.bio?.let { Text(it, Modifier.padding(top = 8.dp)) }
                        person.liveIntent?.let {
                            Text("● Сейчас: ${intentLabel(it)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        } ?: person.socialIntent?.let { Text(intentLabel(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                        person.liveNote?.takeIf { it.isNotBlank() }?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    }
}

internal data class MessengerPrivacyHeader(val label: String, val warning: Boolean)

internal fun messengerPrivacyHeader(encryption: MessengerEncryptionStatus?, loading: Boolean, error: String?): MessengerPrivacyHeader =
    when {
        loading -> MessengerPrivacyHeader("Проверка E2EE", true)
        error != null || encryption == null -> MessengerPrivacyHeader("Режим неизвестен", true)
        encryption.canUseLegacyTransport -> MessengerPrivacyHeader("Без E2EE", false)
        encryption.effectiveMode == ru.pubchat.app.core.network.ConversationEffectiveMode.E2EE &&
            encryption.cryptoReady -> MessengerPrivacyHeader("E2EE", false)
        else -> MessengerPrivacyHeader("E2EE не готово", true)
    }

@Composable
internal fun PubChatSectionHeader(
    title: String, subtitle: String, connected: Boolean = false,
    backLabel: String = "Назад", onBack: (() -> Unit)? = null,
    showInfo: Boolean = false, onInfo: (() -> Unit)? = null, onLogout: (() -> Unit)? = null,
    onCall: ((Boolean) -> Unit)? = null, callsEnabled: Boolean = false,
    privacy: MessengerPrivacyHeader? = null, privacyExpanded: Boolean = false,
    onPrivacyToggle: (() -> Unit)? = null,
) {
    Row(
        // The semantic/test bounds include the full chrome, not just its
        // inner row after status and content padding.
        Modifier.fillMaxWidth().testTag("pubchat-section-header").statusBarsPadding()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 8.dp, vertical = if (onCall != null || showInfo) 0.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.size(48.dp).semantics { contentDescription = backLabel }) {
            Icon(painterResource(R.drawable.ic_back_arrow), contentDescription = null, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = if (onBack != null) 2.dp else 4.dp)
            .let {
                if (privacy != null && onPrivacyToggle != null) it.heightIn(min = 48.dp)
                    .testTag("dm-privacy-toggle").clickable(
                        role = androidx.compose.ui.semantics.Role.Button,
                        onClickLabel = if (privacyExpanded) "Свернуть сведения о шифровании" else "Подробнее о шифровании",
                        onClick = onPrivacyToggle,
                    ).semantics {
                        // Connection and handle remain accessible even where the
                        // compact visual status and title have limited width.
                        contentDescription = "$title, $subtitle, ${privacy.label}, " +
                            if (privacyExpanded) "сведения раскрыты" else "сведения свёрнуты"
                    }
                else if (onInfo != null) it.clickable(onClick = onInfo) else it
            }, verticalArrangement = Arrangement.Center) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (privacy != null && onPrivacyToggle != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(
                        if (connected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant))
                    Text(privacy.label, Modifier.weight(1f, fill = false).testTag("dm-privacy-status"),
                        style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (privacy.warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (privacyExpanded) "▴" else "▾", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary)
                }
            } else Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (connected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (showInfo) IconButton(onClick = { onInfo?.invoke() }, enabled = onInfo != null,
            modifier = Modifier.size(48.dp).semantics { contentDescription = "Информация о пространстве" }) {
            Icon(painterResource(R.drawable.ic_space_info), contentDescription = null, modifier = Modifier.size(24.dp))
        }
        onCall?.let { call ->
            IconButton(onClick = { call(false) }, enabled = callsEnabled,
                colors = androidx.compose.material3.IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.size(48.dp).semantics { contentDescription = "Голосовой звонок" }) {
                Icon(painterResource(R.drawable.ic_audio_call), contentDescription = null, modifier = Modifier.size(22.dp))
            }
            IconButton(onClick = { call(true) }, enabled = callsEnabled,
                colors = androidx.compose.material3.IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.size(48.dp).semantics { contentDescription = "Видеозвонок" }) {
                Icon(painterResource(R.drawable.ic_video_note), contentDescription = null, modifier = Modifier.size(22.dp))
            }
        }
        if (onLogout != null) TextButton(onClick = onLogout) { Text("Выйти") }
    }
}

@Composable
internal fun RootChatNavigation(section: AppSection, unreadNotices: Int, onSelect: (AppSection) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, modifier = Modifier.testTag("root-chat-nav")) {
        NavigationBarItem(selected = section == AppSection.SPACES, onClick = { onSelect(AppSection.SPACES) },
            icon = { Icon(painterResource(R.drawable.ic_spaces), contentDescription = null, modifier = Modifier.size(23.dp)) }, label = { RootNavLabel("Пространства") })
        NavigationBarItem(selected = section == AppSection.PEOPLE || section == AppSection.FRIENDSHIPS,
            onClick = { onSelect(AppSection.PEOPLE) }, icon = { Icon(painterResource(R.drawable.ic_people), contentDescription = null, modifier = Modifier.size(23.dp)) }, label = { RootNavLabel("Люди") })
        NavigationBarItem(selected = section == AppSection.MESSENGER, onClick = { onSelect(AppSection.MESSENGER) },
            icon = { Icon(painterResource(R.drawable.ic_messages), contentDescription = null, modifier = Modifier.size(23.dp)) }, label = { RootNavLabel("Чаты") })
        NavigationBarItem(selected = section == AppSection.NOTIFICATIONS, onClick = { onSelect(AppSection.NOTIFICATIONS) },
            icon = { androidx.compose.material3.BadgedBox(badge = {
                if (unreadNotices > 0) Badge { Text(if (unreadNotices > 99) "99+" else unreadNotices.toString()) }
            }) { Icon(painterResource(R.drawable.ic_notifications), contentDescription = null, modifier = Modifier.size(23.dp)) } }, label = { RootNavLabel("Активность") })
        NavigationBarItem(selected = section == AppSection.PROFILE, onClick = { onSelect(AppSection.PROFILE) },
            icon = { Icon(painterResource(R.drawable.ic_profile), contentDescription = null, modifier = Modifier.size(23.dp)) }, label = { RootNavLabel("Профиль") })
    }
}

@Composable
internal fun RootNavLabel(label: String) {
    // Never break a Russian word mid-label. Keep the full accessible name;
    // use existing product terminology/short forms only when it does not fit.
    BoxWithConstraints {
        val style = MaterialTheme.typography.labelSmall
        val measurer = rememberTextMeasurer()
        val available = with(LocalDensity.current) { maxWidth.roundToPx() }
        val fits = measurer.measure(label, style = style, maxLines = 1, softWrap = false).size.width <= available
        val visual = if (fits) label else when (label) {
            "Пространства" -> "Места"
            "Активность" -> "Актив."
            "Профиль" -> "Проф."
            else -> label
        }
        Text(visual, style = style, maxLines = 1, softWrap = false,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { contentDescription = label })
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun MessengerListContent(dialogs: List<PubChatApi.DialogSummary>, loading: Boolean, error: String?, online: Map<String, Boolean>,
    query: String, onQuery: (String) -> Unit, unreadOnly: Boolean, onUnreadOnly: (Boolean) -> Unit,
    listState: LazyListState, onOpen: (PubChatApi.DialogSummary) -> Unit, onReload: () -> Unit) {
    val filtered = dialogs.filter { dialog ->
        (!unreadOnly || dialog.unreadCount > 0) && (query.isBlank() ||
            dialog.displayName.contains(query.trim(), ignoreCase = true) || dialog.handle.orEmpty().contains(query.trim(), ignoreCase = true))
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(query, onQuery, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            singleLine = true, placeholder = { Text("Поиск по чатам") },
            label = { Text("Поиск по чатам") }, shape = RoundedCornerShape(14.dp))
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !unreadOnly, onClick = { onUnreadOnly(false) }, label = { Text("Все") }, modifier = Modifier.heightIn(min = 48.dp))
            FilterChip(selected = unreadOnly, onClick = { onUnreadOnly(true) }, label = { Text("Непрочитанные") }, modifier = Modifier.heightIn(min = 48.dp))
        }
        if (loading && dialogs.isNotEmpty()) {
            androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        error?.let { message ->
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (dialogs.isEmpty()) "Не удалось загрузить чаты" else "Не удалось обновить чаты",
                        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer)
                    Text(message, color = MaterialTheme.colorScheme.onErrorContainer)
                    if (dialogs.isNotEmpty()) Text("Сохранён текущий список диалогов.",
                        color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onReload, enabled = !loading) { Text("Повторить") }
                }
            }
        }
        if (loading && dialogs.isEmpty()) PubChatListSkeleton()
        else LazyColumn(state = listState, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (filtered.isEmpty() && dialogs.isNotEmpty()) item {
                PubChatEmptyState(title = if (query.isNotBlank()) "Ничего не найдено" else "Нет непрочитанных разговоров", explanation = "Уточните поиск или выберите все чаты.")
            }
            if (dialogs.isEmpty() && error == null && !loading) item {
                PubChatEmptyState(
                    title = "Здесь пока нет сообщений",
                    explanation = "Найдите интересного человека, чтобы начать общение.",
                )
            }
            items(filtered, key = PubChatApi.DialogSummary::partnerUid) { dialog ->
                Card(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClickLabel = "Открыть разговор ${dialog.displayName}") { onOpen(dialog) },
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = if (dialog.unreadCount > 0) MaterialTheme.colorScheme.primaryContainer.copy(alpha = .52f) else MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ru.pubchat.app.ui.components.UserAvatar(dialog.displayName, dialog.avatar)
                        Column(Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(dialog.displayName, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                if (online[dialog.partnerUid] == true) Text("●", color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { contentDescription = "В сети" })
                            }
                            dialog.handle?.let { Text("@$it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            Text(dialog.lastMessage ?: "Начните разговор", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (dialog.unreadCount > 0) Badge(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.semantics { contentDescription = "Непрочитанных: ${dialog.unreadCount}" }) { Text(if (dialog.unreadCount > 99) "99+" else dialog.unreadCount.toString()) }
                    }
                }
            }
            item { OutlinedButton(onClick = onReload, Modifier.fillMaxWidth()) { Text("Обновить") } }
        }
    }
}

@Composable
private fun ProfileContent(state: AppState.SignedIn) {
    val theme = ru.pubchat.app.ui.theme.LocalThemeControl.current
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(state.displayName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("@${state.handle}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.bio?.let { Text(it) }
        state.socialIntent?.let { Text("Намерение: ${intentLabel(it)}", color = MaterialTheme.colorScheme.primary) }
        Text("Устройство Android зарегистрировано отдельной сессией PubChat.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = theme.toggle) { Text(if (theme.dark) "Включить светлую тему" else "Включить тёмную тему") }
    }
}

@Composable
private fun PersonContent(
    person: PubChatApi.PersonSummary?,
    relationship: PubChatApi.SocialRelationship?,
    loading: Boolean,
    busy: Boolean,
    error: String?,
    onReload: () -> Unit,
    onFollow: () -> Unit,
    onFriendAction: (String) -> Unit,
    onBlock: () -> Unit,
    onMessage: (PubChatApi.PersonSummary) -> Unit,
) {
    if (person == null) return
    var confirmBlock by remember(person.accountUid) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ru.pubchat.app.ui.components.UserAvatar(person.displayName, person.avatar, 80.dp)
        Text(person.displayName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        person.handle?.let { Text("@$it", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        person.bio?.let { Text(it) }
        val location = listOfNotNull(person.city, person.country).joinToString(", ")
        if (location.isNotBlank()) Text(location)
        person.socialIntent?.let { Text(intentLabel(it), color = MaterialTheme.colorScheme.primary) }
        Spacer(Modifier.height(8.dp))
        Text("Социальные связи", style = MaterialTheme.typography.titleMedium)
        if (loading) CircularProgressIndicator()
        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = onReload, enabled = !busy) { Text("Повторить") }
        }
        if (relationship != null && !loading) {
            if (relationship.blockedByMe) {
                Text("Вы заблокировали этот аккаунт. Общение ограничено.")
                OutlinedButton(onClick = onBlock, enabled = !busy) { Text("Разблокировать") }
            } else if (relationship.blockedMe) {
                Text("Социальные действия недоступны из-за настроек доступа.")
            } else {
                if (relationship.friends) Text("✓ Вы друзья", color = MaterialTheme.colorScheme.primary)
                if (relationship.followedBy) Text("Подписан(а) на вас")
                if (relationship.friendRequest == "incoming") Text("Вам предложили дружбу")
                if (relationship.friendRequest == "outgoing") Text("Запрос на дружбу отправлен")
                OutlinedButton(onClick = onFollow, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (relationship.following) "Отписаться" else "Подписаться")
                }
                OutlinedButton(
                    onClick = { onFriendAction(relationship.friendAction) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(relationship.friendActionTitle) }
                if (relationship.friendRequest == "incoming") {
                    OutlinedButton(
                        onClick = { onFriendAction("reject") },
                        enabled = !busy,
                    ) { Text("Отклонить запрос") }
                }
                TextButton(onClick = { confirmBlock = true }, enabled = !busy) {
                    Text("Заблокировать", color = MaterialTheme.colorScheme.error)
                }
                Button(
                    onClick = { onMessage(person) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                ) { Text("Написать сообщение") }
            }
        }
        if (busy) CircularProgressIndicator()
    }
    if (confirmBlock) AlertDialog(
        onDismissRequest = { confirmBlock = false },
        title = { Text("Заблокировать аккаунт?") },
        text = { Text("Общение, подписки и заявки в друзья станут недоступны.") },
        confirmButton = {
            TextButton(onClick = { confirmBlock = false; onBlock() }) {
                Text("Заблокировать", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = { confirmBlock = false }) { Text("Отмена") }
        },
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun SpaceChatContent(space: PubChatApi.SpaceSummary?, messages: List<PubChatApi.ChatMessage>, currentAccountUid: String, connection: String, error: String?, draft: String, onDraft: (String) -> Unit,
    reply: PubChatApi.ChatMessage?, sending: Boolean, onReply: (PubChatApi.ChatMessage) -> Unit, onCancelReply: () -> Unit,
    onAttach: (android.net.Uri) -> Unit, onVoiceNote: (java.io.File) -> Unit,
    onSaveAttachment: (PubChatApi.Attachment, android.net.Uri, (String?) -> Unit) -> Unit,
    onPreviewAttachment: (PubChatApi.Attachment, (java.io.File?, String?) -> Unit) -> Unit,
    onVoiceError: (String) -> Unit, onRetryPending: (() -> Unit)?, onSend: () -> Unit,
    rejectedSendReason: String? = null, onDismissRejectedSend: (() -> Unit)? = null,

    onReport: ((ru.pubchat.app.core.network.MessageReportTarget) -> Unit)? = null) {
    val listState = rememberChatTimelineState(space?.uid, messages.lastOrNull()?.let(::messageRowKey))
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val recorder = remember(space?.uid) { SpaceVoiceRecorder(context.applicationContext) }
    var voiceRecording by remember(space?.uid) { mutableStateOf(false) }
    var showMediaMenu by remember(space?.uid) { mutableStateOf(false) }
    var recordingSince by remember(space?.uid) { mutableStateOf(0L) }
    var recordingSeconds by remember(space?.uid) { mutableIntStateOf(0) }
    LaunchedEffect(voiceRecording) {
        while (voiceRecording) {
            recordingSeconds = ((android.os.SystemClock.elapsedRealtime() - recordingSince) / 1000L)
                .toInt().coerceAtLeast(0)
            kotlinx.coroutines.delay(250L)
        }
    }
    val voiceDraft = remember(space?.uid) { mutableStateOf<java.io.File?>(null) }
    DisposableEffect(recorder) {
        onDispose {
            recorder.cancel()
            voiceDraft.value?.delete()
            voiceDraft.value = null
        }
    }
    val microphonePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            runCatching { recorder.start() }
                .onSuccess {
                    recordingSince = android.os.SystemClock.elapsedRealtime()
                    recordingSeconds = 0
                    voiceRecording = true
                }
                .onFailure { onVoiceError(it.message ?: "Не удалось начать запись") }
        } else onVoiceError("Для голосового сообщения нужен доступ к микрофону")
    }
    fun recordVoice() {
        val permission = Manifest.permission.RECORD_AUDIO
        if (context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
            runCatching { recorder.start() }
                .onSuccess {
                    recordingSince = android.os.SystemClock.elapsedRealtime()
                    recordingSeconds = 0
                    voiceRecording = true
                }
                .onFailure { onVoiceError(it.message ?: "Не удалось начать запись") }
        } else microphonePermission.launch(permission)
    }
    Column(Modifier.fillMaxSize()) {
        if (connection != "connected") {
            Text(connectionLabel(connection),
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        error?.let {
            Text(it, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (messages.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().testTag("chat-history").padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center) {
                Text(if (connection == "connected") "Здесь пока тихо. Начните разговор." else "Подключаем разговор…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        } else LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("chat-history"), state = listState,
            reverseLayout = true, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.Bottom)) {
            items(messages.asReversed(), key = ::messageRowKey) { message ->
                val source = messages.find { it.uid == message.replyToUid }
                RoomMessageCard(message, message.senderUid == currentAccountUid, source,
                    onReplyJump = source?.let { { scope.launch { listState.animateScrollToItem(messages.lastIndex - messages.indexOf(it)) }; Unit } },
                    onReply = if (message.contentType != "deleted" && !message.uid.startsWith("local:")) { { onReply(message) } } else null,
                    onReport = ru.pubchat.app.core.network.reportTarget(ru.pubchat.app.core.network.MessageReportSource.SPACE, message, currentAccountUid)
                        ?.let { target -> onReport?.let { action -> { action(target) } } },
                    onSaveAttachment = onSaveAttachment,
                    onPreviewAttachment = onPreviewAttachment)
            }
        }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) onAttach(uri)
        }
        var pendingVideo by remember(space?.uid) { mutableStateOf<android.net.Uri?>(null) }
        val captureVideo = rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                val mediaUri = result.data?.data
                if (mediaUri != null) pendingVideo = mediaUri
                else onVoiceError("Камера не вернула записанное видео. Выберите его через прикрепление файла.")
            }
        }
        val launchVideoCapture = {
            val intent = android.content.Intent(android.provider.MediaStore.ACTION_VIDEO_CAPTURE).apply {
                putExtra(android.provider.MediaStore.EXTRA_DURATION_LIMIT, 15)
                putExtra(android.provider.MediaStore.EXTRA_SIZE_LIMIT, 2L * 1024 * 1024)
                putExtra(android.provider.MediaStore.EXTRA_VIDEO_QUALITY, 0)
            }
            runCatching { captureVideo.launch(intent) }
                .onFailure { onVoiceError("Не удалось открыть камеру: " + (it.message ?: "неизвестная ошибка")) }
            Unit
        }
        pendingVideo?.let { videoUri ->
            AlertDialog(
                onDismissRequest = { pendingVideo = null },
                title = { Text("Видеосообщение") },
                text = {
                    Column {
                        Text("Посмотрите запись перед отправкой. Лимит вложения — 2 МБ.")
                        AndroidView(
                            factory = { ctx -> android.widget.VideoView(ctx).apply {
                                setVideoURI(videoUri)
                                setMediaController(android.widget.MediaController(ctx))
                                setOnPreparedListener { start() }
                            } },
                            modifier = Modifier.fillMaxWidth().height(220.dp),
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        pendingVideo = null
                        onAttach(videoUri)
                    }) { Text("Отправить") }
                },
                dismissButton = {
                    TextButton(onClick = { pendingVideo = null }) { Text("Отмена") }
                },
            )
        }
        voiceDraft.value?.let { file ->
            SpaceVoiceDraftReview(
                file = file,
                canSend = connection == "connected" && !sending,
                onSend = {
                    // Ownership transfers to AppController; it deletes the file after enqueue.
                    voiceDraft.value = null
                    onVoiceNote(file)
                },
                onCancel = {
                    voiceDraft.value = null
                    file.delete()
                },
            )
        }
        if (showMediaMenu) {
            androidx.compose.material3.ModalBottomSheet(
                onDismissRequest = { showMediaMenu = false },
                sheetState = androidx.compose.material3.rememberModalBottomSheetState(
                    skipPartiallyExpanded = true
                ),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("Добавить в сообщение",
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 10.dp),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    @Composable
                    fun MediaOption(icon: Int, label: String, subtitle: String, onClick: () -> Unit) {
                        Row(
                            Modifier.fillMaxWidth().clickable(onClick = onClick)
                                .heightIn(min = 60.dp).padding(horizontal = 24.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Box(
                                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(painterResource(icon), contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(23.dp))
                            }
                            Column {
                                Text(label, style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium)
                                Text(subtitle, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    MediaOption(R.drawable.ic_attach_media, "Фото или файл", "Выбрать на устройстве") {
                        showMediaMenu = false
                        picker.launch("*/*")
                    }
                    MediaOption(R.drawable.ic_voice_note, "Голосовое сообщение", "Записать и прослушать перед отправкой") {
                        showMediaMenu = false
                        recordVoice()
                    }
                    MediaOption(R.drawable.ic_video_note, "Видеосообщение", "Записать короткое видео") {
                        showMediaMenu = false
                        launchVideoCapture()
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = voiceRecording,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = .58f),
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(9.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.error))
                    Column(Modifier.weight(1f)) {
                        Text("Идёт запись", style = MaterialTheme.typography.labelMedium)
                        Text("%02d:%02d".format(recordingSeconds / 60, recordingSeconds % 60),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(
                        onClick = { recorder.cancel(); voiceRecording = false; recordingSeconds = 0 },
                        modifier = Modifier.size(48.dp).semantics {
                            contentDescription = "Удалить запись"
                        },
                    ) {
                        Icon(painterResource(R.drawable.ic_media_delete),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error)
                    }
                    IconButton(
                        onClick = {
                            runCatching { recorder.finish() }
                                .onSuccess { voiceRecording = false; voiceDraft.value = it }
                                .onFailure {
                                    voiceRecording = false
                                    onVoiceError(it.message ?: "Запись повреждена")
                                }
                        },
                        modifier = Modifier.size(48.dp).semantics {
                            contentDescription = "Завершить запись"
                        },
                    ) {
                        Icon(painterResource(R.drawable.ic_media_stop),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        if (reply != null) {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Ответ · ${reply.senderName ?: "Участник"}",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium)
                    Text(reply.content.ifBlank { reply.attachmentName ?: "Вложение" },
                        maxLines = 1, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = onCancelReply, enabled = !sending,
                    modifier = Modifier.heightIn(min = 48.dp)) { Text("Отмена") }
            }
        }
        if (rejectedSendReason != null && onDismissRejectedSend != null) {
            RejectedSendActions(rejectedSendReason, connection == "connected", onRetryPending, onDismissRejectedSend)
        } else if (onRetryPending != null && messages.any { it.uid.startsWith("local:") && it.deliveryState == "uncertain" }) {
            TextButton(onClick = onRetryPending, enabled = connection == "connected",
                modifier = Modifier.fillMaxWidth()) {
                Text("Нет подтверждения отправки · Повторить")
            }
        }
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IconButton(onClick = { showMediaMenu = true },
                enabled = connection == "connected" && reply == null && !sending &&
                    !voiceRecording && voiceDraft.value == null,
                modifier = Modifier.size(48.dp).semantics {
                    contentDescription = "Добавить файл, голосовое или видеосообщение"
                }) {
                Icon(painterResource(R.drawable.ic_attach_media),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp))
            }
            Box(Modifier.weight(1f)) {
                Composer(draft, onDraft, connection == "connected" && !sending && !voiceRecording,
                    onSend, padded = false,
                    onVoiceTap = if (reply == null && voiceDraft.value == null) ::recordVoice else null)
            }
        }
    }
}


// A draft must be explicitly reviewed before it is sent through the Space
// attachment transport. MediaPlayer never leaves this dialog's lifecycle.
@Composable
private fun SpaceVoiceDraftReview(
    file: java.io.File,
    canSend: Boolean,
    onSend: () -> Unit,
    onCancel: () -> Unit,
) {
    val player = remember(file) { MediaPlayer() }
    var prepared by remember(file) { mutableStateOf(false) }
    var preparing by remember(file) { mutableStateOf(false) }
    var playing by remember(file) { mutableStateOf(false) }
    var playbackError by remember(file) { mutableStateOf<String?>(null) }
    DisposableEffect(player) {
        onDispose { runCatching { player.release() } }
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Прослушайте голосовое") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Запись готова. Прослушайте её, затем отправьте или удалите.")
                TextButton(
                    enabled = !preparing,
                    onClick = {
                        playbackError = null
                        runCatching {
                            if (playing) {
                                player.pause()
                                playing = false
                            } else if (prepared) {
                                player.start()
                                playing = true
                            } else {
                                preparing = true
                                player.reset()
                                player.setDataSource(file.absolutePath)
                                player.setOnPreparedListener {
                                    preparing = false
                                    prepared = true
                                    it.start()
                                    playing = true
                                }
                                player.setOnCompletionListener {
                                    playing = false
                                    it.seekTo(0)
                                }
                                player.setOnErrorListener { _, _, _ ->
                                    preparing = false
                                    prepared = false
                                    playing = false
                                    playbackError = "Не удалось воспроизвести запись"
                                    true
                                }
                                player.prepareAsync()
                            }
                        }.onFailure {
                            preparing = false
                            prepared = false
                            playing = false
                            playbackError = "Не удалось воспроизвести запись"
                        }
                    },
                ) { Text(if (playing) "⏸ Пауза" else if (preparing) "Подготавливаем…" else "▶ Прослушать") }
                playbackError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
                if (!canSend) {
                    Text("Для отправки дождитесь подключения к пространству.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSend, enabled = canSend && !preparing) {
                Text("Отправить")
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Удалить запись") } },
    )
}

@Composable
internal fun MessengerChatContent(
    dialog: PubChatApi.DialogSummary?,
    messages: List<PubChatApi.ChatMessage>,
    decryptedE2ee: Map<String, E2eeInboundPayload>,
    onEncryptedPreview: (E2eeInboundPayload.Attachment, (File?, String?) -> Unit) -> Unit,
    e2eeReceiveError: String?,
    onRetryE2ee: () -> Unit,
    pendingEncryptedIds: List<String>,
    pendingEncryptedLoading: Boolean,
    onRetryPendingEncrypted: (String) -> Unit,
    currentAccountUid: String,
    connection: String,
    error: String?,
    encryption: MessengerEncryptionStatus?,
    encryptionLoading: Boolean,
    encryptionError: String?,
    privacyExpanded: Boolean,
    onClosePrivacy: () -> Unit,
    sending: Boolean,
    onEncryptionRetry: () -> Unit,
    directoryStatus: String?,
    directoryBusy: Boolean,
    directoryChanged: Boolean,
    onCheckDirectory: () -> Unit,
    onAcknowledgeDirectory: () -> Unit,
    onSaveAttachment: (PubChatApi.Attachment, android.net.Uri, (String?) -> Unit) -> Unit,
    onPreviewAttachment: (PubChatApi.Attachment, (java.io.File?, String?) -> Unit) -> Unit,
    onEncryptedAttach: (android.net.Uri) -> Unit,
    draft: String,
    onDraft: (String) -> Unit,
    selectedUid: String?,
    onSelect: (String) -> Unit,
    actionMode: String?,
    actionDraft: String,
    onActionMode: (String) -> Unit,
    onActionDraft: (String) -> Unit,
    onSend: () -> Unit,
    onAction: (String) -> Unit,
    onRetryPendingSend: (() -> Unit)? = null,
    rejectedSendReason: String? = null,
    onDismissRejectedSend: (() -> Unit)? = null,
    onReport: ((ru.pubchat.app.core.network.MessageReportTarget) -> Unit)? = null,
    plainPending: PendingMessengerSend? = null,
    canSelectPlainAttachment: Boolean = false,
    onPreparePlainAttachment: (String, android.net.Uri) -> Unit = { _, _ -> },
    onSendPlainAttachment: () -> Unit = {},
    onDiscardPlainAttachment: () -> Unit = {},
    onCompareSafetyNumbers: (() -> Unit)? = null,
) {
    val listState = rememberChatTimelineState(dialog?.partnerUid, messages.lastOrNull()?.let(::messageRowKey))
    val context = LocalContext.current
    val previewFile = remember(dialog?.partnerUid) { mutableStateOf<File?>(null) }
    var previewTarget by remember(dialog?.partnerUid) {
        mutableStateOf<E2eeInboundPayload.Attachment?>(null)
    }
    var previewLoading by remember(dialog?.partnerUid) { mutableStateOf(false) }
    var previewError by remember(dialog?.partnerUid) { mutableStateOf<String?>(null) }
    var previewEpoch by remember(dialog?.partnerUid) { mutableIntStateOf(0) }
    val previewAlive = remember(dialog?.partnerUid) { AtomicBoolean(true) }
    DisposableEffect(dialog?.partnerUid) {
        previewAlive.set(true)
        onDispose {
            previewAlive.set(false)
            previewEpoch++
            previewFile.value?.delete()
            previewFile.value = null
        }
    }
    fun closeEncryptedPreview() {
        previewEpoch++
        previewFile.value?.delete()
        previewFile.value = null
        previewTarget = null
        previewLoading = false
        previewError = null
    }
    fun startEncryptedPreview(item: E2eeInboundPayload.Attachment) {
        closeEncryptedPreview()
        previewTarget = item
        previewLoading = true
        val epoch = previewEpoch
        onEncryptedPreview(item) { file, failure ->
            if (!previewAlive.get() || epoch != previewEpoch ||
                previewTarget?.uid != item.uid) {
                file?.delete()
            } else {
                previewFile.value = file
                previewError = failure
                previewLoading = false
            }
        }
    }
    val saveVerifiedPdf = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { destination ->
        val source = previewFile.value
        if (destination != null && source != null && previewAlive.get()) {
            runCatching {
                context.contentResolver.openOutputStream(destination, "wt")
                    ?.use { output -> source.inputStream().use { it.copyTo(output) } }
                    ?: error("Не удалось сохранить PDF")
            }.onFailure {
                runCatching { context.contentResolver.delete(destination, null, null) }
                previewError = "Не удалось сохранить документ"
            }
        }
    }
    previewTarget?.let { item ->
        androidx.compose.ui.window.Dialog(onDismissRequest = ::closeEncryptedPreview) {
            androidx.compose.material3.Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = ::closeEncryptedPreview) { Text("Закрыть") }
                    }
                    Text("🔒 " + item.name, style = MaterialTheme.typography.titleMedium)
                    if (previewLoading) {
                        CircularProgressIndicator()
                        Text("Проверяем шифрование и целостность вложения…")
                    } else if (previewError != null) {
                        Text(previewError ?: "Ошибка E2EE", color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { startEncryptedPreview(item) }) { Text("Повторить") }
                    } else {
                        val file = previewFile.value
                        if (file != null) {
                            when {
                                item.mime.startsWith("image/") -> {
                                    var zoom by remember(file) { mutableFloatStateOf(1f) }
                                    AsyncImage(
                                        model = file,
                                        contentDescription = item.name,
                                        modifier = Modifier.fillMaxWidth().height(320.dp)
                                            .pointerInput(file) {
                                                detectTransformGestures { _, _, factor, _ ->
                                                    zoom = (zoom * factor).coerceIn(1f, 4f)
                                                }
                                            }.graphicsLayer(scaleX = zoom, scaleY = zoom),
                                        contentScale = ContentScale.Fit,
                                    )
                                }
                                item.mime.startsWith("audio/") ->
                                    EncryptedAudioPreview(file)
                                item.mime.startsWith("video/") ->
                                    AndroidView(
                                        factory = { ctx ->
                                            android.widget.VideoView(ctx).apply {
                                                setVideoPath(file.absolutePath)
                                                setMediaController(android.widget.MediaController(ctx))
                                                setOnPreparedListener { start() }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().height(230.dp),
                                    )
                                item.mime == "application/pdf" -> {
                                    Text("PDF проверен и расшифрован локально. " +
                                        "Сохранение создаст обычную незашифрованную копию.")
                                    TextButton(onClick = {
                                        saveVerifiedPdf.launch(item.name)
                                    }) { Text("Сохранить PDF на устройство") }
                                }
                            }
                            if (item.caption.isNotBlank()) Text(item.caption)
                        }
                    }
                }
            }
        }
    }
    NestedBackHandler(enabled = privacyExpanded, onBack = onClosePrivacy)
    BoxWithConstraints(Modifier.fillMaxSize()) {
      val privacyHeight = (maxHeight * .35f).coerceIn(48.dp, 190.dp)
      Column(Modifier.fillMaxSize()) {
        val transportReady = encryption?.canUseLegacyTransport == true ||
            (encryption?.effectiveMode ==
                ru.pubchat.app.core.network.ConversationEffectiveMode.E2EE &&
                encryption?.cryptoReady == true)
        val sendEnabled = connection == "connected" && transportReady &&
            !encryptionLoading && !sending && encryptionError == null
        val blocking = encryptionLoading || encryptionError != null || !transportReady
        val undecrypted = messages.any { it.contentType == "e2ee" &&
            it.senderUid == dialog?.partnerUid && !decryptedE2ee.containsKey(it.uid) }
        val needsStatusPanel = privacyExpanded || blocking || connection != "connected" ||
            directoryChanged || directoryBusy || pendingEncryptedLoading || pendingEncryptedIds.isNotEmpty() ||
            onRetryPendingSend != null || rejectedSendReason != null || error != null || e2eeReceiveError != null || undecrypted
        if (needsStatusPanel) Column(Modifier.fillMaxWidth().heightIn(max = privacyHeight)
            .verticalScroll(rememberScrollState()).background(MaterialTheme.colorScheme.surface).testTag("dm-privacy-panel")) {
            if (privacyExpanded || connection != "connected") Text(
                listOfNotNull(if (privacyExpanded) dialog?.handle?.let { "@$it" } else null,
                    connectionLabel(connection)).joinToString(" · "),
                Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (privacyExpanded || blocking) Text(
                if (encryptionLoading) "Проверяем политику шифрования. Отправка приостановлена."
                else encryptionError ?: encryption?.explanation
                    ?: "Серверная политика неизвестна: отправка заблокирована.",
                Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = if (blocking) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (encryptionError != null || (encryption == null && !encryptionLoading)) {
                TextButton(onClick = onEncryptionRetry, modifier = Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp)) {
                    Text("Повторить проверку шифрования")
                }
            }
            if (privacyExpanded || directoryChanged || directoryBusy) {
                androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onCheckDirectory, enabled = dialog != null && !directoryBusy,
                        modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text(if (directoryBusy) "Проверяем каталог…" else "Проверить ключи устройств")
                    }
                    if (directoryChanged) TextButton(onClick = onAcknowledgeDirectory, enabled = !directoryBusy,
                        modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("Я заметил изменение")
                    }
                }
            }
            if (privacyExpanded || directoryChanged) directoryStatus?.let { Text(it, Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = if (directoryChanged) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
            if (pendingEncryptedLoading) {
                Text("Проверяем незавершённые E2EE-отправки…", Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
            }
            if (privacyExpanded && onCompareSafetyNumbers != null && dialog != null &&
                ru.pubchat.app.ui.components.safetyNumberUiAvailable(encryption, encryptionLoading, encryptionError, directoryChanged)) {
                TextButton(onClick = onCompareSafetyNumbers, enabled = !directoryBusy,
                    modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Сравнить коды устройств")
                }
            }
            pendingEncryptedIds.forEach { frontId ->
                TextButton(
                    onClick = { onRetryPendingEncrypted(frontId) },
                    enabled = !sending && encryption?.effectiveMode ==
                        ru.pubchat.app.core.network.ConversationEffectiveMode.E2EE &&
                        encryption?.cryptoReady == true,
                    modifier = Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp)
                ) { Text("Повторить сохранённую E2EE-отправку · " + frontId.take(8)) }
            }
            if (rejectedSendReason != null && onDismissRejectedSend != null) {
                RejectedSendActions(rejectedSendReason, sendEnabled && !pendingEncryptedLoading,
                    onRetryPendingSend, onDismissRejectedSend)
            } else onRetryPendingSend?.let { retry ->
                TextButton(onClick = retry, enabled = sendEnabled && !pendingEncryptedLoading,
                    modifier = Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp)) {
                    Text("Повторить неподтверждённую отправку")
                }
            }
            error?.let { Text(it, Modifier.padding(horizontal = 14.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error) }
            e2eeReceiveError?.let { Text(it, Modifier.padding(horizontal = 14.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error) }
            if (undecrypted) {
                TextButton(onClick = onRetryE2ee, modifier = Modifier.padding(horizontal = 10.dp).heightIn(min = 48.dp)) { Text("Повторить расшифровку E2EE") }
            }
            if (privacyExpanded) Text(if (encryption?.canUseLegacyTransport == true)
                "Обычные вложения до 2 МиБ. Отправка только после подтверждения."
                else "E2EE-файлы до 2 МиБ. Ключ остаётся только в зашифрованных сообщениях.",
                Modifier.padding(horizontal = 14.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (messages.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().testTag("chat-history").padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center) {
                Text(if (connection == "connected") "Можно начать с простого «привет»." else "Загружаем личный разговор…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        } else LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("chat-history"), state = listState,
            reverseLayout = true, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.Bottom)) {
            items(messages.asReversed(), key = ::messageRowKey) { message ->
                Column {
                    val trusted = decryptedE2ee[message.uid]
                    val safeMessage = if (message.contentType == "e2ee") message.copy(
                        content = when (trusted) {
                            is E2eeInboundPayload.Text -> "🔒 " + trusted.value
                            is E2eeInboundPayload.Attachment ->
                                "🔒 Защищённое вложение: " + trusted.name
                            else -> "🔒 E2EE-сообщение: не удалось проверить или расшифровать."
                        },
                        attachmentName = null, attachments = emptyList(), replyContent = null,
                    ) else message
                    RoomMessageCard(safeMessage, message.senderUid == currentAccountUid, null,
                        onSelect = { onSelect(message.uid) },
                        onSaveAttachment = onSaveAttachment,
                        onPreviewAttachment = onPreviewAttachment)
                    if (trusted is E2eeInboundPayload.Attachment) {
                        TextButton(
                            onClick = { startEncryptedPreview(trusted) },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        ) { Text("🔒 Открыть зашифрованное вложение") }
                    }
                    if (selectedUid == message.uid && message.contentType != "e2ee") {
                        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(onClick = { onActionMode("reply") }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Ответ") }
                            TextButton(onClick = { onAction("react") }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("👍") }
                            if (message.senderUid == currentAccountUid) TextButton(onClick = { onActionMode("edit") }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Изменить") }
                            if (message.senderUid == currentAccountUid) TextButton(onClick = { onAction("delete") }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Удалить") }
                            TextButton(onClick = { onAction("forward") }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Переслать") }
                            ru.pubchat.app.core.network.reportTarget(ru.pubchat.app.core.network.MessageReportSource.MESSENGER, message, currentAccountUid)?.let { target ->
                                if (onReport != null) TextButton(onClick = { onReport(target) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Пожаловаться") }
                            }
                        }
                        if (actionMode == "reply" || actionMode == "edit") {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(actionDraft, onActionDraft, Modifier.weight(1f), label = { Text(if (actionMode == "edit") "Новый текст" else "Ответ") })
                                TextButton(onClick = { onAction(actionMode) }, enabled = actionDraft.isNotBlank()) { Text("Готово") }
                            }
                        }
                    }
                }
            }
        }
        val encryptedReady = sendEnabled &&
            encryption?.effectiveMode == ru.pubchat.app.core.network.ConversationEffectiveMode.E2EE &&
            encryption?.cryptoReady == true && !pendingEncryptedLoading && pendingEncryptedIds.isEmpty() && plainPending == null
        val encryptedPicker = rememberLauncherForActivityResult(
            ActivityResultContracts.GetContent()
        ) { uri ->
            if (uri != null) onEncryptedAttach(uri)
        }
        val plainReady = sendEnabled && encryption?.canUseLegacyTransport == true &&
            !pendingEncryptedLoading && pendingEncryptedIds.isEmpty()
        var plainPickerPeer by remember(currentAccountUid, dialog?.partnerUid) { mutableStateOf<String?>(null) }
        val plainPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            val expected = plainPickerPeer
            plainPickerPeer = null
            if (uri != null && expected != null && expected == dialog?.partnerUid && plainReady && canSelectPlainAttachment && plainPending == null) {
                onPreparePlainAttachment(expected, uri)
            }
        }
        plainPending?.let { pending -> pending.plainAttachment?.let { attachment ->
            val sameDialog = attachment.matches(currentAccountUid, dialog?.partnerUid.orEmpty())
            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(attachment.name, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                    Text("${attachment.size} байт · обычная отправка (без E2EE); файл доступен серверу.", style = MaterialTheme.typography.bodySmall)
                    if (!sameDialog) Text("Ожидает в исходном диалоге; здесь отправить нельзя.")
                    else {
                        Text("Получатель: ${dialog?.displayName.orEmpty()}", style = MaterialTheme.typography.bodySmall)
                        if (encryption?.canUseLegacyTransport != true) Text("Режим не подтверждён как обычный. Отправка заблокирована.")
                    }
                    pending.rejectionReason?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (pending.retryBlocked) Text("Удалите отклонённый файл и выберите другое вложение. Текстовый черновик сохранён.", style = MaterialTheme.typography.bodySmall)
                    if (pending.attachmentAttempted && pending.rejectionReason == null) Text("Если подтверждение потеряно, проверьте историю. Повтор использует тот же идентификатор.", style = MaterialTheme.typography.bodySmall)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!pending.retryBlocked) TextButton(onClick = onSendPlainAttachment, enabled = sameDialog && plainReady) {
                            Text(if (sending) "Ожидаем подтверждения…" else if (pending.attachmentAttempted) "Повторить отправку" else "Отправить без E2EE")
                        }
                        TextButton(onClick = onDiscardPlainAttachment, enabled = !sending &&
                            (!pending.attachmentAttempted || pending.rejectionReason != null)) {
                            Text(if (pending.retryBlocked) "Удалить вложение" else if (pending.attachmentAttempted) "Снять ожидание" else "Отмена")
                        }
                    }
                }
            }
        } }
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (encryption?.canUseLegacyTransport == true) IconButton(
                onClick = { plainPickerPeer = dialog?.partnerUid; if (plainPickerPeer != null) plainPicker.launch("*/*") },
                enabled = plainReady && canSelectPlainAttachment && plainPending == null,
                modifier = Modifier.size(48.dp).semantics { contentDescription = "Выбрать обычное вложение без E2EE" },
            ) { Icon(painterResource(R.drawable.ic_attach_media), contentDescription = null, modifier = Modifier.size(22.dp)) }
            else IconButton(
                onClick = { encryptedPicker.launch("*/*") },
                enabled = encryptedReady && plainPending == null,
                modifier = Modifier.size(48.dp).semantics {
                    contentDescription = "Отправить файл со сквозным шифрованием"
                },
            ) { Icon(painterResource(R.drawable.ic_encrypted_attachment), contentDescription = null, modifier = Modifier.size(24.dp)) }
            Box(Modifier.weight(1f)) { Composer(draft, onDraft, sendEnabled && plainPending == null, onSend, padded = false, disabledHint =
                if (sending) "Отправка…" else if (connection != "connected") "Соединение…" else "Отправка недоступна") }
        }

      }
    }
}


// Audio is played only from a local AEAD-verified file, never from the public DM URL.
@Composable
private fun EncryptedAudioPreview(file: File) {
    val player = remember(file) { MediaPlayer() }
    var status by remember(file) { mutableStateOf("loading") }
    DisposableEffect(player) {
        player.setOnPreparedListener { status = "ready" }
        player.setOnCompletionListener {
            status = "ready"
            it.seekTo(0)
        }
        player.setOnErrorListener { _, _, _ ->
            status = "error"
            true
        }
        runCatching {
            player.setDataSource(file.absolutePath)
            player.prepareAsync()
        }.onFailure { status = "error" }
        onDispose { runCatching { player.release() } }
    }
    TextButton(onClick = {
        runCatching {
            if (status == "playing") {
                player.pause()
                status = "ready"
            } else {
                player.start()
                status = "playing"
            }
        }.onFailure { status = "error" }
    }, enabled = status == "ready" || status == "playing") {
        Text(if (status == "playing") "⏸ Пауза" else "▶ Прослушать")
    }
    if (status == "error") {
        Text("Не удалось воспроизвести E2EE-аудио", color = MaterialTheme.colorScheme.error)
    }
}


@Composable
private fun MessageCard(message: PubChatApi.ChatMessage, own: Boolean, onClick: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (own) Arrangement.End else Arrangement.Start) {
        Card(
            modifier = Modifier.widthIn(max = 320.dp).let { if (onClick != null) it.clickable(onClick = onClick) else it },
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (own) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            ),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!own) Text(message.senderName ?: "Участник PubChat",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary)
                if (message.replyToUid != null) Text("↪ Ответ на сообщение",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(if (message.contentType == "deleted") "Сообщение удалено"
                    else message.attachmentName?.let { "📎 $it" } ?: message.content,
                    style = MaterialTheme.typography.bodyMedium)
                message.reactions?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall)
                }
                if (own) Text(if (message.isRead) "✓✓ Прочитано" else "✓ Отправлено",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Composer(
    draft: String, onDraft: (String) -> Unit, enabled: Boolean,
    onSend: () -> Unit, padded: Boolean = true, onVoiceTap: (() -> Unit)? = null, disabledHint: String = "Соединение…",
) {
    val voiceMode = onVoiceTap != null && draft.isBlank()
    Row(Modifier.fillMaxWidth().then(if (padded) Modifier.padding(horizontal = 8.dp, vertical = 8.dp) else Modifier),
        verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicTextField(
            value = draft,
            onValueChange = onDraft,
            modifier = Modifier.weight(1f).testTag("chat-composer-input").heightIn(min = 48.dp, max = 136.dp),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp),
            decorationBox = { field ->
                // Keep the padding inside BasicTextField's decoration so its
                // entire 48dp surface is the real focus/touch target.
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp), contentAlignment = Alignment.CenterStart) {
                        if (draft.isEmpty()) Text(if (enabled) "Сообщение…" else disabledHint,
                            fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        field()
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (enabled && draft.isNotBlank()) onSend() }),
            maxLines = 5,
            enabled = enabled,
        )
        IconButton(
            onClick = { if (voiceMode) onVoiceTap?.invoke() else onSend() },
            enabled = enabled && (voiceMode || draft.isNotBlank()),
            modifier = Modifier.size(48.dp).semantics {
                    contentDescription = if (voiceMode) "Записать голосовое сообщение" else "Отправить сообщение"
                },
        ) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                .background(if (enabled && (voiceMode || draft.isNotBlank())) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(if (voiceMode) R.drawable.ic_voice_note else R.drawable.ic_send),
                    contentDescription = null, modifier = Modifier.size(22.dp),
                    tint = if (enabled && (voiceMode || draft.isNotBlank())) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun NotificationContent(
    notices: List<PubChatApi.Notice>,
    loading: Boolean,
    error: String?,
    onReload: () -> Unit,
    onOpen: (PubChatApi.Notice) -> Unit,
    onReadAll: () -> Unit,
    birthdayEnabled: Boolean,
    birthdayBusy: Boolean,
    birthdayError: String?,
    onBirthdayToggle: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Дни рождения друзей", style = MaterialTheme.typography.titleSmall)
                Text("Внутренние уведомления. Только друзья с разрешённым напоминанием; год рождения скрыт.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = birthdayEnabled, onCheckedChange = onBirthdayToggle, enabled = !birthdayBusy)
        }
        birthdayError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Требует внимания", style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = onReadAll, enabled = notices.any { !it.read }) { Text("Прочитать всё") }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (loading) CircularProgressIndicator()
        val pending = notices.filterNot { it.read }
        val archived = notices.filter { it.read }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            if (pending.isEmpty()) item { Text("Нет новых уведомлений") }
            items(pending, key = { "new:${it.uid}" }) { notice ->
                Card(Modifier.fillMaxWidth().clickable { onOpen(notice) }) {
                    Column(Modifier.padding(14.dp)) {
                        Text(notice.title, fontWeight = FontWeight.Bold)
                        Text(notice.body)
                        Text("Открыть", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            if (archived.isNotEmpty()) {
                item { Text("Прочитанные", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp)) }
                items(archived, key = { "read:${it.uid}" }) { notice ->
                    Card(Modifier.fillMaxWidth().clickable { onOpen(notice) }) {
                        Column(Modifier.padding(12.dp)) {
                            Text(notice.title)
                            Text(notice.body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item { TextButton(onClick = onReload) { Text("Обновить") } }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun RejectedSendActions(reason: String, retryEnabled: Boolean, onRetry: (() -> Unit)?, onDismiss: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 12.dp)) {
        Text("Отправка отклонена. Черновик сохранён.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
        Text(reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (onRetry != null) TextButton(onClick = onRetry, enabled = retryEnabled,
                modifier = Modifier.heightIn(min = 48.dp)) { Text("Повторить отправку") }
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp).testTag("dismiss-rejected-send")) {
                Text("Снять ожидание")
            }
        }
    }
}

private fun mergeMessage(messages: List<PubChatApi.ChatMessage>, incoming: PubChatApi.ChatMessage): List<PubChatApi.ChatMessage> =
    mergeCanonicalMessage(messages, incoming)

private fun connectionLabel(value: String) = when (value) {
    "connecting" -> "Подключаемся"
    "authenticating" -> "Проверяем сессию"
    "connected" -> "В эфире"
    "disconnected" -> "Связь потеряна"
    "reconnecting" -> "Восстанавливаем связь…"
    "restricted" -> "Доступ ограничен"
    else -> "Не подключено"
}

private fun intentLabel(value: String) = when (value) {
    "meet" -> "Знакомства"
    "games" -> "Игры"
    "friends" -> "Друзья"
    "quiet" -> "Спокойное общение"
    else -> "Открыт к общению"
}
