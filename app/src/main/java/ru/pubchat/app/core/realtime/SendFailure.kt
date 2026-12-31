package ru.pubchat.app.core.realtime

import ru.pubchat.app.core.DraftSnapshot

/** Definitive means this attempt is known not to have persisted a message.
 * Never infer it from a generic server error, timeout, or duplicate response. */
data class SendFailure(
    val message: String,
    val definitive: Boolean = false,
    val permanentPayload: Boolean = false,
    // True only when the exact local callback proves no message was queued or sent.
    val notDispatched: Boolean = false,
)

/** An ordinary Space text send returning false proves non-dispatch for
 * this exact attempt, never for a previous attempt awaiting its server echo. */
internal fun dispatchSpaceText(sendSpaceMessage: () -> Boolean): SendFailure? =
    if (sendSpaceMessage()) null else SendFailure(
        "Соединение ещё не готово. Сообщение не отправлено.", definitive = true, notDispatched = true)

/** Only correlated, pre-persistence backend error types are definitive.
 * Space's generic failure can also follow a successful write; keep its ID. */
internal fun realtimeSendFailure(frameType: String, errorType: String): SendFailure {
    if (frameType == "duplicate_pending" || frameType == "duplicate_ignored") {
        return SendFailure("Повтор обнаружен сервером. Проверьте историю перед повторной отправкой.")
    }
    val reason = when (errorType) {
        "dm_not_allowed" -> "Личные сообщения этому человеку недоступны"
        "conversation_requires_e2ee" -> "Для этого диалога требуется E2EE"
        "capability_restricted" -> "Сервер ограничил отправку сообщений"
        "invalid_receiver" -> "Получатель недоступен"
        "reply_target_unavailable" -> "Сообщение для ответа недоступно"
        "unsupported_content_type" -> "Тип сообщения недоступен"
        "upload_content_mismatch" -> "Содержимое файла не соответствует его типу"
        "upload_type_not_allowed" -> "Этот тип файла не поддерживается"
        "upload_too_large" -> "Файл превышает допустимый размер"
        else -> "Отправка не подтверждена сервером"
    }
    val permanentPayload = frameType == "error" && errorType in setOf(
        "upload_content_mismatch", "upload_type_not_allowed", "upload_too_large",
    )
    val definitive = frameType == "error" && (permanentPayload || errorType in setOf(
        "dm_not_allowed", "conversation_requires_e2ee", "capability_restricted",
        "invalid_receiver", "reply_target_unavailable", "unsupported_content_type",
    ))
    // Upload validation happens before message persistence. Retrying the
    // identical rejected payload cannot fix its format or size.
    return SendFailure(reason, definitive, permanentPayload)
}

internal data class RoomPendingSend(
    val frontId: String,
    val roomUid: String,
    val text: String,
    val replyUid: String?,
    val status: String = "sending",
    val draftSnapshot: DraftSnapshot? = null,
    val replyContent: String? = null,
    val replySenderName: String? = null,
    val createdAt: String = java.time.Instant.now().toString(),
    val attempt: Int = 0,
    val rejectionReason: String? = null,
    val priorUncertainAttempt: Boolean = false,
    val retryBlocked: Boolean = false,
    val priorTransportAttempt: Boolean = false,
    val currentAttemptNotDispatched: Boolean = false,
) {
    fun begin() = if (retryBlocked) this else copy(status = "sending", attempt = attempt + 1, rejectionReason = null,
        priorUncertainAttempt = priorUncertainAttempt || (attempt > 0 && rejectionReason == null && !currentAttemptNotDispatched),
        priorTransportAttempt = priorTransportAttempt || (attempt > 0 && !currentAttemptNotDispatched),
        currentAttemptNotDispatched = false)
    fun fail(failure: SendFailure, exactAttempt: Int? = null): RoomPendingSend? {
        if (exactAttempt != null && attempt != exactAttempt) return null
        val local = failure.definitive && failure.notDispatched && exactAttempt != null
        val updated = copy(currentAttemptNotDispatched = currentAttemptNotDispatched || local)
        if (failure.definitive && !priorUncertainAttempt && (exactAttempt != null || !priorTransportAttempt))
            return updated.copy(status = "rejected", rejectionReason = failure.message,
                retryBlocked = retryBlocked || failure.permanentPayload)
        if (status == "rejected") return null
        return updated.copy(status = "uncertain", rejectionReason = null, retryBlocked = false)
    }
    val canDismiss: Boolean get() = status == "rejected" && rejectionReason != null && !priorUncertainAttempt
}
