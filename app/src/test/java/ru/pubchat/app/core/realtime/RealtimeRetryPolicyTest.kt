package ru.pubchat.app.core.realtime

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class RealtimeRetryPolicyTest {
    @Test fun backoffCapsAtThirtySeconds() {
        assertEquals(1_000L, RealtimeRetryPolicy.delayMillis(0))
        assertEquals(2_000L, RealtimeRetryPolicy.delayMillis(1))
        assertEquals(8_000L, RealtimeRetryPolicy.delayMillis(3))
        assertEquals(30_000L, RealtimeRetryPolicy.delayMillis(30))
    }
    @Test fun backoffHasBoundedJitter() {
        assertEquals(800L, RealtimeRetryPolicy.delayMillis(0, 0.0))
        assertEquals(1_200L, RealtimeRetryPolicy.delayMillis(0, 1.0))
        assertEquals(24_000L, RealtimeRetryPolicy.delayMillis(10, 0.0))
        assertEquals(36_000L, RealtimeRetryPolicy.delayMillis(10, 1.0))
    }
    @Test fun accessErrorsAreNotRetried() {
        for (status in listOf(401, 403, 404)) assertTrue(RealtimeRetryPolicy.terminalHttpStatus(status))
        for (status in listOf(null, 408, 429, 500, 502, 503, 504)) assertFalse(RealtimeRetryPolicy.terminalHttpStatus(status))
        assertTrue(RealtimeRetryPolicy.terminalCloseCode(1008))
        assertTrue(RealtimeRetryPolicy.terminalCloseCode(4001))
        assertTrue(RealtimeRetryPolicy.terminalCloseCode(4003))
        assertTrue(RealtimeRetryPolicy.terminalCloseCode(4401, "Session revoked"))
        assertTrue(RealtimeRetryPolicy.terminalCloseCode(4401, "Session device mismatch"))
        assertFalse(RealtimeRetryPolicy.terminalCloseCode(4401, "Invalid or expired realtime ticket"))
        assertFalse(RealtimeRetryPolicy.terminalCloseCode(4401, "Realtime authentication timed out"))
        assertFalse(RealtimeRetryPolicy.terminalCloseCode(1013))
        assertFalse(RealtimeRetryPolicy.terminalCloseCode(1000))
        assertFalse(RealtimeRetryPolicy.terminalCloseCode(1006))
    }
}


class RealtimeSocketLifecycleTest {
    private class Socket {
        var cancelled = false
        var acknowledged = 0
    }

    private class Fixture {
        val scheduler = Executors.newSingleThreadScheduledExecutor()
        val states = LinkedBlockingQueue<String>()
        val lifecycle = RealtimeSocketLifecycle<Socket>(
            scheduler, { states.add(it) }, { it.cancelled = true },
            { socket, _, _ -> socket.acknowledged++; true },
            upgradeTimeoutMillis = 200, readyTimeoutMillis = 200,
        )

        fun expect(state: String) = assertEquals(state, states.poll(3, TimeUnit.SECONDS))

        fun connect(): Socket = Socket().also {
            lifecycle.connect { it }
            expect("connecting")
        }

        fun close() {
            lifecycle.close()
            scheduler.shutdownNow()
        }
    }

    private fun checkLifecycle(block: Fixture.() -> Unit) {
        val fixture = Fixture()
        try {
            fixture.block()
        } finally {
            fixture.close()
        }
    }

    @Test fun upgradeAndReadyTimeoutCancelTransport() = checkLifecycle {
        val upgrade = connect()
        expect("disconnected")
        assertTrue(upgrade.cancelled)

        val auth = connect()
        lifecycle.opened(auth) { true }
        expect("authenticating")
        expect("disconnected")
        assertTrue(auth.cancelled)
    }

    @Test fun initialDataDoesNotSignalReadyAndReadyCancelsDeadline() = checkLifecycle {
        val socket = connect()
        lifecycle.opened(socket) { true }
        expect("authenticating")
        var frames = 0
        lifecycle.receive(socket, false, 25, { true }) { frames++ }
        assertEquals(1, frames)
        assertFalse(lifecycle.send { fail("send before ready"); true })

        lifecycle.receive(socket, true, 25, { true }) { frames++ }
        expect("connected")
        assertTrue(lifecycle.send { true })
        lifecycle.receive(socket, true, 25, { true }) { frames++ }
        assertEquals(2, frames)
        assertNull(states.poll(400, TimeUnit.MILLISECONDS))
        assertFalse(socket.cancelled)
    }

    @Test fun closingAcknowledgesAndReportsOnlyOnce() = checkLifecycle {
        val socket = connect()
        lifecycle.closing(socket, 1013, "retry")
        expect("disconnected")
        assertEquals(1, socket.acknowledged)
        lifecycle.closed(socket, 1013, "retry")
        lifecycle.fail(socket, null)
        assertTrue(states.isEmpty())
    }

    @Test fun staleSocketCannotChangeNewAttempt() = checkLifecycle {
        val old = connect()
        val active = connect()
        assertTrue(old.cancelled)
        lifecycle.opened(old) { fail("stale authentication"); true }
        lifecycle.receive(old, true, 25, { true }) { fail("stale frame") }
        lifecycle.fail(old, null)
        assertTrue(states.isEmpty())
        lifecycle.opened(active) { true }
        expect("authenticating")
        lifecycle.receive(active, true, 25, { true }) {}
        expect("connected")
        assertTrue(lifecycle.send { it === active })
    }

    @Test fun rejectedAuthSendAndFailedApplicationSendReconnect() = checkLifecycle {
        val rejected = connect()
        lifecycle.opened(rejected) { false }
        expect("authenticating")
        expect("disconnected")
        assertTrue(rejected.cancelled)

        val active = connect()
        lifecycle.opened(active) { true }
        expect("authenticating")
        lifecycle.receive(active, true, 25, { true }) {}
        expect("connected")
        assertFalse(lifecycle.send { false })
        expect("disconnected")
        assertTrue(active.cancelled)
    }

    @Test fun restrictedCloseIsNotRetriedAndLocalCloseIsSilent() = checkLifecycle {
        val restricted = connect()
        lifecycle.closing(restricted, 4003, "blocked")
        expect("restricted")
        assertEquals(1, restricted.acknowledged)

        val local = connect()
        lifecycle.close()
        assertTrue(local.cancelled)
        lifecycle.closed(local, 1000, "client")
        lifecycle.fail(local, null)
        assertNull(states.poll(400, TimeUnit.MILLISECONDS))
    }
}
