package ru.pubchat.app.core.realtime

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream

class PlainMessageAttachmentTest {
    private val media = PlainMessageAttachment.prepare("owner", "peer", "../test.png", "image/png", byteArrayOf(1,2,3))
    @Test fun serverCompatibleFrameContainsOnlyOrdinaryMessageContract() {
        val frame = media.frame("same-front-id")
        assertEquals(setOf("action","frontId","receiver_uid","content","content_type","media_metadata"),frame.keys().asSequence().toSet())
        assertEquals("send_message",frame.getString("action"))
        assertEquals("peer",frame.getString("receiver_uid"))
        assertEquals("image",frame.getString("content_type"))
        val file=frame.getJSONObject("media_metadata").getJSONArray("files").getJSONObject(0)
        assertEquals("test.png",file.getString("name")); assertEquals("image/png",file.getString("type")); assertEquals(3,file.getInt("size"))
        assertEquals("data:image/png;base64,AQID",file.getString("url"))
        assertEquals(frame.toString(),media.frame("same-front-id").toString())
    }
    @Test fun senderAndRecipientAreBoundAndTextDraftNeverClearsOnFileAck() {
        assertTrue(media.matches("owner","peer")); assertFalse(media.matches("other","peer")); assertFalse(media.matches("owner","other"))
        val pending=PendingMessengerSend("front", "peer", "", plainAttachment=media, attachmentAttempted=true)
        assertTrue(pending.matchesEcho("front","peer")); assertFalse(pending.matchesEcho("front","different"))
        assertFalse(pending.shouldClearDraft("")); assertFalse(pending.shouldClearDraft("text draft"))
        assertFalse(pending.canRetryEncrypted("peer",""))
    }
    @Test fun lengthAndMimeAreBoundedBeforeFrameConstruction() {
        assertEquals(PLAIN_ATTACHMENT_MAX_BYTES,readBoundedPlainAttachment(ByteArrayInputStream(ByteArray(PLAIN_ATTACHMENT_MAX_BYTES))).size)
        assertTrue(runCatching { readBoundedPlainAttachment(ByteArrayInputStream(ByteArray(PLAIN_ATTACHMENT_MAX_BYTES+1))) }.isFailure)
        assertTrue(runCatching { PlainMessageAttachment.prepare("owner","peer","empty.pdf","application/pdf",byteArrayOf()) }.isFailure)
        assertTrue(runCatching { PlainMessageAttachment.prepare("owner","peer","script.html","text/html",byteArrayOf(1)) }.isFailure)
        assertTrue(runCatching { PlainMessageAttachment.prepare("owner","peer","arbitrary.svg","image/svg+xml",byteArrayOf(1)) }.isFailure)
    }
    @Test fun allSupportedMediaFamiliesProduceExistingServerKinds() {
        mapOf("image/jpeg" to "image", "video/mp4" to "video", "audio/mp4" to "audio", "application/pdf" to "file").forEach { (mime, kind) ->
            val frame=PlainMessageAttachment.prepare("owner","peer","fixture",mime,byteArrayOf(1)).frame("request")
            assertEquals(kind,frame.getString("content_type"))
        }
    }
}
