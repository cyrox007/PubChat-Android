package ru.pubchat.app.core.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Activity-retained memory only. Never put this in Bundle/SavedStateHandle. */
class AuthFormState(private val elapsedMillis: () -> Long) {
    var registration by mutableStateOf(false)
        private set
    var identifier by mutableStateOf("")
    var handle by mutableStateOf("")
    var name by mutableStateOf("")
    var email by mutableStateOf("")
    var password by mutableStateOf("")
    var confirmation by mutableStateOf("")
    var intent by mutableStateOf("open")
    var submitting by mutableStateOf(false)
        private set
    var registrationPolicy by mutableStateOf<RegistrationPolicy?>(null)
        private set
    var retryUntilElapsed by mutableStateOf(0L)
        private set
    private var policyGeneration=0L
    private var active=true

    fun selectMode(nextRegistration:Boolean):Boolean {
        if (!active || submitting || registration==nextRegistration) return false
        policyGeneration++
        registration=nextRegistration
        password=""
        confirmation=""
        return true
    }

    fun beginPolicyRequest():Long? = if(active && registration) ++policyGeneration else null

    fun completePolicyRequest(generation:Long, result:RegistrationPolicy?) {
        if(active && registration && generation==policyGeneration) registrationPolicy=result
    }

    fun remainingSeconds():Long {
        val ms=(retryUntilElapsed-elapsedMillis()).coerceAtLeast(0)
        return ms/1000 + if(ms%1000>0) 1 else 0
    }

    fun canSubmit(handleAvailability:Boolean?, handleChecking:Boolean):Boolean =
        active && !submitting && remainingSeconds()==0L && if(registration) {
            AuthFormRules.canRegisterConfirmed(handle,name,password,confirmation) &&
                AuthFormRules.validOptionalEmail(email) &&
                !AuthFormRules.violatesPolicy(password,registrationPolicy) &&
                handleAvailability!=false && !handleChecking
        } else AuthFormRules.canLogin(identifier,password)

    fun beginSubmission(handleAvailability:Boolean?, handleChecking:Boolean):Boolean {
        if(!canSubmit(handleAvailability,handleChecking)) return false
        submitting=true
        return true
    }

    /** Apply authoritative response before enabling the submit button. */
    fun failSubmission(retryUntil:Long, compatibilityRejected:Boolean) {
        if(!active) return
        retryUntilElapsed=maxOf(retryUntilElapsed,retryUntil)
        if(compatibilityRejected) {
            policyGeneration++
            registrationPolicy=RegistrationPolicy(72)
        }
        submitting=false
    }

    fun completeSubmission() {
        policyGeneration++
        submitting=false
        password=""
        confirmation=""
        registration=false
        identifier=""
        handle=""
        name=""
        email=""
        intent="open"
        retryUntilElapsed=0L
        registrationPolicy=null
    }

    fun close() {
        active=false
        completeSubmission()
    }
}
