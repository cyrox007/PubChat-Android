package ru.pubchat.app.core.realtime

import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Owns exactly one socket attempt and its timers. All callbacks share one lock. */
internal class RealtimeSocketLifecycle<S : Any>(
    private val scheduler: ScheduledExecutorService,
    private val onState: (String) -> Unit,
    private val cancelTransport: (S) -> Unit,
    private val closeTransport: (S, Int, String) -> Boolean,
    private val upgradeTimeoutMillis: Long = RealtimeRetryPolicy.UPGRADE_TIMEOUT_MILLIS,
    private val readyTimeoutMillis: Long = RealtimeRetryPolicy.READY_TIMEOUT_MILLIS,
) {
    private var socket: S? = null
    private var ready = false
    private var deadline: ScheduledFuture<*>? = null
    private var heartbeat: ScheduledFuture<*>? = null
    private var deadlineGeneration = 0L

    @Synchronized fun connect(create: () -> S) {
        close()
        onState("connecting")
        try {
            // OkHttp callbacks run asynchronously and cannot race assignment.
            val next = create()
            socket = next
            armDeadline(next, upgradeTimeoutMillis)
        } catch (_: Exception) {
            val old = detach()
            old?.let(cancelTransport)
            onState("disconnected")
        }
    }

    @Synchronized fun opened(current: S, authenticate: () -> Boolean) {
        if (socket !== current) return
        armDeadline(current, readyTimeoutMillis)
        onState("authenticating")
        if (!authenticate()) fail(current, null)
    }

    @Synchronized fun receive(
        current: S, isReady: Boolean, heartbeatSeconds: Int,
        sendHeartbeat: () -> Boolean, deliver: () -> Unit,
    ) {
        if (socket !== current) return
        if (isReady) {
            if (ready) return
            ready = true
            clearDeadline()
            val period = heartbeatSeconds.coerceAtLeast(10).toLong()
            heartbeat = scheduler.scheduleAtFixedRate({
                synchronized(this) {
                    if (socket === current && ready && !sendHeartbeat()) fail(current, null)
                }
            }, period, period, TimeUnit.SECONDS)
            onState("connected")
        }
        // Space history may arrive before ready; it must still be delivered.
        deliver()
    }

    @Synchronized fun closing(current: S, code: Int, reason: String) {
        if (socket !== current) return
        detach()
        // Acknowledge the peer close now rather than waiting for onClosed.
        if (!runCatching { closeTransport(current, code, reason) }.getOrDefault(false)) {
            cancelTransport(current)
        }
        onState(if (RealtimeRetryPolicy.terminalCloseCode(code, reason)) "restricted" else "disconnected")
    }

    @Synchronized fun closed(current: S, code: Int, reason: String) {
        if (socket !== current) return
        detach()
        onState(if (RealtimeRetryPolicy.terminalCloseCode(code, reason)) "restricted" else "disconnected")
    }

    @Synchronized fun fail(current: S, httpStatus: Int?) {
        if (socket !== current) return
        detach()
        cancelTransport(current)
        onState(if (RealtimeRetryPolicy.terminalHttpStatus(httpStatus)) "restricted" else "disconnected")
    }

    @Synchronized fun send(write: (S) -> Boolean): Boolean {
        val current = socket ?: return false
        if (!ready) return false
        if (write(current)) return true
        fail(current, null)
        return false
    }

    @Synchronized fun close() {
        // Invalidate before cancelling transport, so late callbacks are ignored.
        detach()?.let(cancelTransport)
    }

    private fun armDeadline(current: S, millis: Long) {
        clearDeadline()
        val generation = deadlineGeneration
        deadline = scheduler.schedule({
            synchronized(this) {
                if (socket === current && !ready && generation == deadlineGeneration) fail(current, null)
            }
        }, millis, TimeUnit.MILLISECONDS)
    }

    private fun clearDeadline() {
        ++deadlineGeneration
        deadline?.cancel(false)
        deadline = null
    }

    private fun detach(): S? {
        val old = socket
        socket = null
        ready = false
        clearDeadline()
        heartbeat?.cancel(false)
        heartbeat = null
        return old
    }
}
