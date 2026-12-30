package ru.pubchat.app.core.auth

import com.sun.net.httpserver.HttpServer
import org.junit.Assert.*
import org.junit.Test
import ru.pubchat.app.core.network.PubChatApi
import ru.pubchat.app.core.session.SessionBootstrap
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

/** Same loopback HTTP client and session pipeline as the controller; no live account. */
class PostAuthenticationRecoveryIntegrationTest {
    @Test fun loginSucceededThenTemporaryCatalogFailureRecoversWithoutSecondLogin() = exercise(false, false)
    @Test fun registerSucceededThenTemporaryCatalogFailureRecoversWithoutSecondRegistration() = exercise(true, false)
    @Test fun savedSessionIsClearedOnlyWhenManualIdentityRecoveryConfirmsRevocation() = exercise(true, true)

    @Test fun failedAdmissionPreservesOriginalErrorAndDoesNotPersistOrLoadCatalog() {
        val denied = PubChatApi.ApiFailure(429, "rate_limited", 3000L)
        var persisted = 0
        var catalog = 0
        val result = runCatching {
            SessionBootstrap.admit<String, List<String>>({ throw denied }, { persisted++ }, { catalog++; emptyList() })
        }
        assertSame(denied, result.exceptionOrNull())
        assertEquals(0, persisted)
        assertEquals(0, catalog)
    }

    private fun exercise(registration: Boolean, revoked: Boolean) {
        val authPosts = AtomicInteger()
        val catalogCalls = AtomicInteger()
        val identityChecks = AtomicInteger()
        val refreshPosts = AtomicInteger()
        val syntheticIdentity = """{"status":"ok","account":{"uid":"synthetic-owner"},"persona":{"uid":"synthetic-persona","handle":"synthetic"}}"""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { req ->
            var status = 200
            var body = "{}"
            when (req.requestURI.path) {
                "/csrf/get" -> {
                    req.responseHeaders.set("Set-Cookie", "XSRF-TOKEN=synthetic-proof; Path=/")
                    body = """{"csrf_token":"synthetic-proof"}"""
                }
                "/identity/v2/login", "/identity/v2/register" -> {
                    authPosts.incrementAndGet()
                    req.requestBody.use { it.readBytes() }
                    req.responseHeaders.set("Set-Cookie", "refresh_token=synthetic-refresh; Path=/")
                    status = if (registration) 201 else 200
                    body = syntheticIdentity.dropLast(1) + ",\"access_token\":\"synthetic-access\"}"
                }
                "/spaces/v1" -> {
                    if (catalogCalls.incrementAndGet() == 1) {
                        // Even a catalog 401 carrying a terminal-looking value is not identity evidence.
                        status = if (revoked) 401 else 503
                        body = if (revoked) """{"detail":{"error_type":"session_revoked"}}""" else """{"detail":{"error_type":"catalog_unavailable"}}"""
                    } else body = """{"spaces":[]}"""
                }
                "/identity/v2/me" -> {
                    identityChecks.incrementAndGet()
                    if (revoked) {
                        status = 401; body = """{"detail":{"error_type":"session_revoked"}}"""
                    } else body = syntheticIdentity
                }
                "/identity/v2/refresh" -> {
                    refreshPosts.incrementAndGet()
                    status = 401; body = """{"detail":{"error_type":"session_revoked"}}"""
                }
                else -> status = 404
            }
            val bytes = body.toByteArray(Charsets.UTF_8)
            req.responseHeaders.set("Content-Type", "application/json")
            req.sendResponseHeaders(status, bytes.size.toLong())
            req.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            var access: String? = null
            var refresh: String? = null
            var clears = 0
            val api = PubChatApi({"synthetic-device"}, {access}, {refresh}, "http://127.0.0.1:${server.address.port}")
            fun persist(identity: PubChatApi.Identity) {
                assertEquals("synthetic-owner", identity.accountUid)
                assertEquals("synthetic-persona", identity.personaUid)
                access = requireNotNull(identity.accessToken)
                refresh = requireNotNull(identity.refreshCookie)
            }
            fun <T> authenticated(block: () -> T): T = try { block() } catch (failure: PubChatApi.ApiFailure) {
                if (failure.code != 401 || refresh.isNullOrBlank()) throw failure
                val renewed = api.refresh()
                access = renewed.accessToken
                refresh = renewed.refreshCookie ?: refresh
                block()
            }
            val first = SessionBootstrap.admit(
                authenticate = { if (registration) api.register("synthetic", "Synthetic", null, "synthetic-password", "open")
                    else api.login("synthetic", "synthetic-password") },
                persistIdentity = ::persist,
                loadSpaces = { authenticated { api.spaces() } },
            )
            assertEquals(SessionBootstrap.Result.Unavailable, first)
            assertEquals("synthetic-access", access)
            assertEquals("refresh_token=synthetic-refresh", refresh)
            assertEquals(1, authPosts.get())
            assertEquals(1, catalogCalls.get())
            assertEquals(0, identityChecks.get()) // no automatic login or recovery
            assertEquals(0, clears)
            val refreshBeforeRetry = refreshPosts.get()
            val retry = SessionBootstrap.restore(
                hasCredentials = { access != null || refresh != null },
                loadIdentity = { authenticated { api.me() } },
                identityRejected = { it is PubChatApi.ApiFailure && SessionBootstrap.identityRejected(it.code, it.message) },
                clearRejectedSession = { access = null; refresh = null; clears++ },
                loadSpaces = { authenticated { api.spaces() } },
            )
            assertEquals(1, authPosts.get())
            assertEquals(1, identityChecks.get())
            if (revoked) {
                assertEquals(SessionBootstrap.Result.Rejected, retry)
                assertEquals(1, clears)
                assertNull(access); assertNull(refresh)
                assertEquals(refreshBeforeRetry + 1, refreshPosts.get())
                assertEquals(1, catalogCalls.get())
            } else {
                assertTrue(retry is SessionBootstrap.Result.Ready)
                assertEquals("synthetic-persona", (retry as SessionBootstrap.Result.Ready).identity.personaUid)
                assertEquals(2, catalogCalls.get())
                assertEquals(0, clears)
                assertEquals("synthetic-access", access)
            }
        } finally { server.stop(0) }
    }
}
