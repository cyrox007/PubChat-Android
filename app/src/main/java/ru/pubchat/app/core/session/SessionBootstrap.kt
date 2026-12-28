package ru.pubchat.app.core.session

/**
 * Startup is not an authoritative logout on a transport or catalog failure.
 * Only rejection from the identity request (after the caller's normal refresh
 * attempt) proves that a stored session cannot currently be used.
 */
internal object SessionBootstrap {
    sealed interface Result<out Identity, out Spaces> {
        data object Missing : Result<Nothing, Nothing>
        data object Rejected : Result<Nothing, Nothing>
        data object Unavailable : Result<Nothing, Nothing>
        data class Ready<I, S>(val identity: I, val spaces: S) : Result<I, S>
    }

    // Only structured error codes from the identity /me and /refresh
    // endpoints are authoritative. A proxy or CSRF 401 is not.
    fun identityRejected(status: Int, errorType: String?): Boolean =
        status == 401 && errorType in setOf(
            "missing_token", "invalid_token", "invalid_session", "session_revoked",
            "invalid_refresh_token", "session_not_found", "session_mismatch", "invalid_subject",
        )

    fun <I, S> restore(
        hasCredentials: () -> Boolean,
        loadIdentity: () -> I,
        identityRejected: (Exception) -> Boolean,
        clearRejectedSession: () -> Unit,
        loadSpaces: () -> S,
    ): Result<I, S> {
        if (!hasCredentials()) return Result.Missing
        val identity = try {
            loadIdentity()
        } catch (failure: Exception) {
            if (!identityRejected(failure)) return Result.Unavailable
            clearRejectedSession()
            return Result.Rejected
        }
        return completeAuthenticated(identity, loadSpaces)
    }

    /** Authentication and session persistence are completed before catalog loading.
     * Any auth/persistence exception remains authoritative to the existing auth form;
     * failure only in the catalog is instead a recoverable already-signed-in session.
     */
    fun <I, S> admit(
        authenticate: () -> I,
        persistIdentity: (I) -> Unit,
        loadSpaces: () -> S,
    ): Result<I, S> {
        val identity = authenticate()
        persistIdentity(identity)
        return completeAuthenticated(identity, loadSpaces)
    }

    private fun <I, S> completeAuthenticated(identity: I, loadSpaces: () -> S): Result<I, S> {
        // A catalog failure is not proof of invalid identity. Revalidate on manual retry.
        val spaces = try {
            loadSpaces()
        } catch (_: Exception) {
            return Result.Unavailable
        }
        return Result.Ready(identity, spaces)
    }
}
