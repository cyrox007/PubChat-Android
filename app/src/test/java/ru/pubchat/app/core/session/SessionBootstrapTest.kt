package ru.pubchat.app.core.session

import org.junit.Assert.*
import org.junit.Test
import ru.pubchat.app.core.network.PubChatApi
import java.io.IOException
import java.net.SocketTimeoutException

class SessionBootstrapTest {
    private data class Stored(var access: Boolean = true, var refresh: Boolean = true) {
        var clears = 0
    }

    // Each restore invocation stands for a fresh controller over the same store.
    // No production tokens are used. Actual Android Keystore/process QA is separate.
    private fun restore(
        stored: Stored,
        identity: () -> String = { "verified" },
        spaces: () -> List<String> = { listOf("room") },
    ): SessionBootstrap.Result<String, List<String>> {
        val result = SessionBootstrap.restore(
            hasCredentials = { stored.access || stored.refresh },
            loadIdentity = identity,
            identityRejected = { it is PubChatApi.ApiFailure && SessionBootstrap.identityRejected(it.code, it.message) },
            loadSpaces = spaces,
        )
        if (result == SessionBootstrap.Result.Rejected) {
            stored.access = false
            stored.refresh = false
            stored.clears++
        }
        return result
    }

    @Test fun noStoredCredentialDoesNotQueryServer() {
        val stored = Stored(false, false)
        val result = restore(stored, { error("identity must not be loaded") }, { error("catalog must not be loaded") })
        assertEquals(SessionBootstrap.Result.Missing, result)
        assertEquals(0, stored.clears)
    }

    @Test fun transientIdentityAndRefreshFailuresPreserveSessionAcrossFreshBootstrap() {
        for (error in listOf(
            IOException("offline"), SocketTimeoutException("timeout"),
            PubChatApi.ApiFailure(429, "busy"), PubChatApi.ApiFailure(503, "unavailable"),
            PubChatApi.ApiFailure(403, "restricted"),
            PubChatApi.ApiFailure(401, "HTTP 401"),
            PubChatApi.ApiFailure(401, "Не удалось получить защитный токен"),
        )) {
            val stored = Stored()
            var catalogCalls = 0
            assertEquals(SessionBootstrap.Result.Unavailable, restore(stored, { throw error }, { catalogCalls++; emptyList() }))
            assertEquals(0, catalogCalls)
            assertTrue(stored.access)
            assertTrue(stored.refresh)
            assertEquals(0, stored.clears)
            assertEquals(SessionBootstrap.Result.Ready("verified", listOf("room")), restore(stored))
        }
    }

    @Test fun terminalIdentityRejectionClearsOnlyAfterAuthenticationAttempt() {
        val stored = Stored()
        assertEquals(SessionBootstrap.Result.Rejected, restore(stored, { throw PubChatApi.ApiFailure(401, "session_revoked") }))
        assertFalse(stored.access)
        assertFalse(stored.refresh)
        assertEquals(1, stored.clears)
        assertEquals(SessionBootstrap.Result.Missing, restore(stored))
        assertEquals(1, stored.clears)
    }

    @Test fun catalogFailureCannotAuthorizeOrDiscardSessionEvenAfterIdentitySuccess() {
        for (error in listOf(IOException("offline"), PubChatApi.ApiFailure(503, "unavailable"),
            PubChatApi.ApiFailure(401, "later rejection"), PubChatApi.ApiFailure(403, "resource denied"))) {
            val stored = Stored()
            var identityCalls = 0
            val result = restore(stored, { identityCalls++; "verified" }, { throw error })
            assertEquals(SessionBootstrap.Result.Unavailable, result)
            assertTrue(stored.access)
            assertTrue(stored.refresh)
            assertEquals(0, stored.clears)
            val retry = restore(stored, { identityCalls++; "verified" })
            assertEquals(SessionBootstrap.Result.Ready("verified", listOf("room")), retry)
            assertEquals(2, identityCalls)
        }
    }

    @Test fun refreshOnlyCredentialStillAttemptsAuthenticatedIdentity() {
        val stored = Stored(false, true)
        val result = restore(stored, { stored.access = true; "verified" })
        assertEquals(SessionBootstrap.Result.Ready("verified", listOf("room")), result)
        assertTrue(stored.access)
        assertTrue(stored.refresh)
        assertEquals(0, stored.clears)
    }
}
