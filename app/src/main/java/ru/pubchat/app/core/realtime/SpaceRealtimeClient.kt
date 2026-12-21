package ru.pubchat.app.core.realtime

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.json.JSONArray
import ru.pubchat.app.BuildConfig
import ru.pubchat.app.core.network.PubChatApi
import ru.pubchat.app.core.network.HttpClientCleanup
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class SpaceRealtimeClient(
    private val onFrame: (JSONObject) -> Unit,
    private val onState: (String) -> Unit,
) {
    private val client = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .build()
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private val lifecycle = RealtimeSocketLifecycle<WebSocket>(
        scheduler, onState, { it.cancel() }, { socket, code, reason -> socket.close(code, reason) },
    )

    fun connect(ticket: PubChatApi.RealtimeTicket, resumeToken: String? = null) {
        val base = BuildConfig.API_BASE_URL.trimEnd('/')
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
        val request = Request.Builder().url("$base${ticket.websocketPath}").build()
        lifecycle.connect {
            client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    lifecycle.opened(webSocket) {
                        webSocket.send(
                            JSONObject().put("type", "auth").put("ticket", ticket.ticket)
                                .put("resume_token", resumeToken ?: JSONObject.NULL).toString()
                        )
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val frame = runCatching { JSONObject(text) }.getOrNull() ?: return
                    lifecycle.receive(
                        webSocket,
                        frame.optString("type") == "realtime_ready",
                        frame.optInt("heartbeat_seconds", ticket.heartbeatSeconds),
                        { webSocket.send(JSONObject().put("type", "heartbeat").toString()) },
                    ) {
                        if (frame.optString("type") == "ping") {
                            if (!webSocket.send(JSONObject().put("type", "pong").toString())) {
                                lifecycle.fail(webSocket, null)
                                return@receive
                            }
                        }
                        onFrame(frame)
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    lifecycle.closing(webSocket, code, reason)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    lifecycle.closed(webSocket, code, reason)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    lifecycle.fail(webSocket, response?.code)
                }
            })
        }
    }

    fun sendMessage(content: String, accountUid: String, displayName: String, replyToUid: String? = null, frontId: String = java.util.UUID.randomUUID().toString()): Boolean {
        val payload = roomTextFrame(content, accountUid, displayName, replyToUid, frontId)
        return lifecycle.send { it.send(payload.toString()) }
    }

    fun sendAttachment(
        content: String,
        accountUid: String,
        displayName: String,
        fileName: String,
        mimeType: String,
        size: Int,
        dataUrl: String,
    ): Boolean {
        val kind = when {
            mimeType.startsWith("image/") -> "image"
            mimeType.startsWith("video/") -> "video"
            mimeType.startsWith("audio/") -> "audio"
            else -> "file"
        }
        val file = JSONObject().put("name", fileName).put("type", mimeType)
            .put("size", size).put("url", dataUrl)
        val frame = JSONObject()
            .put("frontId", java.util.UUID.randomUUID().toString())
            .put("content", content)
            .put("content_type", kind)
            .put("media_metadata", JSONObject().put("files", JSONArray().put(file)))
            .put("sender", JSONObject().put("uid", accountUid).put("name", displayName))
        return lifecycle.send { it.send(frame.toString()) }
    }

    fun close() {
        lifecycle.close()
        scheduler.shutdownNow()
        HttpClientCleanup.release(client)
    }
}

internal fun roomTextFrame(content: String, accountUid: String, displayName: String, replyToUid: String?, frontId: String = java.util.UUID.randomUUID().toString()): JSONObject = JSONObject()
    .put("frontId", frontId)
    .put("content", content.trim())
    .put("content_type", "text")
    .put("media_metadata", JSONObject())
    .put("sender", JSONObject().put("uid", accountUid).put("name", displayName))
    .apply { replyToUid?.takeIf { it.isNotBlank() }?.let { put("reply_to_uid", it) } }