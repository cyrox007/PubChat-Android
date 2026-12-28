package ru.pubchat.app.core

import org.junit.Assert.*
import org.junit.Test

class DraftMemoryTest {
    @Test fun textIsRestoredOnlyForItsExactTargetAndIdentityScope() {
        val first = DraftMemory()
        var target: String? = "a"
        var draft by first.forTarget { target }
        draft = "Alfa"
        target = "b"
        assertEquals("", draft)
        draft = "Beta"
        target = "a"
        assertEquals("Alfa", draft)
        draft = ""
        target = "b"
        assertEquals("Beta", draft)
        assertEquals("", first.read("a"))
        assertEquals("", DraftMemory().read("b"))
        target = null
        draft = "Never store without target"
        assertEquals("", draft)
    }
    @Test fun boundedMemoryKeepsLatestWrites() {
        val drafts = DraftMemory()
        repeat(101) { drafts.write(it.toString(), "value-$it") }
        assertEquals("", drafts.read("0"))
        assertEquals("value-100", drafts.read("100"))
    }
}
