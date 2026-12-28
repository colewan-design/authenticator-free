package com.example.authenticator.data.backup

import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.core.security.BackupException
import com.example.authenticator.domain.model.BackupEntry
import com.example.authenticator.domain.model.Category
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupCodecTest {

    private val category = Category(UUID.randomUUID(), "Work", "#1565C0", 0)

    private fun entry(issuer: String = "GitHub", type: OtpType = OtpType.TOTP, counter: Long = 0, categoryId: UUID? = category.id) =
        BackupEntry(
            id = UUID.randomUUID(),
            issuer = issuer,
            accountName = "me",
            secret = ByteArray(20) { it.toByte() },
            type = type,
            algorithm = OtpAlgorithm.SHA256,
            digits = 8,
            period = 60,
            counter = counter,
            categoryId = categoryId,
            color = "#2E7D32",
            icon = "code",
            isFavorite = true,
            sortOrder = 3,
            createdAt = 10,
            updatedAt = 20,
        )

    @Test
    fun roundTripPreservesEverything() {
        val totp = entry()
        val hotp = entry(issuer = "Bank", type = OtpType.HOTP, counter = 99, categoryId = null)
        val decoded = BackupCodec.decode(BackupCodec.encode(listOf(category), listOf(totp, hotp), 1234))
        assertEquals(1234L, decoded.exportedAt)
        assertEquals(listOf(category), decoded.categories)
        assertEquals(0, decoded.invalidEntries)
        val a = decoded.entries[0]
        assertEquals(totp.id, a.id)
        assertEquals("GitHub", a.issuer)
        assertArrayEquals(totp.secret, a.secret)
        assertEquals(OtpAlgorithm.SHA256, a.algorithm)
        assertEquals(8, a.digits)
        assertEquals(60, a.period)
        assertEquals(category.id, a.categoryId)
        assertEquals("#2E7D32", a.color)
        assertEquals("code", a.icon)
        assertEquals(true, a.isFavorite)
        assertEquals(3, a.sortOrder)
        assertEquals(99L, decoded.entries[1].counter)
        assertEquals(OtpType.HOTP, decoded.entries[1].type)
    }

    @Test
    fun invalidEntriesAreSkippedAndCounted() {
        val json = """
            {"format":"com.example.authenticator.backup","version":1,"exportedAt":1,
             "categories":[{"id":"not-a-uuid","name":"x","color":"#000000"}],
             "accounts":[
               {"id":"${UUID.randomUUID()}","issuer":"Good","accountName":"a","secret":"JBSWY3DPEHPK3PXP","type":"TOTP"},
               {"id":"${UUID.randomUUID()}","issuer":"BadSecret","secret":"!!!","type":"TOTP"},
               {"id":"${UUID.randomUUID()}","issuer":"BadDigits","secret":"JBSWY3DPEHPK3PXP","type":"TOTP","digits":7},
               {"id":"${UUID.randomUUID()}","issuer":"BadAlg","secret":"JBSWY3DPEHPK3PXP","type":"TOTP","algorithm":"MD5"},
               {"id":"${UUID.randomUUID()}","issuer":"BadType","secret":"JBSWY3DPEHPK3PXP","type":"STEAM"},
               {"id":"nope","issuer":"BadId","secret":"JBSWY3DPEHPK3PXP","type":"TOTP"},
               {"id":"${UUID.randomUUID()}","issuer":"NegCounter","secret":"JBSWY3DPEHPK3PXP","type":"HOTP","counter":-5},
               {"id":"${UUID.randomUUID()}","issuer":"","accountName":"","secret":"JBSWY3DPEHPK3PXP","type":"TOTP"},
               {"id":"${UUID.randomUUID()}","issuer":"Unknown category","secret":"JBSWY3DPEHPK3PXP","type":"TOTP","categoryId":"${UUID.randomUUID()}","color":"red","icon":"rocket"}
             ]}
        """.trimIndent()
        val decoded = BackupCodec.decode(json.toByteArray())
        assertEquals(listOf("Good", "Unknown category"), decoded.entries.map { it.issuer })
        assertEquals(7, decoded.invalidEntries)
        assertEquals(0, decoded.categories.size)
        val sanitized = decoded.entries[1]
        assertNull(sanitized.categoryId)
        assertEquals("letter", sanitized.icon)
        assertEquals(7, sanitized.color.length)
    }

    @Test
    fun duplicateIdsInsideOneBackupAreRejected() {
        val e = entry()
        val decoded = BackupCodec.decode(BackupCodec.encode(emptyList(), listOf(e, e), 1))
        assertEquals(1, decoded.entries.size)
        assertEquals(1, decoded.invalidEntries)
    }

    @Test
    fun foreignOrMalformedPayloadsAreRejected() {
        assertEquals(
            BackupException.Reason.INVALID_CONTENT,
            assertThrows(BackupException::class.java) { BackupCodec.decode("not json".toByteArray()) }.reason,
        )
        assertEquals(
            BackupException.Reason.INVALID_CONTENT,
            assertThrows(BackupException::class.java) {
                BackupCodec.decode("""{"format":"other.app","version":1,"exportedAt":0}""".toByteArray())
            }.reason,
        )
        assertEquals(
            BackupException.Reason.UNSUPPORTED_VERSION,
            assertThrows(BackupException::class.java) {
                BackupCodec.decode("""{"format":"com.example.authenticator.backup","version":3,"exportedAt":0}""".toByteArray())
            }.reason,
        )
    }

    @Test
    fun version1BackupsStillRestore() {
        val v1 = """{"format":"com.example.authenticator.backup","version":1,"exportedAt":7,"accounts":[
            {"id":"${UUID.randomUUID()}","issuer":"Old","secret":"JBSWY3DPEHPK3PXP","type":"TOTP"}]}"""
        val decoded = BackupCodec.decode(v1.toByteArray())
        assertEquals("Old", decoded.entries.single().issuer)
        assertEquals(0, decoded.items.size)
    }

    @Test
    fun vaultItemsRoundTripAndAreValidated() {
        val login = com.example.authenticator.domain.model.VaultItemEntry(
            id = UUID.randomUUID(),
            type = com.example.authenticator.domain.model.VaultItemType.LOGIN,
            title = "GitHub Login",
            serviceIcon = "brand:github",
            fields = com.example.authenticator.domain.model.VaultItemFields(username = "octo", password = "p@ss, \"word\"", url = "https://github.com"),
            isFavorite = true,
            createdAt = 1,
            updatedAt = 2,
        )
        val decoded = BackupCodec.decode(BackupCodec.encode(emptyList(), emptyList(), 1, listOf(login)))
        assertEquals(login, decoded.items.single())

        val bad = """{"format":"com.example.authenticator.backup","version":2,"exportedAt":1,"items":[
            {"id":"nope","type":"LOGIN","title":"x"},
            {"id":"${UUID.randomUUID()}","type":"WALLET","title":"x"},
            {"id":"${UUID.randomUUID()}","type":"NOTE","title":"   "},
            {"id":"${UUID.randomUUID()}","type":"NOTE","title":"Keep","fields":{"notes":"hello"}}]}"""
        val result = BackupCodec.decode(bad.toByteArray())
        assertEquals(listOf("Keep"), result.items.map { it.title })
        assertEquals(3, result.invalidEntries)
    }

    @Test
    fun brandIconsSurviveARoundTrip() {
        val e = entry().let {
            BackupEntry(
                it.id, it.issuer, it.accountName, it.secret, it.type, it.algorithm, it.digits, it.period, it.counter,
                it.categoryId, it.color, "brand:github", it.isFavorite, it.sortOrder, it.createdAt, it.updatedAt,
            )
        }
        assertEquals("brand:github", BackupCodec.decode(BackupCodec.encode(emptyList(), listOf(e), 1)).entries.single().icon)
    }
}
