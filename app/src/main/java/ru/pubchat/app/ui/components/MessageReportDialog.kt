package ru.pubchat.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.pubchat.app.AppController
import ru.pubchat.app.core.network.*

@Composable
internal fun MessageReportDialog(ownerUid: String, target: MessageReportTarget, controller: AppController, onDismiss: () -> Unit) {
    var category by remember(ownerUid, target.uid) { mutableStateOf<ReportCategory?>(null) }
    var description by remember(ownerUid, target.uid) { mutableStateOf("") }
    var busy by remember(ownerUid, target.uid) { mutableStateOf(false) }
    var receipt by remember(ownerUid, target.uid) { mutableStateOf<ReportReceipt?>(null) }
    var error by remember(ownerUid, target.uid) { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Пожаловаться на сообщение") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val result = receipt
                if (result != null) {
                    Text(if (result.deduplicated) "Такая жалоба уже зарегистрирована." else "Жалоба отправлена.")
                    Text("Статус можно проверить в профиле: Мои жалобы.")
                } else {
                    Text("Выбранное сообщение", style = MaterialTheme.typography.labelLarge)
                    Text(target.preview, style = MaterialTheme.typography.bodyMedium)
                    Text("Причина", style = MaterialTheme.typography.labelLarge)
                    ReportCategory.values().forEach { value ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = category == value, onClick = { category = value }, enabled = !busy)
                            Text(value.label)
                        }
                    }
                    OutlinedTextField(description, { if (it.length <= 2000) description = it }, enabled = !busy,
                        label = { Text("Дополнительное пояснение (необязательно)") },
                        supportingText = { Text("${description.length}/2000") }, modifier = Modifier.fillMaxWidth())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            if (receipt != null) TextButton(onClick = onDismiss) { Text("Закрыть") }
            else TextButton(enabled = category != null && !busy, onClick = {
                val chosen = category ?: return@TextButton
                if (!busy) {
                    busy = true; error = null
                    controller.submitMessageReport(ownerUid, target, chosen, description) { result, failure ->
                        busy = false; receipt = result; error = failure
                    }
                }
            }) { Text("Отправить жалобу") }
        },
        dismissButton = { if (receipt == null) TextButton(enabled = !busy, onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
internal fun OwnReportsDialog(ownerUid: String, controller: AppController, onDismiss: () -> Unit) {
    var rows by remember(ownerUid) { mutableStateOf<List<OwnReport>>(emptyList()) }
    var nextOffset by remember(ownerUid) { mutableStateOf<Int?>(0) }
    var busy by remember(ownerUid) { mutableStateOf(false) }
    var failure by remember(ownerUid) { mutableStateOf<String?>(null) }
    fun load(offset: Int) {
        if (busy) return
        busy = true; failure = null
        controller.loadOwnReports(ownerUid, offset) { page, error ->
            busy = false; failure = error
            if (page != null) {
                rows = ((if (offset == 0) emptyList() else rows) + page.rows).distinctBy { it.uid }
                nextOffset = page.nextOffset
            }
        }
    }
    LaunchedEffect(ownerUid) { load(0) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Мои жалобы") }, text = {
        Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (!busy && failure == null && rows.isEmpty()) Text("Обращений пока нет.")
            rows.forEach { item ->
                val label = ReportCategory.values().firstOrNull { it.code == item.category }?.label ?: "Жалоба"
                val status = when (item.status) { "triage" -> "На рассмотрении"; "in_review" -> "Проверяется"; "escalated" -> "Передана специалисту"; "resolved" -> "Решена"; else -> "Отклонена" }
                Text(label, style = MaterialTheme.typography.titleSmall)
                Text("$status · ${item.createdAt.take(10)}", style = MaterialTheme.typography.bodySmall)
                item.explanation?.let { Text(it) }
                HorizontalDivider()
            }
            nextOffset?.let { offset -> if (!busy) TextButton(onClick = { load(offset) }) { Text(if (failure != null) "Повторить" else "Загрузить ещё") } }
            if (!busy) TextButton(onClick = { load(0) }) { Text("Обновить") }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } })
}
