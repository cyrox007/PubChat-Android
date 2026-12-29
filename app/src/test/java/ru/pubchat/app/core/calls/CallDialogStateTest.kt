package ru.pubchat.app.core.calls

import org.junit.Assert.*
import org.junit.Test

class CallDialogStateTest {
    @Test
    fun unavailableSignalingAfterLoginDoesNotOpenPhantomCall() {
        listOf(null, "", "previous-peer").forEach { peer ->
            assertFalse(shouldShowCallDialog("unavailable", peer))
            assertFalse(shouldShowCallDialog("idle", peer))
            assertFalse(shouldShowCallDialog("ended", peer))
            assertFalse(shouldShowCallDialog("unknown", peer))
        }
        assertFalse(shouldShowCallDialog("error", null))
    }

    @Test
    fun realCallAndItsFailureRemainVisible() {
        listOf("incoming", "outgoing", "connecting", "reconnecting", "active",
            "video_track", "error", "disconnected").forEach { phase ->
            assertTrue("Missing dialog for $phase", shouldShowCallDialog(phase, "peer-uid"))
        }
    }
    @Test fun incomingAudioContinuesAfterMicrophoneGrantWithoutCamera() {
        val request = IncomingCallPermissionRequest("account", "call", false)
        assertEquals(IncomingPermissionDecision.ACCEPT, incomingPermissionDecision(request,"account","call",false,true,true,false))
        assertEquals(IncomingPermissionDecision.DENIED, incomingPermissionDecision(request,"account","call",false,true,false,true))
    }

    @Test fun incomingVideoRequiresBothPermissions() {
        val request = IncomingCallPermissionRequest("account", "call", true)
        assertEquals(IncomingPermissionDecision.ACCEPT, incomingPermissionDecision(request,"account","call",true,true,true,true))
        assertEquals(IncomingPermissionDecision.DENIED, incomingPermissionDecision(request,"account","call",true,true,true,false))
        assertEquals(IncomingPermissionDecision.DENIED, incomingPermissionDecision(request,"account","call",true,true,false,true))
    }

    @Test fun latePermissionResultsNeverAnswerReplacementEndedOrOtherAccountCall() {
        val request = IncomingCallPermissionRequest("account", "call", true)
        assertEquals(IncomingPermissionDecision.STALE, incomingPermissionDecision(request,"account",null,true,true,true,true))
        assertEquals(IncomingPermissionDecision.STALE, incomingPermissionDecision(request,"account","replacement",true,true,true,true))
        assertEquals(IncomingPermissionDecision.STALE, incomingPermissionDecision(request,"other","call",true,true,true,true))
        assertEquals(IncomingPermissionDecision.STALE, incomingPermissionDecision(request,"account","call",true,false,true,true))
        assertEquals(IncomingPermissionDecision.STALE, incomingPermissionDecision(request,"account","call",false,true,true,true))
    }
    @Test fun delayedIceConfigurationCannotStartCancelledOrReplacedOffer() {
        assertTrue(canCompleteIncomingAcceptance(1,1,"call","call","call"))
        assertFalse(canCompleteIncomingAcceptance(1,2,"call","call","call"))
        assertFalse(canCompleteIncomingAcceptance(1,1,"call",null,null))
        assertFalse(canCompleteIncomingAcceptance(1,1,"call","other","other"))
        assertFalse(canCompleteIncomingAcceptance(1,1,"call","call",null))
    }
}
