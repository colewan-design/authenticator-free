package com.example.authenticator.data.backup

import com.example.authenticator.core.crypto.Base32Decoder
import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.core.crypto.TotpGenerator
import com.example.authenticator.core.security.BackupCrypto
import com.example.authenticator.core.security.BackupException
import com.example.authenticator.core.security.EncryptionManager
import com.example.authenticator.core.security.VaultException
import com.example.authenticator.domain.model.BackupEntry
import com.example.authenticator.testing.newVault
import java.security.SecureRandom
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Simulates exporting on one device and restoring on another. Each "device" has its own
 * Keystore and vault key; only the password-encrypted file travels between them.
 */
class CrossDeviceBackupTest {

    private val password = "a long backup passphrase".toCharArray()

    @Test
    fun backupRestoresOnADeviceWithDifferentKeys() {
        // Device A
        val vaultA = newVault().also { it.bootstrap(false) }
        val protectorA = EncryptionManager(vaultA, SecureRandom())
        val id = UUID.randomUUID()
        val secret = Base32Decoder.decode("JBSWY3DPEHPK3PXP")
        val storedOnA = protectorA.encrypt(id, secret)

        val exported = protectorA.decrypt(id, storedOnA)
        val entry = BackupEntry(
            id, "GitHub", "octocat", exported, OtpType.TOTP, OtpAlgorithm.SHA1, 6, 30, 0,
            null, "#00796B", "letter", false, 0, 1, 1,
        )
        val file = BackupCrypto().encrypt(BackupCodec.encode(emptyList(), listOf(entry), 5), password, BackupCrypto.MIN_ITERATIONS)
        entry.wipe()

        // Device B: a completely independent vault.
        val vaultB = newVault().also { it.bootstrap(false) }
        val protectorB = EncryptionManager(vaultB, SecureRandom())

        // Device-bound ciphertext from A is useless on B…
        assertThrows(VaultException.Corrupted::class.java) { protectorB.decrypt(id, storedOnA) }

        // …but the portable backup restores.
        val restored = BackupCodec.decode(BackupCrypto().decrypt(file, password)).entries.single()
        val storedOnB = protectorB.encrypt(restored.id, restored.secret)
        val recovered = protectorB.decrypt(restored.id, storedOnB)
        assertArrayEquals(secret, recovered)
        assertEquals(
            TotpGenerator.generate(secret, 1_700_000_000),
            TotpGenerator.generate(recovered, 1_700_000_000),
        )
    }

    @Test
    fun wrongPasswordOnTheOtherDeviceFails() {
        val file = BackupCrypto().encrypt(BackupCodec.encode(emptyList(), emptyList(), 0), password, BackupCrypto.MIN_ITERATIONS)
        val error = assertThrows(BackupException::class.java) { BackupCrypto().decrypt(file, "not the password".toCharArray()) }
        assertEquals(BackupException.Reason.AUTHENTICATION_FAILED, error.reason)
    }
}
