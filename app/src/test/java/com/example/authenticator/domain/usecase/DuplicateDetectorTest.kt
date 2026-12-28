package com.example.authenticator.domain.usecase

import com.example.authenticator.core.crypto.OtpType
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DuplicateDetectorTest {

    private val existingId = UUID.randomUUID()
    private val existing = listOf(
        DuplicateCandidate(existingId, "GitHub", "octocat", OtpType.TOTP, byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10)),
        DuplicateCandidate(UUID.randomUUID(), "Google", "me@gmail.com", OtpType.TOTP, byteArrayOf(9, 9, 9, 9, 9, 9, 9, 9, 9, 9)),
    )

    @Test
    fun sameSecretAndTypeIsADuplicate() {
        val candidate = DuplicateCandidate(null, "Other", "name", OtpType.TOTP, byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10))
        assertEquals(existingId, DuplicateDetector.findDuplicate(candidate, existing))
    }

    @Test
    fun sameLabelIgnoringCaseAndWhitespaceIsADuplicate() {
        val candidate = DuplicateCandidate(null, "  github ", "OCTOCAT", OtpType.TOTP, byteArrayOf(5, 5, 5, 5, 5, 5, 5, 5, 5, 5))
        assertEquals(existingId, DuplicateDetector.findDuplicate(candidate, existing))
    }

    @Test
    fun sameIdIsADuplicate() {
        val candidate = DuplicateCandidate(existingId, "Renamed", "x", OtpType.HOTP, byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 1))
        assertEquals(existingId, DuplicateDetector.findDuplicate(candidate, existing))
    }

    @Test
    fun differentAccountIsNotADuplicate() {
        val candidate = DuplicateCandidate(null, "GitHub", "another-user", OtpType.TOTP, byteArrayOf(7, 7, 7, 7, 7, 7, 7, 7, 7, 7))
        assertNull(DuplicateDetector.findDuplicate(candidate, existing))
    }

    @Test
    fun sameSecretWithDifferentTypeIsNotADuplicate() {
        val candidate = DuplicateCandidate(null, "Other", "name", OtpType.HOTP, byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10))
        assertNull(DuplicateDetector.findDuplicate(candidate, existing))
    }

    @Test
    fun undecryptableExistingEntriesAreComparedByLabelOnly() {
        val broken = listOf(DuplicateCandidate(existingId, "Bank", "me", OtpType.TOTP, ByteArray(0)))
        assertNull(DuplicateDetector.findDuplicate(DuplicateCandidate(null, "Other", "x", OtpType.TOTP, ByteArray(0).copyOf(1)), broken))
        assertEquals(existingId, DuplicateDetector.findDuplicate(DuplicateCandidate(null, "bank", "ME", OtpType.TOTP, byteArrayOf(1)), broken))
    }
}
