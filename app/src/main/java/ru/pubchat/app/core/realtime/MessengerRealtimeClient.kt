package ru.pubchat.app.core.realtime

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import ru.pubchat.app.BuildConfig
import ru.pubchat.app.core.network.PubChatApi
import ru.pubchat.app.core.network.HttpClientCleanup
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MessengerRealtimeClient(
    private val onFrame: (JSONObject) -> Unit,
    private val onState: (String) -> Unit,
) {
    private val client = OkHttpClient.Builder().pingInterval(25, TimeUnit.SECONDS).build()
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
                        { webSocket.send(JSONObject().put("type", "heartbeat").put("action", "heartbeat").toString()) },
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

    fun requestConversation(peerUid: String, requestId: String = java.util.UUID.randomUUID().toString()): Boolean =
        send(
            JSONObject()
                .put("action", "get_conversation")
                .put("other_user_uid", peerUid)
                .put("request_id", requestId)
        )

    fun sendMessage(peerUid: String, content: String, frontId: String): Boolean = send(
        JSONObject()
            .put("action", "send_message")
            .put("frontId", frontId)
            .put("receiver_uid", peerUid)
            .put("content", content.trim())
            .put("content_type", "text")
            .put("media_metadata", JSONObject())
    )

    internal fun sendPlainAttachment(attachment: PlainMessageAttachment, frontId: String): Boolean =
        send(attachment.frame(frontId))

    fun markRead(messageUid: String): Boolean = send(
        JSONObject()
            .put("action", "mark_message_as_read")
            .put("message_uid", messageUid)
    )

    fun subscribeStatuses(userIds: List<String>): Boolean = send(
        JSONObject()
            .put("action", "subscribe_status")
            .put("userIds", JSONArray(userIds.distinct()))
    )

    fun close() {
        lifecycle.close()
        scheduler.shutdownNow()
        HttpClientCleanup.release(client)
    }

    private fun send(frame: JSONObject): Boolean = lifecycle.send { it.send(frame.toString()) }
}

