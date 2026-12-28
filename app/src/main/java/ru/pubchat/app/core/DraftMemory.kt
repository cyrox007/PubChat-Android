package ru.pubchat.app.core

import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Text-only, tab/session-local equivalent. Account/active identity scope is
 * supplied by the owning Compose shell; never persist private drafts. */
internal class DraftMemory(private val drafts: MutableMap<String, String> = linkedMapOf()) {
    fun read(target: String?): String = target?.let { drafts[it] }.orEmpty()
    fun write(target: String?, value: String) {
        if (target.isNullOrBlank()) return
        drafts.remove(target)
        if (value.isNotEmpty()) drafts[target] = value
        while (drafts.size > 100) drafts.remove(drafts.keys.first())
    }
    fun forTarget(target: () -> String?) = object : ReadWriteProperty<Any?, String> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): String = read(target())
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String) = write(target(), value)
    }
}
