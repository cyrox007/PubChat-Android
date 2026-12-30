package ru.pubchat.app.core.auth

import com.sun.net.httpserver.HttpServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import ru.pubchat.app.core.network.PubChatApi
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class AuthFlowIntegrationTest {
    @Test fun realApiAndFormRespectAuthoritativePolicyAndManualCooldown() {
        val policy = AtomicReference("""{"status":"ok"}""")
        val posts=AtomicInteger()
        val loginPosts=AtomicInteger()
        val rejectCsrf=java.util.concurrent.atomic.AtomicBoolean(false)
        val seen=mutableListOf<String>()
        val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        server.createContext("/") { req->
            var status=200
            var body="{}"
            when(req.requestURI.path) {
                "/service/version" -> body=policy.get()
                "/csrf/get" -> {
                    if(rejectCsrf.get()) {
                        status=429;req.responseHeaders.set("Retry-After","4")
                    } else {
                        req.responseHeaders.set("Set-Cookie","XSRF-TOKEN=synthetic-proof; Path=/")
                        body="""{"csrf_token":"synthetic-proof"}"""
                    }
                }
                "/identity/v2/register" -> {
                    synchronized(seen) { seen.add(JSONObject(req.requestBody.bufferedReader().use { it.readText() }).getString("password")) }
                    when(posts.incrementAndGet()) {
                        1 -> {status=422;body="""{"detail":{"error_type":"password_policy_temporarily_unavailable"}}"""}
                        2 -> {status=429;req.responseHeaders.set("Retry-After","2");body="""{"detail":{"error_type":"rate_limited"}}"""}
                        3 -> {status=503;req.responseHeaders.set("Retry-After","1.5junk");body="""{"detail":{"error_type":"identity_busy"}}"""}
                        else -> {req.responseHeaders.set("Set-Cookie","refresh_token=synthetic; Path=/");body="""{"status":"ok","account":{"uid":"synthetic"},"persona":{"uid":"synthetic-persona","handle":"synthetic"},"access_token":"synthetic"}"""}
                    }
                }
                "/identity/v2/login" -> {
                    loginPosts.incrementAndGet()
                    synchronized(seen) { seen.add(JSONObject(req.requestBody.bufferedReader().use { it.readText() }).getString("password")) }
                    status=503
                    req.responseHeaders.set("Retry-After","3")
                    body="""{"detail":{"error_type":"identity_busy"}}"""
                }
                else -> status=404
            }
            val bytes=body.toByteArray(Charsets.UTF_8)
            req.responseHeaders.set("Content-Type","application/json")
            req.sendResponseHeaders(status,bytes.size.toLong())
            req.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val api=PubChatApi({"synthetic-device"},{null},{null},"http://127.0.0.1:"+server.address.port)
            var monotonic=1000L
            val form=AuthFormState{monotonic}
            assertTrue(form.selectMode(true))
            form.handle="synthetic"
            form.name="Synthetic"
            form.password="😀".repeat(128)
            form.confirmation=form.password
            val original=form.password
            val unknown=form.beginPolicyRequest()!!
            form.completePolicyRequest(unknown,api.registrationPolicy())
            assertNull(form.registrationPolicy)
            assertTrue(form.canSubmit(true,false))

            // A then B; apply B, then delayed A. Actual REST responses.
            policy.set("""{"registration_policy":{"max_characters":128,"max_utf8_bytes":null}}""")
            val a=form.beginPolicyRequest()!!
            val active=api.registrationPolicy()
            policy.set("""{"registration_policy":{"max_characters":128,"max_utf8_bytes":72}}""")
            val b=form.beginPolicyRequest()!!
            form.completePolicyRequest(b,api.registrationPolicy())
            form.completePolicyRequest(a,active)
            assertEquals(72,form.registrationPolicy?.maxUtf8Bytes)
            // Manual refresh allows the currently advertised active writer.
            policy.set("""{"registration_policy":{"max_characters":128,"max_utf8_bytes":null}}""")
            form.completePolicyRequest(form.beginPolicyRequest()!!,api.registrationPolicy())
            val pendingPolicy=form.beginPolicyRequest()!!
            val lateActive=api.registrationPolicy()

            fun send():Int {
                assertTrue(form.beginSubmission(true,false))
                // Fast double-click never submits a second request.
                assertFalse(form.beginSubmission(true,false))
                return try {
                    val result=api.register(form.handle,form.name,form.email.ifBlank { null },form.password,form.intent)
                    assertEquals("synthetic",result.accountUid)
                    assertEquals("synthetic-persona",result.personaUid)
                    form.completeSubmission()
                    200
                } catch(failure:PubChatApi.ApiFailure) {
                    val retry=if(failure.code==429 || failure.code==503) failure.retryAfterMillis ?: 2000L else 0L
                    form.failSubmission(if(retry>0)monotonic+retry else 0L,
                        failure.code==422 && failure.message=="password_policy_temporarily_unavailable")
                    failure.code
                }
            }

            assertEquals(422,send())
            form.completePolicyRequest(pendingPolicy,lateActive)
            assertEquals(72,form.registrationPolicy?.maxUtf8Bytes)
            assertFalse(form.canSubmit(true,false))
            assertEquals(original,form.password)
            assertEquals(original,form.confirmation)
            form.completePolicyRequest(form.beginPolicyRequest()!!,api.registrationPolicy())
            assertEquals(429,send())
            assertEquals(2L,form.remainingSeconds())
            val retainedAcrossRecreation=form
            assertEquals(original,retainedAcrossRecreation.password)
            assertFalse(retainedAcrossRecreation.beginSubmission(true,false))
            monotonic+=1999
            assertFalse(form.beginSubmission(true,false))
            assertEquals(2,posts.get())
            monotonic++
            assertTrue(form.canSubmit(true,false))
            assertEquals(2,posts.get()) // no automatic request at expiry
            assertEquals(503,send())
            assertEquals(2L,form.remainingSeconds())
            assertEquals(original,form.password)
            monotonic+=2000
            assertEquals(3,posts.get())
            assertEquals(200,send())
            assertEquals(4,posts.get())
            assertEquals(List(4){original},synchronized(seen){seen.toList()})
            assertEquals("",form.password)

            // Mode change / returned answer from a previous screen.
            form.selectMode(true)
            val previous=form.beginPolicyRequest()!!
            form.selectMode(false);form.selectMode(true)
            form.completePolicyRequest(previous,lateActive)
            assertNull(form.registrationPolicy)
            form.completePolicyRequest(form.beginPolicyRequest()!!,api.registrationPolicy())
            assertNotNull(form.registrationPolicy)
            assertTrue(form.selectMode(false))
            form.identifier="legacy"
            form.password="  " // legacy login never trims or silently rejects nonempty text
            assertTrue(form.beginSubmission(null,false))
            try {
                api.login(form.identifier,form.password)
                fail("expected login cooldown")
            } catch(failure:PubChatApi.ApiFailure) {
                assertEquals(503,failure.code)
                form.failSubmission(monotonic+(failure.retryAfterMillis ?: 2000L),false)
            }
            assertEquals("  ",form.password)
            assertEquals(3L,form.remainingSeconds())
            assertFalse(form.beginSubmission(null,false))
            assertTrue(form.selectMode(true))
            assertEquals(3L,form.remainingSeconds())
            assertEquals(1,loginPosts.get())
            form.close()
            assertFalse(form.beginSubmission(true,false))
            rejectCsrf.set(true)
            try {
                api.login("legacy","  ")
                fail("expected CSRF admission failure")
            } catch(failure:PubChatApi.ApiFailure) {
                assertEquals(429,failure.code)
                assertEquals(4000L,failure.retryAfterMillis)
            }
            assertEquals(1,loginPosts.get())
        } finally { server.stop(0) }
    }
}
