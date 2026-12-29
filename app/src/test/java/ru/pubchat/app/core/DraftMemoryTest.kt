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
    @Test fun lateAcknowledgementDoesNotClearRecreatedEqualTextOrAnotherTarget() {
        val drafts = DraftMemory()
        drafts.write("a", "Отправлено")
        val sent = drafts.snapshot("a")
        drafts.write("b", "Другой диалог")
        drafts.write("a", "Новая правка")
        drafts.write("a", "Отправлено")
        assertFalse(drafts.clearIfUnchanged("a", sent))
        assertEquals("Отправлено", drafts.read("a"))
        assertEquals("Другой диалог", drafts.read("b"))
        assertTrue(drafts.clearIfUnchanged("a", drafts.snapshot("a")))
        assertEquals("", drafts.read("a"))
    }

    @Test fun scopeUsesImmutableAccountAndPersonaAndUnreadIgnoresOwnEcho() {
        assertEquals(DraftIdentity("account", "persona"), DraftIdentity("account", "persona"))
        assertNotEquals(DraftIdentity("account", "persona"), DraftIdentity("account", "other-persona"))
        assertNotEquals(DraftIdentity("account", "persona"), DraftIdentity("other-account", "persona"))
        assertEquals(2, unreadAfterMessage(2, own = true, visible = false, duplicate = false))
        assertEquals(2, unreadAfterMessage(2, own = false, visible = false, duplicate = true))
        assertEquals(3, unreadAfterMessage(2, own = false, visible = false, duplicate = false))
        assertEquals(0, unreadAfterMessage(2, own = false, visible = true, duplicate = false))
    }

    @Test fun boundedMemoryKeepsLatestWrites() {
        val drafts = DraftMemory()
        repeat(101) { drafts.write(it.toString(), "value-$it") }
        assertEquals("", drafts.read("0"))
        assertEquals("value-100", drafts.read("100"))
    }
}
