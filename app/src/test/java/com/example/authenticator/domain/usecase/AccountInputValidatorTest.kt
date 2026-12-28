package com.example.authenticator.domain.usecase

import com.example.authenticator.core.crypto.Base32Decoder
import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountInputValidatorTest {

    private val valid = AccountInput(
        issuer = "GitHub",
        accountName = "octocat",
        secret = "jbsw y3dp ehpk 3pxp",
        type = OtpType.TOTP,
        algorithm = OtpAlgorithm.SHA1,
        digits = 6,
        period = "30",
        counter = "0",
    )

    private fun errors(input: AccountInput): AccountInputErrors =
        (AccountInputValidator.validate(input) as AccountValidationResult.Invalid).errors

    @Test
    fun acceptsValidTotpInput() {
        val result = AccountInputValidator.validate(valid) as AccountValidationResult.Valid
        assertEquals("GitHub", result.account.issuer)
        assertArrayEquals(Base32Decoder.decode("JBSWY3DPEHPK3PXP"), result.account.secret)
        assertEquals(30, result.account.period)
    }

    @Test
    fun acceptsValidHotpInput() {
        val result = AccountInputValidator.validate(valid.copy(type = OtpType.HOTP, counter = "17", period = "")) as AccountValidationResult.Valid
        assertEquals(17L, result.account.counter)
    }

    @Test
    fun requiresAName() {
        assertNotNull(errors(valid.copy(issuer = " ", accountName = "")).accountName)
        assertTrue(AccountInputValidator.validate(valid.copy(issuer = "")) is AccountValidationResult.Valid)
    }

    @Test
    fun validatesSecret() {
        assertEquals("Enter the setup key.", errors(valid.copy(secret = "  ")).secret)
        assertNotNull(errors(valid.copy(secret = "JBSWY3DP1EHPK3PX")).secret)
        assertNotNull(errors(valid.copy(secret = "JBSWY3DP")).secret)
        assertNotNull(errors(valid.copy(secret = "A".repeat(300))).secret)
    }

    @Test
    fun validatesPeriodAndCounter() {
        assertNotNull(errors(valid.copy(period = "0")).period)
        assertNotNull(errors(valid.copy(period = "abc")).period)
        assertNotNull(errors(valid.copy(period = "301")).period)
        assertNull(errors(valid.copy(period = "301", accountName = "")).counter)
        assertNotNull(errors(valid.copy(type = OtpType.HOTP, counter = "-1")).counter)
        assertNotNull(errors(valid.copy(type = OtpType.HOTP, counter = "x")).counter)
    }

    @Test
    fun validatesDigitsAndLengths() {
        assertNotNull(errors(valid.copy(digits = 7)).digits)
        assertNotNull(errors(valid.copy(issuer = "x".repeat(200))).issuer)
        assertNotNull(errors(valid.copy(accountName = "bad\u0000name")).accountName)
    }

    @Test
    fun inputToStringIsRedacted() {
        assertTrue(valid.toString().contains("<redacted>"))
        assertTrue(!valid.toString().contains("jbsw"))
    }
}
