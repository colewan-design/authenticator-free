package com.example.authenticator.core.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class OtpAuthUriParserTest {

    private fun success(uri: String): OtpAuthData = when (val r = OtpAuthUriParser.parse(uri)) {
        is OtpAuthParseResult.Success -> r.data
        is OtpAuthParseResult.Failure -> fail("Expected success for $uri but got ${r.error}") as Nothing
    }

    private fun failure(uri: String): OtpAuthError = when (val r = OtpAuthUriParser.parse(uri)) {
        is OtpAuthParseResult.Success -> fail("Expected failure for $uri") as Nothing
        is OtpAuthParseResult.Failure -> r.error
    }

    @Test
    fun parsesKeyUriFormatExample() {
        val data = success("otpauth://totp/Example:alice@google.com?secret=JBSWY3DPEHPK3PXP&issuer=Example")
        assertEquals(OtpType.TOTP, data.type)
        assertEquals("Example", data.issuer)
        assertEquals("alice@google.com", data.accountName)
        assertArrayEquals(Base32Decoder.decode("JBSWY3DPEHPK3PXP"), data.secret)
        assertEquals(OtpAlgorithm.SHA1, data.algorithm)
        assertEquals(6, data.digits)
        assertEquals(30, data.periodSeconds)
    }

    @Test
    fun parsesAllParameters() {
        val data = success(
            "otpauth://totp/ACME%20Co:john.doe@email.com?secret=HXDMVJECJJWSRB3HWIZR4IFUGFTMXBOZ" +
                "&issuer=ACME%20Co&algorithm=SHA512&digits=8&period=60",
        )
        assertEquals("ACME Co", data.issuer)
        assertEquals("john.doe@email.com", data.accountName)
        assertEquals(OtpAlgorithm.SHA512, data.algorithm)
        assertEquals(8, data.digits)
        assertEquals(60, data.periodSeconds)
    }

    @Test
    fun parsesHotpWithCounter() {
        val data = success("otpauth://hotp/Service:bob?secret=JBSWY3DPEHPK3PXP&counter=42")
        assertEquals(OtpType.HOTP, data.type)
        assertEquals(42L, data.counter)
        assertEquals("Service", data.issuer)
    }

    @Test
    fun hotpWithoutCounterDefaultsToZero() {
        assertEquals(0L, success("otpauth://hotp/bob?secret=JBSWY3DPEHPK3PXP").counter)
    }

    @Test
    fun issuerParameterTakesPrecedenceAndLabelWithoutIssuerWorks() {
        assertEquals("GitHub", success("otpauth://totp/octocat?secret=JBSWY3DPEHPK3PXP&issuer=GitHub").issuer)
        val noIssuer = success("otpauth://totp/octocat?secret=JBSWY3DPEHPK3PXP")
        assertEquals("", noIssuer.issuer)
        assertEquals("octocat", noIssuer.accountName)
        assertEquals("Laravel", success("otpauth://totp/Laravel:user%40example.com?secret=JBSWY3DPEHPK3PXP").issuer)
    }

    @Test
    fun handlesCommonProviderVariants() {
        // Case-insensitive scheme/type, lowercase secret, spaces in secret, '+' as space in query.
        val data = success("OTPAUTH://TOTP/Big+Corp:me?secret=jbsw%20y3dp%20ehpk%203pxp&issuer=Big+Corp&algorithm=sha256")
        assertEquals("Big Corp", data.issuer)
        assertEquals("Big+Corp", success("otpauth://totp/Big+Corp:me?secret=JBSWY3DPEHPK3PXP").issuer)
        assertEquals(OtpAlgorithm.SHA256, data.algorithm)
        assertEquals("me", data.accountName)
        // Unicode labels.
        assertEquals("Café", success("otpauth://totp/Caf%C3%A9:me?secret=JBSWY3DPEHPK3PXP").issuer)
        // A space after the colon is trimmed.
        assertEquals("alice", success("otpauth://totp/Example:%20alice?secret=JBSWY3DPEHPK3PXP").accountName)
    }

    @Test
    fun ignoresImageAndUnknownParameters() {
        val data = success("otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP&image=https%3A%2F%2Fexample.com%2Flogo.png&foo=bar")
        assertEquals("A", data.issuer)
    }

    @Test
    fun duplicateParametersDoNotOverrideTheFirst() {
        val data = success("otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP&secret=GEZDGNBVGY3TQOJQ")
        assertArrayEquals(Base32Decoder.decode("JBSWY3DPEHPK3PXP"), data.secret)
    }

    @Test
    fun rejectsMalformedAndUnsupportedCodes() {
        assertEquals(OtpAuthError.EMPTY, failure(""))
        assertEquals(OtpAuthError.EMPTY, failure("   "))
        assertEquals(OtpAuthError.NOT_OTPAUTH, failure("https://example.com"))
        assertEquals(OtpAuthError.NOT_OTPAUTH, failure("WIFI:S:home;T:WPA;P:pass;;"))
        assertEquals(OtpAuthError.MIGRATION_UNSUPPORTED, failure("otpauth-migration://offline?data=CjEKCkhlbGxvId6tvu8"))
        assertEquals(OtpAuthError.UNSUPPORTED_TYPE, failure("otpauth://steam/Steam:me?secret=JBSWY3DPEHPK3PXP"))
        assertEquals(OtpAuthError.UNSUPPORTED_TYPE, failure("otpauth://yaotp/x?secret=JBSWY3DPEHPK3PXP"))
        assertEquals(OtpAuthError.MALFORMED, failure("otpauth://totp"))
        assertEquals(OtpAuthError.MALFORMED, failure("otpauth:///A:b?secret=JBSWY3DPEHPK3PXP"))
        assertEquals(OtpAuthError.MALFORMED, failure("otpauth://totp/A%ZZ:b?secret=JBSWY3DPEHPK3PXP"))
        assertEquals(OtpAuthError.MALFORMED, failure("otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP%"))
        assertEquals(OtpAuthError.MALFORMED, failure("otpauth://totp/%FF%FE:b?secret=JBSWY3DPEHPK3PXP"))
        assertEquals(OtpAuthError.INVALID_LABEL, failure("otpauth://totp/?secret=JBSWY3DPEHPK3PXP"))
        assertEquals(OtpAuthError.MISSING_SECRET, failure("otpauth://totp/A:b?issuer=A"))
        assertEquals(OtpAuthError.MISSING_SECRET, failure("otpauth://totp/A:b?secret="))
        assertEquals(OtpAuthError.INVALID_SECRET, failure("otpauth://totp/A:b?secret=NOT*BASE32"))
        assertEquals(OtpAuthError.INVALID_SECRET, failure("otpauth://totp/A:b?secret=JBSWY3DP18"))
        assertEquals(OtpAuthError.SECRET_TOO_SHORT, failure("otpauth://totp/A:b?secret=JBSWY3DP"))
        assertEquals(OtpAuthError.SECRET_TOO_LONG, failure("otpauth://totp/A:b?secret=" + "A".repeat(300)))
        assertEquals(OtpAuthError.UNSUPPORTED_ALGORITHM, failure("otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP&algorithm=MD5"))
        assertEquals(OtpAuthError.UNSUPPORTED_DIGITS, failure("otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP&digits=7"))
        assertEquals(OtpAuthError.UNSUPPORTED_DIGITS, failure("otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP&digits=5"))
        assertEquals(OtpAuthError.UNSUPPORTED_DIGITS, failure("otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP&digits=six"))
        assertEquals(OtpAuthError.INVALID_PERIOD, failure("otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP&period=0"))
        assertEquals(OtpAuthError.INVALID_PERIOD, failure("otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP&period=-30"))
        assertEquals(OtpAuthError.INVALID_PERIOD, failure("otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP&period=999999"))
        assertEquals(OtpAuthError.INVALID_COUNTER, failure("otpauth://hotp/A:b?secret=JBSWY3DPEHPK3PXP&counter=-1"))
        assertEquals(OtpAuthError.INVALID_COUNTER, failure("otpauth://hotp/A:b?secret=JBSWY3DPEHPK3PXP&counter=abc"))
        assertEquals(OtpAuthError.TOO_LONG, failure("otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP&x=" + "a".repeat(5000)))
    }

    @Test
    fun errorMessagesNeverEchoThePayload() {
        val payload = "otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP&algorithm=MD5"
        val error = failure(payload)
        assertFalse(error.message.contains("JBSWY3DPEHPK3PXP"))
    }

    @Test
    fun toStringRedactsTheSecret() {
        val data = success("otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP")
        assertTrue(data.toString().contains("<redacted>"))
        assertFalse(data.toString().contains("JBSWY3DP"))
    }

    @Test
    fun wipeZeroesTheSecret() {
        val data = success("otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP")
        data.wipe()
        assertTrue(data.secret.all { it == 0.toByte() })
    }

    @Test
    fun buildProducesParseableStandardUris() {
        val secret = Base32Decoder.decode("JBSWY3DPEHPK3PXP")
        val totp = OtpAuthUriParser.build(OtpType.TOTP, "ACME Co", "john@x.com", secret, OtpAlgorithm.SHA256, 8, 60, 0)
        assertEquals(
            "otpauth://totp/ACME%20Co:john%40x.com?secret=JBSWY3DPEHPK3PXP&issuer=ACME%20Co&algorithm=SHA256&digits=8&period=60",
            totp,
        )
        val parsed = success(totp)
        assertEquals("ACME Co", parsed.issuer)
        assertEquals("john@x.com", parsed.accountName)
        assertEquals(OtpAlgorithm.SHA256, parsed.algorithm)
        assertEquals(8, parsed.digits)
        assertEquals(60, parsed.periodSeconds)

        val hotp = OtpAuthUriParser.build(OtpType.HOTP, "", "Café user", secret, OtpAlgorithm.SHA1, 6, 30, 7)
        assertEquals("otpauth://hotp/Caf%C3%A9%20user?secret=JBSWY3DPEHPK3PXP&algorithm=SHA1&digits=6&counter=7", hotp)
        val parsedHotp = success(hotp)
        assertEquals(7L, parsedHotp.counter)
        assertEquals("", parsedHotp.issuer)
        assertEquals("Café user", parsedHotp.accountName)
    }

    @Test
    fun encodedColonIsAValidIssuerSeparator() {
        // Key URI format: issuer and account may be separated by a literal or URL-encoded colon.
        val data = success("otpauth://totp/Example%3Aalice?secret=JBSWY3DPEHPK3PXP")
        assertEquals("Example", data.issuer)
        assertEquals("alice", data.accountName)
    }
}
