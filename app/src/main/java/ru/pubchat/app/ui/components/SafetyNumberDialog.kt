package ru.pubchat.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import ru.pubchat.app.core.crypto.SafetyNumberComparison
import ru.pubchat.app.core.network.ConversationEffectiveMode
import ru.pubchat.app.core.network.MessengerEncryptionStatus
import java.util.concurrent.atomic.AtomicBoolean

internal fun safetyNumberUiAvailable(policy: MessengerEncryptionStatus?, loading: Boolean, error: String?,
    directoryChanged: Boolean): Boolean = !loading && error == null && !directoryChanged &&
    policy?.effectiveMode == ConversationEffectiveMode.E2EE && policy?.cryptoReady == true

@Composable
internal fun SafetyNumberDialog(ownerUid: String, peerUid: String,
    load: ((SafetyNumberComparison?, String?) -> Unit) -> Unit, onDismiss: () -> Unit) {
    var result by remember(ownerUid, peerUid) { mutableStateOf<SafetyNumberComparison?>(null) }
    var busy by remember(ownerUid, peerUid) { mutableStateOf(false) }
    var failure by remember(ownerUid, peerUid) { mutableStateOf<String?>(null) }
    val alive = remember(ownerUid, peerUid) { AtomicBoolean(true) }
    DisposableEffect(alive) { alive.set(true); onDispose { alive.set(false) } }
    fun refresh() {
        if (busy) return
        busy = true; result = null; failure = null
        load { value, reason ->
            if (alive.get()) {
                busy = false
                if (value != null && value.matches(ownerUid, peerUid)) result = value
                else failure = reason ?: "Диалог изменился. Откройте проверку заново."
            }
        }
    }
    LaunchedEffect(ownerUid, peerUid) { refresh() }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Коды сравнения устройств") }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Сравните коды на двух устройствах лично или через независимый доверенный канал. Каталог ключей сам по себе не подтверждает личность.")
            Text("Не проверено: Android пока не сохраняет результат ручной сверки. Этот экран не меняет доверие или режим шифрования.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            result?.let { current ->
                Text("Это устройство: …${current.ownDeviceUid.takeLast(8)}", style = MaterialTheme.typography.labelLarge)
                current.numbers.forEach { device ->
                    Text("Устройство собеседника: …${device.deviceUid.takeLast(8)}", style = MaterialTheme.typography.labelMedium)
                    SelectionContainer { Text(device.number, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium) }
                    HorizontalDivider()
                }
                Text("Коды рассчитаны для каталога на момент проверки. При изменении устройств обновите список и сравните заново.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
        dismissButton = { TextButton(onClick = ::refresh, enabled = !busy) { Text(if (failure != null) "Повторить" else "Обновить") } })
}
