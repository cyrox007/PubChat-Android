package ru.pubchat.app.core.calls

/** Signaling availability alone is not a call and must not open a modal. */
internal fun shouldShowCallDialog(phase: String, peerUid: String?): Boolean =
    !peerUid.isNullOrBlank() && phase in setOf(
        "incoming", "outgoing", "connecting", "reconnecting", "active",
        "video_track", "error", "disconnected",
    )

/** Explicit answer intent survives the OS permission dialog, never a different offer/Account. */
internal data class IncomingCallPermissionRequest(val accountUid: String, val callUid: String, val video: Boolean)
internal enum class IncomingPermissionDecision { ACCEPT, DENIED, STALE }
internal fun incomingPermissionDecision(
    request: IncomingCallPermissionRequest, accountUid: String, pendingCallUid: String?,
    video: Boolean, foreground: Boolean, microphoneGranted: Boolean, cameraGranted: Boolean,
): IncomingPermissionDecision = when {
    !foreground || request.accountUid != accountUid || request.callUid != pendingCallUid || request.video != video -> IncomingPermissionDecision.STALE
    !microphoneGranted || (request.video && !cameraGranted) -> IncomingPermissionDecision.DENIED
    else -> IncomingPermissionDecision.ACCEPT
}

/** ICE configuration completion belongs to the accepted offer, not a later call. */
internal fun canCompleteIncomingAcceptance(generation: Long, currentGeneration: Long, expectedUid: String,
    acceptingUid: String?, pendingUid: String?): Boolean =
    generation == currentGeneration && expectedUid == acceptingUid && expectedUid == pendingUid
