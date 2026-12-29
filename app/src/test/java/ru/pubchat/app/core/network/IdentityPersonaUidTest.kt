package ru.pubchat.app.core.network

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class IdentityPersonaUidTest {
    @Test fun immutablePersonaProjectionSurvivesHandleRename() {
        assertEquals("persona-1", identityPersonaUid(JSONObject("""{"persona":{"uid":"persona-1","handle":"old"},"user":{"uid":"account","persona_uid":"persona-1"}}""")))
        assertEquals("persona-1", identityPersonaUid(JSONObject("""{"persona":{"uid":"persona-1","handle":"new"}}""")))
        assertEquals("persona-1", identityPersonaUid(JSONObject("""{"user":{"uid":"account","persona_uid":"persona-1","username":"old"}}""")))
    }

    @Test(expected = IllegalArgumentException::class)
    fun conflictingCanonicalAndCompatibilityUidRejected() {
        identityPersonaUid(JSONObject("""{"persona":{"uid":"p1"},"user":{"persona_uid":"p2"}}"""))
    }

    @Test(expected = IllegalStateException::class)
    fun noHandleOrAccountFallbackWhenPersonaUnknown() {
        identityPersonaUid(JSONObject("""{"user":{"uid":"account","username":"handle"},"persona":null}"""))
    }
}
