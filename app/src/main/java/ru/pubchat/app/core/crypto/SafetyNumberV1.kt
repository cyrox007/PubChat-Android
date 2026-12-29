package ru.pubchat.app.core.crypto

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID

internal data class SafetyPublicDevice(val accountUid: String, val deviceUid: String, val signingKey: String, val dhKey: String)
internal data class PeerSafetyNumber(val deviceUid: String, val number: String)
internal data class SafetyNumberComparison(val ownerUid: String, val peerUid: String, val ownDeviceUid: String, val numbers: List<PeerSafetyNumber>) {
    fun matches(owner: String, peer: String) = ownerUid == owner && peerUid == peer
}

/** Byte-compatible read-only port of Web deviceVerification.js safetyDigest + formatSafetyNumber.
 * This compares public identity descriptors only; it cannot mark a device verified.
 */
internal object SafetyNumberV1 {
    private fun canonicalUid(value: String): String = UUID.fromString(value).toString().also { require(it == value) }
    private fun canonical(device: SafetyPublicDevice): String {
        canonicalUid(device.accountUid); canonicalUid(device.deviceUid)
        CryptoV1.parseB64(device.signingKey, 32); CryptoV1.parseB64(device.dhKey, 32)
        // Web JSON.stringify descriptor insertion order. UUID/base64url are canonical ASCII.
        return "{\"account_uid\":\"${device.accountUid}\",\"device_uid\":\"${device.deviceUid}\",\"identity_signing_key\":\"${device.signingKey}\",\"identity_dh_key\":\"${device.dhKey}\"}"
    }
    fun number(own: SafetyPublicDevice, peer: SafetyPublicDevice): String {
        require(own.accountUid != peer.accountUid && own.deviceUid != peer.deviceUid)
        val entries = listOf(own, peer).sortedBy { "${it.accountUid}:${it.deviceUid}" }
        val bytes = MessageDigest.getInstance("SHA-256").digest(
            ("pubchat-safety-number-v1\u0000" + canonical(entries[0]) + "\u0000" + canonical(entries[1])).toByteArray(Charsets.UTF_8))
        val words = ByteBuffer.wrap(bytes) // Big-endian unsigned uint32, same as Web DataView.
        return (0 until 8).joinToString(" ") { ((words.int.toLong() and 0xffffffffL) % 100000L).toString().padStart(5, '0') }
    }
    fun comparison(local: SafetyPublicDevice, peerUid: String, own: PeerDirectoryInspection,
        peer: PeerDirectoryInspection): SafetyNumberComparison {
        canonicalUid(local.accountUid); canonicalUid(peerUid)
        require(local.accountUid != peerUid && !own.requiresAcknowledgement && !peer.requiresAcknowledgement)
        val registered = requireNotNull(own.devices[local.deviceUid]) { "Local device is not active" }
        require(registered.deviceUid == local.deviceUid && local.signingKey == CryptoV1.b64(registered.signingKey) &&
            local.dhKey == CryptoV1.b64(registered.identityDhKey)) { "Local public identity differs from active directory" }
        require(peer.devices.isNotEmpty()) { "No active peer devices" }
        val numbers = peer.devices.toSortedMap().map { (uid, device) ->
            require(uid == device.deviceUid)
            PeerSafetyNumber(uid, number(local, SafetyPublicDevice(peerUid, uid,
                CryptoV1.b64(device.signingKey), CryptoV1.b64(device.identityDhKey))))
        }
        return SafetyNumberComparison(local.accountUid, peerUid, local.deviceUid, numbers)
    }
    fun requireUnchanged(before: PeerDirectoryInspection, after: PeerDirectoryInspection) {
        // checked() already authenticates each directory snapshot hash and history.
        require(!before.requiresAcknowledgement && !after.requiresAcknowledgement && before.checkpoint == after.checkpoint)
    }
}
