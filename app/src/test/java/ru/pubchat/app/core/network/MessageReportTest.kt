package ru.pubchat.app.core.network

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MessageReportTest {
    private val sourceUid = "a0f3437e-f2c8-449e-985d-427efa4c63bc"
    private val reportUid = "c13d7aeb-fd02-4422-b901-5e91ea60f842"
    private val message = PubChatApi.ChatMessage(sourceUid, "local preview only", "peer", "Author", null, "text")
    private val target get() = reportTarget(MessageReportSource.MESSENGER, message, "owner")!!
    @Test fun onlyConfirmedOtherPlaintextMessagesCanBeReported() {
        assertNotNull(reportTarget(MessageReportSource.SPACE, message, "owner"))
        for (invalid in listOf(message.copy(uid="local:123"),message.copy(senderUid="owner"),message.copy(senderUid=null),message.copy(contentType="e2ee"),message.copy(contentType="deleted"),message.copy(deliveryState="sending"))) {
            assertNull(reportTarget(MessageReportSource.MESSENGER, invalid, "owner"))
        }
    }
    @Test fun repeatedCanonicalIncomingRemainsReportableButPendingDoesNot() {
        val incoming = message.copy(receiverUid = "owner", frontId = "server-correlation")
        val replay = mergeCanonicalMessage(listOf(incoming), incoming).single()
        assertEquals("sent", replay.deliveryState)
        assertEquals(sourceUid, reportTarget(MessageReportSource.MESSENGER, replay, "owner")?.uid)
        assertEquals(sourceUid, reportTarget(MessageReportSource.SPACE, replay, "owner")?.uid)
        for (state in listOf("sending", "uncertain", "rejected", "unknown")) {
            assertNull(reportTarget(MessageReportSource.MESSENGER, replay.copy(deliveryState = state), "owner"))
        }
        for (invalid in listOf(replay.copy(uid = "local:server-correlation"), replay.copy(senderUid = "owner"),
            replay.copy(senderUid = null), replay.copy(receiverUid = "another"), replay.copy(contentType = "e2ee"),
            replay.copy(contentType = "deleted"), replay.copy(frontId = sourceUid))) {
            assertNull(reportTarget(MessageReportSource.MESSENGER, invalid, "owner"))
        }
    }

    @Test fun onlyServerContractFieldsAreSent() {
        val json=messageReportPayload(target, ReportCategory.SPAM, "  explanation  ")
        assertEquals(setOf("source_type","source_uid","category","description"),json.keys().asSequence().toSet())
        assertEquals("messenger_message",json.getString("source_type"))
        assertEquals(sourceUid,json.getString("source_uid"))
        assertEquals("explanation",json.getString("description"))
        assertFalse(json.toString().contains("local preview only"))
        assertTrue(messageReportPayload(target,ReportCategory.SPAM," ").isNull("description"))
        assertTrue(runCatching { messageReportPayload(target, ReportCategory.SPAM, "x".repeat(2001)) }.isFailure)
    }
    @Test fun acknowledgesServerDeduplicationAndRejectsMismatchedReceipt() {
        val body=JSONObject("""{"status":"ok","report":{"uid":"$reportUid","source_type":"messenger_message","source_uid":"$sourceUid","category":"spam","deduplicated":true}}""")
        assertTrue(parseReportReceipt(body,target,ReportCategory.SPAM).deduplicated)
        assertTrue(runCatching { parseReportReceipt(body,target,ReportCategory.OTHER) }.isFailure)
        body.getJSONObject("report").put("source_uid", reportUid)
        assertTrue(runCatching { parseReportReceipt(body,target,ReportCategory.SPAM) }.isFailure)
    }
    @Test fun historyKeepsOnlyReporterProjectionAndExplicitPagination() {
        val body=JSONObject("""{"status":"ok","reports":[{"uid":"$reportUid","category":"spam","status":"resolved","created_at":"2026-12-01","public_explanation":"Handled","target_account_uid":"not retained","evidence":"not retained"}],"pagination":{"limit":20,"offset":0,"count":1,"total":2}}""")
        val page=parseOwnReports(body,0,20)
        assertEquals(1,page.nextOffset)
        assertEquals("Handled",page.rows.single().explanation)
        assertFalse(page.toString().contains("not retained"))
        assertTrue(runCatching { parseOwnReports(body,20,20) }.isFailure)
    }
    @Test fun failuresNeverEchoServerDetails() {
        for (code in listOf(401,403,404,409,429,500)) assertFalse(reportError(PubChatApi.ApiFailure(code,"private content")).contains("private content"))
    }
}
