package ru.pubchat.app.core.realtime

import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.util.Base64

internal const val PLAIN_ATTACHMENT_MAX_BYTES = 2 * 1024 * 1024
private val messengerMimeKinds = mapOf(
    "image/jpeg" to "image", "image/png" to "image", "image/webp" to "image", "image/gif" to "image",
    "video/mp4" to "video", "video/webm" to "video", "video/ogg" to "video",
    "audio/mpeg" to "audio", "audio/webm" to "audio", "audio/ogg" to "audio", "audio/wav" to "audio",
    "audio/x-wav" to "audio", "audio/mp4" to "audio", "audio/x-m4a" to "audio",
    "application/pdf" to "file", "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "file",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "file",
)

/** Shared bounded reader; neither a claimed file length nor provider MIME proves server acceptance. */
internal fun readBoundedPlainAttachment(stream: InputStream): ByteArray {
    val buffer = ByteArray(PLAIN_ATTACHMENT_MAX_BYTES + 1)
    var used = 0
    while (used < buffer.size) {
        val count = stream.read(buffer, used, buffer.size - used)
        if (count < 0) break
        if (count == 0) {
            val byte = stream.read(); if (byte < 0) break
            buffer[used++] = byte.toByte()
        } else used += count
    }
    require(used <= PLAIN_ATTACHMENT_MAX_BYTES) { "Файл слишком большой (до 2 МиБ)" }
    return buffer.copyOf(used)
}

/** Explicit ordinary-message attachment only. No toString containing bytes; no disk persistence. */
internal class PlainMessageAttachment private constructor(val ownerUid: String, val peerUid: String,
    val name: String, val mime: String, val size: Int, private val kind: String, private val dataUrl: String) {
    companion object {
        fun prepare(ownerUid: String, peerUid: String, name: String, mime: String, bytes: ByteArray): PlainMessageAttachment {
            require(ownerUid.isNotBlank() && peerUid.isNotBlank() && ownerUid != peerUid)
            val kind = messengerMimeKinds[mime] ?: error("Этот тип файла не поддерживается")
            require(bytes.size in 1..PLAIN_ATTACHMENT_MAX_BYTES) { "Файл пустой или превышает 2 МиБ" }
            val safeName = name.substringAfterLast('/').substringAfterLast('\\').filterNot { it.isISOControl() }.take(200).ifBlank { "Вложение" }
            return PlainMessageAttachment(ownerUid, peerUid, safeName, mime, bytes.size, kind,
                "data:$mime;base64," + Base64.getEncoder().encodeToString(bytes))
        }
    }
    fun matches(owner: String, peer: String) = ownerUid == owner && peerUid == peer
    fun frame(frontId: String): JSONObject {
        require(frontId.isNotBlank())
        val file = JSONObject().put("name", name).put("type", mime).put("size", size).put("url", dataUrl)
        return JSONObject().put("action", "send_message").put("frontId", frontId)
            .put("receiver_uid", peerUid).put("content", "").put("content_type", kind)
            .put("media_metadata", JSONObject().put("files", JSONArray().put(file)))
    }
}
