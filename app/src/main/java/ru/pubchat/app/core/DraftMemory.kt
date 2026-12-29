package ru.pubchat.app.core

import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

internal data class DraftSnapshot(val text: String, val revision: Long)

/** Session-local, text-only drafts. A send acknowledges a specific revision,
 * never the current screen or a later edit that happens to have equal text. */
internal class DraftMemory(private val drafts: MutableMap<String, DraftSnapshot> = linkedMapOf()) {
    private var revision = 0L

    fun snapshot(target: String?): DraftSnapshot = target?.let { drafts[it] } ?: DraftSnapshot("", 0)
    fun read(target: String?): String = snapshot(target).text

    fun write(target: String?, value: String) {
        if (target.isNullOrBlank() || read(target) == value) return
        drafts.remove(target)
        if (value.isNotEmpty()) drafts[target] = DraftSnapshot(value, ++revision)
        else revision++
        while (drafts.size > 100) drafts.remove(drafts.keys.first())
    }

    fun clearIfUnchanged(target: String, sent: DraftSnapshot): Boolean {
        if (sent.text.isEmpty() || snapshot(target) != sent) return false
        write(target, "")
        return true
    }

    fun forTarget(target: () -> String?) = object : ReadWriteProperty<Any?, String> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): String = read(target())
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String) = write(target(), value)
    }
}

/** Only server-confirmed, immutable identity is allowed to key a private scope. */
internal data class DraftIdentity(val accountUid: String, val personaUid: String) {
    init { require(accountUid.isNotBlank() && personaUid.isNotBlank()) }
}

internal fun unreadAfterMessage(previous: Int, own: Boolean, visible: Boolean, duplicate: Boolean): Int =
    when {
        visible -> 0
        own || duplicate -> previous
        else -> previous + 1
    }
