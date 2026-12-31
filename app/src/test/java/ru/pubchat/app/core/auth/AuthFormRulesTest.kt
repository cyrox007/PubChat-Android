package ru.pubchat.app.core.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthFormRulesTest {
    @Test fun loginRequiresIdentifierAndAllowsLegacyShortPassword() {
        assertFalse(AuthFormRules.canLogin("", "secret"))
        assertFalse(AuthFormRules.canLogin("   ", "secret"))
        assertFalse(AuthFormRules.canLogin("user", ""))
        assertTrue(AuthFormRules.canLogin("  user  ", "p"))
        assertFalse(AuthFormRules.canLogin("user", "a".repeat(129)))
        assertFalse(AuthFormRules.canLogin("a".repeat(256), "valid"))
    }

    @Test fun signupHonorsBackendPasswordLengthsAndHandlePattern() {
        assertFalse(AuthFormRules.canRegister("alex", "", "1234567"))
        assertTrue(AuthFormRules.canRegister("alex", "", "12345678"))
        assertTrue(AuthFormRules.canRegister("alex_2026.test", "Александр", "p".repeat(128)))
        assertFalse(AuthFormRules.canRegister("alex", "", "p".repeat(129)))
        assertFalse(AuthFormRules.canRegister("a", "", "12345678"))
        assertFalse(AuthFormRules.canRegister("a".repeat(33), "", "12345678"))
        assertFalse(AuthFormRules.canRegister("bad handle", "", "12345678"))
        assertFalse(AuthFormRules.canRegister("кириллица", "", "12345678"))
        assertFalse(AuthFormRules.canRegister("alex", "А".repeat(81), "12345678"))
    }

    @Test fun hintsArePreciseAndOptionalNameIsAccepted() {
        assertEquals("Пароль должен содержать от 8 до 128 символов.",
            AuthFormRules.registrationHint("alex", "", "123"))
        assertEquals("Логин: 3–32 символа, латиница, цифры, точка или подчёркивание.",
            AuthFormRules.registrationHint("bad handle", "", "12345678"))
        assertNull(AuthFormRules.registrationHint("alex", "", "12345678"))
        assertTrue(AuthFormRules.validHandle("alex.2026_"))
        assertFalse(AuthFormRules.validHandle("alex-hyphen"))
    }
    @Test fun confirmationMustMatchAndStrengthUpdatesWithInput() {
        assertFalse(AuthFormRules.canRegisterConfirmed("alex", "", "password123", ""))
        assertFalse(AuthFormRules.canRegisterConfirmed("alex", "", "password123", "other"))
        assertTrue(AuthFormRules.canRegisterConfirmed("alex", "", "password123", "password123"))
        assertFalse(AuthFormRules.passwordConfirmationMatches("secret", ""))
        assertTrue(AuthFormRules.passwordConfirmationMatches("secret", "secret"))
        assertEquals(0, AuthFormRules.passwordStrength(""))
        assertTrue(AuthFormRules.passwordStrength("StrongPassword12!") >
            AuthFormRules.passwordStrength("password"))
    }

    @Test
    fun stagedPasswordPolicyAndRetryAfter() {
        val compat = AuthFormRules.policy(128,72,true)!!
        val active = AuthFormRules.policy(128,null,true)!!
        assertNull(AuthFormRules.policy(128,null,false))
        assertTrue(AuthFormRules.violatesPolicy("я".repeat(37),compat))
        assertTrue(AuthFormRules.violatesPolicy("😀".repeat(19),compat))
        assertFalse(AuthFormRules.violatesPolicy("я".repeat(37),active))
        assertFalse(AuthFormRules.violatesPolicy("😀".repeat(128),null))
        assertTrue(AuthFormRules.canRegister("alex","Alex","😀".repeat(128)))
        assertFalse(AuthFormRules.canRegister("alex","Alex","😀".repeat(129)))
        assertEquals(512,AuthFormRules.passwordBytes("😀".repeat(128)))
        assertEquals(2000L,AuthFormRules.retryAfterMillis("2",0))
        assertEquals(2000L,AuthFormRules.retryAfterMillis(null,0))
        assertEquals(5000L,AuthFormRules.retryAfterMillis("Thu, 01 Jan 1970 00:00:05 GMT",0))
    }


    @Test
    fun retryAfterStrictBoundaryAndUnicodeParity() {
        val values=listOf("0" to 0L,"5" to 5000L," 0003 " to 3000L,
            "Thu, 01 Jan 1970 00:00:05 GMT" to 5000L,
            "Wed, 31 Dec 1969 23:59:59 GMT" to 0L,
            "Fri, 30 Feb 2024 00:00:00 GMT" to 2000L,
            "Fri, 01 Jan 1970 00:00:05 GMT" to 2000L,
            "Thu, 01 Jan 1970 00:00:05 GMT junk" to 2000L,
            "-1" to 2000L,"+3" to 2000L,"1.5" to 2000L,"1e3" to 2000L,
            "999999999999999999999" to 2000L,"2147484" to 2000L,
            "2147483" to 2147483000L,"12junk" to 2000L)
        values.forEach { (raw,expected)-> assertEquals(raw,expected,AuthFormRules.retryAfterMillis(raw,0)) }
        assertEquals(2000L,AuthFormRules.retryAfterMillis(null,0))
        assertEquals(2000L,AuthFormRules.retryAfterMillis("Thu, 01 Jan 1970 00:00:05 GMT",Long.MIN_VALUE))
        val compat=RegistrationPolicy(72)
        for(n in listOf(71,72,73,127,128,129)) {
            val value="a".repeat(n)
            assertEquals(n,AuthFormRules.passwordCharacters(value))
            assertEquals(n,AuthFormRules.passwordBytes(value))
            assertEquals(n>72,AuthFormRules.violatesPolicy(value,compat))
        }
        assertEquals(128,AuthFormRules.passwordCharacters("е\u0301".repeat(64)))
        assertEquals(128,AuthFormRules.passwordCharacters("😀".repeat(128)))
        assertFalse(AuthFormRules.passwordConfirmationMatches("é1234567","e\u03011234567"))
        assertEquals(72,AuthFormRules.passwordBytes("😀".repeat(18)))
        assertFalse(AuthFormRules.violatesPolicy("я".repeat(36),compat))
        assertTrue(AuthFormRules.violatesPolicy("a".repeat(8)+"\u0000",compat))
        assertFalse(AuthFormRules.violatesPolicy("a".repeat(8)+"\u0000",null))
    }
}
