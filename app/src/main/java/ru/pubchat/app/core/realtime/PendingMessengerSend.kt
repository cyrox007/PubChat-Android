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
) {
    fun canRetryEncrypted(peerUid: String, draft: String): Boolean =
        encrypted && this.peerUid == peerUid && this.text == draft.trim()

    fun matchesEcho(frontId: String, peerUid: String): Boolean =
        this.frontId == frontId && this.peerUid == peerUid

    fun shouldClearDraft(currentDraft: String): Boolean =
        currentDraft.trim() == text
}

/** Per-peer pending sends survive leaving/reopening a conversation in the same
 * immutable identity scope. Never replace an unresolved frontId. */
internal class PendingMessengerBook(
    private val entries: MutableMap<String, PendingMessengerSend> = linkedMapOf(),
) {
    fun get(peer: String?): PendingMessengerSend? = peer?.let(entries::get)
    fun find(frontId: String): PendingMessengerSend? = entries.values.singleOrNull { it.frontId == frontId }
    fun begin(send: PendingMessengerSend): Boolean {
        val old = entries[send.peerUid]
        if (old != null && old.frontId != send.frontId) return false
        if (entries.values.any { it.frontId == send.frontId && it.peerUid != send.peerUid }) return false
        entries[send.peerUid] = (old ?: send).copy(sending = true, attempt = (old?.attempt ?: 0) + 1)
        return true
    }
    fun uncertain(frontId: String, attempt: Int? = null): Boolean {
        val old = find(frontId) ?: return false
        if (attempt != null && old.attempt != attempt) return false
        entries[old.peerUid] = old.copy(sending = false)
        return true
    }
    fun disconnectPlain() {
        entries.values.filter { !it.encrypted && it.sending }.toList().forEach { uncertain(it.frontId) }
    }
    fun confirm(frontId: String, peer: String, drafts: ru.pubchat.app.core.DraftMemory): Boolean {
        val old = entries[peer]?.takeIf { it.matchesEcho(frontId, peer) } ?: return false
        old.draftSnapshot?.let { drafts.clearIfUnchanged(peer, it) }
        entries.remove(peer)
        return true
    }
}
