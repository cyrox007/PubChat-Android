package ru.pubchat.app.core.crypto

import org.junit.Assert.*
import org.junit.Test
import ru.pubchat.app.core.network.ConversationEffectiveMode
import ru.pubchat.app.core.network.ConversationSystemPolicy
import ru.pubchat.app.core.network.MessengerEncryptionStatus
import ru.pubchat.app.ui.components.safetyNumberUiAvailable

class SafetyNumberV1Test {
    private val ownAccount = "10000000-0000-4000-8000-000000000001"
    private val peerAccount = "20000000-0000-4000-8000-000000000002"
    private val ownDevice = "30000000-0000-4000-8000-000000000003"
    private val peerDevice = "40000000-0000-4000-8000-000000000004"
    private fun bytes(start: Int) = ByteArray(32) { (it + start).toByte() }
    private val local = SafetyPublicDevice(ownAccount, ownDevice, CryptoV1.b64(bytes(0)), CryptoV1.b64(bytes(32)))
    private val remote = SafetyPublicDevice(peerAccount, peerDevice,CryptoV1.b64(bytes(64)),CryptoV1.b64(bytes(96)))
    private fun entry(device: SafetyPublicDevice) = VerifiedPeerPrekey(device.deviceUid,
        CryptoV1.parseB64(device.signingKey,32),CryptoV1.parseB64(device.dhKey,32),0,ByteArray(32),null,null)
    private fun directory(vararg devices: SafetyPublicDevice, changed: Boolean = false) = PeerDirectoryInspection(
        DeviceDirectoryCheckpoint(1,"a".repeat(64),"0".repeat(64),"b".repeat(64)),devices.associate { it.deviceUid to entry(it) },changed)

    /** Fixed independent Node/WebCrypto values from Web main 7abf4420, the actual
     * deviceVerification.js safetyDigest/formatSafetyNumber functions extracted unchanged. */
    @Test fun exactWebVectorHasSymmetricOrderAndChangesOnChangedDhKey() {
        val expected = "87051 71076 66291 45315 97388 92126 12418 22704"
        assertEquals(expected,SafetyNumberV1.number(local,remote))
        assertEquals(expected,SafetyNumberV1.number(remote,local))
        assertEquals("63603 43024 24249 10054 81526 35912 47417 27627",
            SafetyNumberV1.number(local,remote.copy(dhKey=CryptoV1.b64(bytes(97)))))
        assertEquals(40,expected.replace(" ","").length)
    }
    @Test fun comparisonRequiresActiveMatchingLocalIdentityAndUnchangedDirectories() {
        val result=SafetyNumberV1.comparison(local,peerAccount,directory(local),directory(remote))
        assertTrue(result.matches(ownAccount,peerAccount)); assertFalse(result.matches(peerAccount,ownAccount))
        assertEquals(ownDevice,result.ownDeviceUid)
        assertEquals(SafetyNumberV1.number(local,remote),result.numbers.single().number)
        for (invalidOwn in listOf(directory(),directory(local.copy(signingKey=CryptoV1.b64(bytes(1)))),directory(local,changed=true))) {
            assertTrue(runCatching { SafetyNumberV1.comparison(local,peerAccount,invalidOwn,directory(remote)) }.isFailure)
        }
        assertTrue(runCatching { SafetyNumberV1.comparison(local,peerAccount,directory(local),directory(remote,changed=true)) }.isFailure)
        assertTrue(runCatching { SafetyNumberV1.comparison(local,peerAccount,directory(local),directory()) }.isFailure)
    }
    @Test fun rejectsChangedCheckpointMalformedDescriptorsAndWrongAccount() {
        val before=directory(remote)
        SafetyNumberV1.requireUnchanged(before,before)
        assertTrue(runCatching { SafetyNumberV1.requireUnchanged(before,before.copy(checkpoint=before.checkpoint.copy(sequence=2))) }.isFailure)
        assertTrue(runCatching { SafetyNumberV1.requireUnchanged(before,before.copy(requiresAcknowledgement=true)) }.isFailure)
        assertTrue(runCatching { SafetyNumberV1.number(local,remote.copy(accountUid=ownAccount)) }.isFailure)
        assertTrue(runCatching { SafetyNumberV1.number(local,remote.copy(dhKey="invalid")) }.isFailure)
    }
    @Test fun comparisonUiOnlyForReadyEffectiveE2eeAndAcknowledgedDirectory() {
        val ready=MessengerEncryptionStatus(ConversationSystemPolicy.OPTIONAL,ConversationEffectiveMode.E2EE,true)
        assertTrue(safetyNumberUiAvailable(ready,false,null,false))
        assertFalse(safetyNumberUiAvailable(ready,true,null,false))
        assertFalse(safetyNumberUiAvailable(ready,false,"error",false))
        assertFalse(safetyNumberUiAvailable(ready,false,null,true))
        assertFalse(safetyNumberUiAvailable(ready.copy(cryptoReady=false),false,null,false))
        assertFalse(safetyNumberUiAvailable(ready.copy(effectiveMode=ConversationEffectiveMode.PLAINTEXT),false,null,false))
        assertFalse(safetyNumberUiAvailable(null,false,null,false))
    }
}
