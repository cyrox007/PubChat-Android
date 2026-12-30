package ru.pubchat.app.core.realtime

import ru.pubchat.app.core.DraftSnapshot

/** Definitive means this attempt is known not to have persisted a message.
 * Never infer it from a generic server error, timeout, or duplicate response. */
data class SendFailure(val message: String, val definitive: Boolean = false)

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
    val definitive = frameType == "error" && errorType in setOf(
        "dm_not_allowed", "conversation_requires_e2ee", "capability_restricted",
        "invalid_receiver", "reply_target_unavailable", "unsupported_content_type",
        // These are emitted by the shared upload validator before either
        // PrivateMessage.create_private_message or Message.create_message.
        "upload_content_mismatch", "upload_type_not_allowed", "upload_too_large",
    )
    return SendFailure(reason, definitive)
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
) {
    fun begin() = copy(status = "sending", attempt = attempt + 1, rejectionReason = null,
        priorUncertainAttempt = priorUncertainAttempt || (attempt > 0 && rejectionReason == null))
    fun fail(failure: SendFailure, exactAttempt: Int? = null): RoomPendingSend? {
        if (exactAttempt != null && attempt != exactAttempt) return null
        if (failure.definitive && !priorUncertainAttempt && (exactAttempt != null || attempt <= 1))
            return copy(status = "rejected", rejectionReason = failure.message)
        if (status == "rejected") return null
        return copy(status = "uncertain", rejectionReason = null)
    }
    val canDismiss: Boolean get() = status == "rejected" && rejectionReason != null && !priorUncertainAttempt
}
