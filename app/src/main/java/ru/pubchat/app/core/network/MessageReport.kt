package ru.pubchat.app.core.network

import org.json.JSONObject
import java.util.UUID

internal enum class MessageReportSource(val code: String) { SPACE("space_message"), MESSENGER("messenger_message") }
internal enum class ReportCategory(val code: String, val label: String) {
    SPAM("spam", "Спам"), HARASSMENT("harassment", "Преследование"), SEXUAL("sexual", "Сексуальный контент"),
    VIOLENCE("violence", "Насилие"), PRIVACY("privacy", "Нарушение приватности"), IMPERSONATION("impersonation", "Выдача себя за другого"),
    FRAUD("fraud", "Мошенничество"), HATE("hate", "Ненависть"), SELF_HARM("self_harm", "Самоповреждение"),
    MINOR_SAFETY("minor_safety", "Безопасность детей"), OTHER("other", "Другое")
}
internal data class MessageReportTarget(val source: MessageReportSource, val uid: String, val preview: String)
private fun validUuid(value: String): Boolean = runCatching { UUID.fromString(value).toString().equals(value, ignoreCase = true) }.getOrDefault(false)
internal fun reportTarget(source: MessageReportSource, message: PubChatApi.ChatMessage, owner: String): MessageReportTarget? {
    // Never use a decrypted projection here; only canonical server messages are eligible.
    // A repeated canonical WS message is projected as "sent" by mergeCanonicalMessage;
    // that is confirmed, unlike a local sending/uncertain/rejected optimistic entry.
    if (!validUuid(message.uid) || message.senderUid.isNullOrBlank() || message.senderUid == owner ||
        message.contentType !in setOf("text", "audio", "voice", "image", "video", "file") ||
        (message.deliveryState != null && message.deliveryState != "sent") || message.uid == message.frontId ||
        (source == MessageReportSource.MESSENGER && message.receiverUid != null && message.receiverUid != owner)) return null
    val preview = if (message.attachments.isNotEmpty()) "Вложение: " + message.attachments.joinToString { it.name }
        else if (message.contentType == "text") message.content else "Сообщение с вложением"
    return MessageReportTarget(source, message.uid, preview.take(240))
}
internal fun messageReportPayload(target: MessageReportTarget, category: ReportCategory, description: String): JSONObject {
    require(validUuid(target.uid) && description.length <= 2000)
    return JSONObject().put("source_type", target.source.code).put("source_uid", target.uid)
        .put("category", category.code).put("description", description.trim().takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
}
internal data class ReportReceipt(val uid: String, val deduplicated: Boolean)
internal fun parseReportReceipt(response: JSONObject, target: MessageReportTarget, category: ReportCategory): ReportReceipt {
    require(response.optString("status") == "ok")
    val item = response.getJSONObject("report")
    require(item.optString("source_type") == target.source.code && item.optString("source_uid") == target.uid && item.optString("category") == category.code)
    val uid = item.getString("uid"); require(validUuid(uid))
    return ReportReceipt(uid, item.getBoolean("deduplicated"))
}
internal data class OwnReport(val uid: String, val category: String, val status: String, val createdAt: String, val explanation: String?)
internal data class OwnReportPage(val rows: List<OwnReport>, val nextOffset: Int?)
internal fun parseOwnReports(response: JSONObject, offset: Int, limit: Int): OwnReportPage {
    require(response.optString("status") == "ok")
    val page = response.getJSONObject("pagination")
    val data = response.getJSONArray("reports")
    val count = page.getInt("count"); val total = page.getInt("total")
    require(page.getInt("offset") == offset && page.getInt("limit") == limit && count == data.length() && count in 0..limit && total >= 0)
    val rows = (0 until count).map { i ->
        val item = data.getJSONObject(i)
        val uid = item.getString("uid"); require(validUuid(uid))
        val category = item.getString("category"); require(ReportCategory.values().any { it.code == category })
        val status = item.getString("status"); require(status in setOf("triage", "in_review", "escalated", "resolved", "dismissed"))
        OwnReport(uid, category, status, item.getString("created_at"), item.optString("public_explanation").takeUnless { it.isBlank() || it == "null" })
    }
    require(rows.distinctBy { it.uid }.size == rows.size)
    return OwnReportPage(rows, (offset + count).takeIf { count > 0 && it < total })
}
internal fun reportError(error: Throwable): String = when ((error as? PubChatApi.ApiFailure)?.code) {
    401 -> "Войдите снова и повторите попытку."
    403, 404 -> "Сервер не разрешил жалобу или сообщение больше недоступно."
    409 -> "Жалоба на это сообщение недоступна."
    429 -> "Слишком много обращений. Повторите позже."
    else -> "Не удалось подтвердить результат. Повторите попытку."
}
