package com.example.authenticator.domain.usecase

import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.domain.model.Account
import com.example.authenticator.domain.repository.AccountRepository
import com.example.authenticator.domain.repository.SecretProtector
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject

/** Minimal view of an account for duplicate checks. [secret] is plaintext and must be wiped by the owner. */
class DuplicateCandidate(
    val id: UUID?,
    val issuer: String,
    val accountName: String,
    val type: OtpType,
    val secret: ByteArray,
)

/**
 * Two entries are duplicates when they have the same id, the same OTP type and
 * secret, or the same issuer and account name (case-insensitive, trimmed). The last
 * rule catches re-enrolled accounts whose secret changed.
 */
object DuplicateDetector {
    fun findDuplicate(candidate: DuplicateCandidate, existing: List<DuplicateCandidate>): UUID? {
        val label = labelKey(candidate)
        for (other in existing) {
            val otherId = other.id ?: continue
            if (candidate.id != null && candidate.id == otherId) return otherId
            if (candidate.type == other.type && MessageDigest.isEqual(candidate.secret, other.secret)) return otherId
            if (label == labelKey(other)) return otherId
        }
        return null
    }

    private fun labelKey(candidate: DuplicateCandidate): String =
        candidate.issuer.trim().lowercase() + "\u0000" + candidate.accountName.trim().lowercase()
}

/** Checks a new account against stored ones, decrypting stored secrets only for the comparison. */
class FindDuplicateUseCase @Inject constructor(
    private val repository: AccountRepository,
    private val protector: SecretProtector,
) {
    suspend operator fun invoke(issuer: String, accountName: String, type: OtpType, secret: ByteArray): Account? {
        val accounts = repository.getAccounts()
        val existing = decryptAll(accounts)
        try {
            val id = DuplicateDetector.findDuplicate(
                DuplicateCandidate(null, issuer, accountName, type, secret),
                existing,
            ) ?: return null
            return accounts.firstOrNull { it.id == id }
        } finally {
            existing.forEach { it.secret.fill(0) }
        }
    }

    /** Accounts whose secret cannot be decrypted are compared by label only. */
    fun decryptAll(accounts: List<Account>): List<DuplicateCandidate> = accounts.map { account ->
        val secret = runCatching { protector.decrypt(account.id, account.secret) }.getOrElse { ByteArray(0) }
        DuplicateCandidate(account.id, account.issuer, account.accountName, account.type, secret)
    }
}
