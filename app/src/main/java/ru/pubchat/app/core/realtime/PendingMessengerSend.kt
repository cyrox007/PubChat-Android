package ru.pubchat.app.core.realtime

import ru.pubchat.app.core.DraftSnapshot

/**
 * One pending server-confirmed Messenger send at a time.
 * The draft is retained until a matching server echo arrives.
 */
internal data class PendingMessengerSend(
    val frontId: String,
    val peerUid: String,
    val text: String,
    val encrypted: Boolean = false,
    val draftSnapshot: DraftSnapshot? = null,
    val sending: Boolean = true,
    val attempt: Int = 0,
    val rejectionReason: String? = null,
    val priorUncertainAttempt: Boolean = false,
    val plainAttachment: PlainMessageAttachment? = null,
    val attachmentAttempted: Boolean = false,
    val retryBlocked: Boolean = false,
    val priorTransportAttempt: Boolean = false,
    val currentAttemptNotDispatched: Boolean = false,
) {
    fun canRetryEncrypted(peerUid: String, draft: String): Boolean =
        encrypted && this.peerUid == peerUid && this.text == draft.trim()

    fun matchesEcho(frontId: String, peerUid: String): Boolean =
        this.frontId == frontId && this.peerUid == peerUid

    fun shouldClearDraft(currentDraft: String): Boolean =
        plainAttachment == null && currentDraft.trim() == text
}

/** Per-peer pending sends survive leaving/reopening a conversation in the same
 * immutable identity scope. Never replace an unresolved frontId. */
internal class PendingMessengerBook(
    private val entries: MutableMap<String, PendingMessengerSend> = linkedMapOf(),
) {
    fun get(peer: String?): PendingMessengerSend? = peer?.let(entries::get)
    fun find(frontId: String): PendingMessengerSend? = entries.values.singleOrNull { it.frontId == frontId }
    fun hasPlainAttachment(): Boolean = entries.values.any { it.plainAttachment != null }
    fun stageAttachment(send: PendingMessengerSend): Boolean {
        if (send.plainAttachment == null || entries.containsKey(send.peerUid) || hasPlainAttachment()) return false
        if (find(send.frontId) != null) return false
        entries[send.peerUid] = send.copy(sending = false, attempt = 0, attachmentAttempted = false)
        return true
    }
    fun discardUnsentOrRejectedAttachment(peer: String, frontId: String): Boolean {
        val pending = get(peer)?.takeIf { it.frontId == frontId && it.plainAttachment != null } ?: return false
        if (pending.sending || pending.priorUncertainAttempt ||
            (pending.attachmentAttempted && pending.rejectionReason == null)) return false
        entries.remove(peer)
        return true
    }
    fun begin(send: PendingMessengerSend): Boolean {
        val old = entries[send.peerUid]
        // Attachments must still be staged; a captured callback cannot
        // recreate an attachment after the user has removed it.
        if (send.retryBlocked || (send.plainAttachment != null && old == null)) return false
        if (old != null && (old.frontId != send.frontId || old.retryBlocked)) return false
        if (entries.values.any { it.frontId == send.frontId && it.peerUid != send.peerUid }) return false
        entries[send.peerUid] = (old ?: send).copy(
            sending = true, attempt = (old?.attempt ?: 0) + 1, rejectionReason = null,
            attachmentAttempted = (old ?: send).plainAttachment != null,
            priorUncertainAttempt = old?.priorUncertainAttempt == true ||
                (old != null && old.attempt > 0 && old.rejectionReason == null && !old.currentAttemptNotDispatched),
            priorTransportAttempt = old?.priorTransportAttempt == true ||
                (old != null && old.attempt > 0 && !old.currentAttemptNotDispatched),
            currentAttemptNotDispatched = false,
        )
        return true
    }
    fun uncertain(frontId: String, attempt: Int? = null): Boolean {
        val old = find(frontId) ?: return false
        if (attempt != null && old.attempt != attempt) return false
        if (old.rejectionReason != null) return false
        entries[old.peerUid] = old.copy(sending = false)
        return true
    }
    fun fail(frontId: String, failure: SendFailure, attempt: Int? = null): Boolean {
        val old = find(frontId) ?: return false
        if (attempt != null && old.attempt != attempt) return false
        // An unversioned WS error can only be attributed to the current
        // attempt when no previous attempt could have entered transport.
        // The exact local callback is the only evidence of non-dispatch.
        val local = failure.definitive && failure.notDispatched && attempt != null
        val updated = old.copy(currentAttemptNotDispatched = old.currentAttemptNotDispatched || local)
        if (!failure.definitive || old.priorUncertainAttempt || (attempt == null && old.priorTransportAttempt)) {
            if (local) entries[old.peerUid] = updated
            return uncertain(frontId, attempt)
        }
        entries[old.peerUid] = updated.copy(sending = false, rejectionReason = failure.message,
            retryBlocked = old.retryBlocked || failure.permanentPayload)
        return true
    }
    fun dismissRejected(peer: String, frontId: String): Boolean {
        val old = entries[peer]?.takeIf { it.matchesEcho(frontId, peer) } ?: return false
        if (old.sending || old.rejectionReason == null || old.priorUncertainAttempt) return false
        entries.remove(peer)
        return true
    }
    fun disconnectPlain() {
        entries.values.filter { !it.encrypted && it.sending }.toList().forEach { uncertain(it.frontId) }
    }
    fun confirm(frontId: String, peer: String, drafts: ru.pubchat.app.core.DraftMemory): Boolean {
        val old = entries[peer]?.takeIf { it.matchesEcho(frontId, peer) } ?: return false
        if (old.plainAttachment != null && !old.attachmentAttempted) return false
        if (old.plainAttachment == null) old.draftSnapshot?.let { drafts.clearIfUnchanged(peer, it) }
        entries.remove(peer)
        return true
    }
}
