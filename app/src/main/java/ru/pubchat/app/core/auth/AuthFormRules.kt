package ru.pubchat.app.core.auth

/** Mirror /identity/v2 RegisterRequest limits before a request is sent.
 * The backend remains authoritative for validation and account policy.
 */
data class RegistrationPolicy(val maxUtf8Bytes: Int?)

object AuthFormRules {
    fun passwordCharacters(value: String): Int = Character.codePointCount(value, 0, value.length)
    fun passwordBytes(value: String): Int = value.toByteArray(Charsets.UTF_8).size
    fun policy(maxCharacters: Int?, maxBytes: Int?, hasByteField: Boolean): RegistrationPolicy? =
        if (maxCharacters == 128 && hasByteField && (maxBytes == null || maxBytes == 72)) RegistrationPolicy(maxBytes) else null
    fun violatesPolicy(password: String, policy: RegistrationPolicy?): Boolean =
        policy?.maxUtf8Bytes == 72 && (passwordBytes(password)>72 || password.contains('\u0000'))
    fun retryAfterMillis(header: String?, nowMillis: Long = System.currentTimeMillis()): Long {
        header?.trim()?.toLongOrNull()?.takeIf { it >= 0 }?.let { return it.coerceAtMost(Long.MAX_VALUE/1000)*1000 }
        val parsed = runCatching { java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US).parse(header.orEmpty())?.time }.getOrNull()
        return parsed?.let { (it-nowMillis).coerceAtLeast(0) } ?: 2000L
    }

    private val handlePattern = Regex("^[A-Za-z0-9_.]{3,32}$")

    fun validOptionalEmail(email: String): Boolean {
        val trimmed = email.trim()
        return trimmed.isEmpty() || (trimmed.length <= 254 &&
            Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(trimmed))
    }

    fun validHandle(handle: String): Boolean = handlePattern.matches(handle.trim())

    /** Local strength feedback only. The backend remains authoritative. */
    fun passwordStrength(password: String): Int {
        if (password.isEmpty()) return 0
        var score = 0
        if (passwordCharacters(password) >= 8) score++
        if (passwordCharacters(password) >= 12) score++
        if (password.any(Char::isLowerCase) && password.any(Char::isUpperCase)) score++
        if (password.any(Char::isDigit) && password.any { !it.isLetterOrDigit() }) score++
        return score
    }

    fun passwordConfirmationMatches(password: String, confirmation: String): Boolean =
        password.isNotEmpty() && confirmation.isNotEmpty() && password == confirmation

    fun canRegisterConfirmed(handle: String, displayName: String,
                             password: String, confirmation: String): Boolean =
        canRegister(handle, displayName, password) &&
            passwordConfirmationMatches(password, confirmation)

    fun canLogin(identifier: String, password: String): Boolean =
        identifier.trim().isNotEmpty() && identifier.length <= 255 &&
            password.isNotEmpty() && passwordCharacters(password) <= 128

    fun canRegister(handle: String, displayName: String, password: String): Boolean =
        validHandle(handle) &&
            displayName.trim().length <= 80 &&
            passwordCharacters(password) in 8..128

    fun registrationHint(handle: String, displayName: String, password: String): String? = when {
        handle.isNotEmpty() && !validHandle(handle) ->
            "Логин: 3–32 символа, латиница, цифры, точка или подчёркивание."
        displayName.trim().length > 80 -> "Имя: не более 80 символов."
        password.isNotEmpty() && passwordCharacters(password) !in 8..128 ->
            "Пароль должен содержать от 8 до 128 символов."
        else -> null
    }
}
