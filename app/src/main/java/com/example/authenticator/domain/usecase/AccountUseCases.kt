package com.example.authenticator.domain.usecase

import com.example.authenticator.core.crypto.OtpAuthUriParser
import com.example.authenticator.core.crypto.Base32Decoder
import com.example.authenticator.core.security.VaultManager
import com.example.authenticator.domain.model.Account
import com.example.authenticator.domain.model.AccountSortOrder
import com.example.authenticator.domain.model.NewAccount
import com.example.authenticator.domain.repository.AccountRepository
import com.example.authenticator.domain.repository.BackupRepository
import com.example.authenticator.domain.repository.CategoryRepository
import com.example.authenticator.domain.repository.SecretProtector
import com.example.authenticator.domain.repository.SettingsRepository
import java.util.UUID
import javax.inject.Inject

/** Stores a validated account. The secret inside [NewAccount] is wiped in all cases. */
class AddAccountUseCase @Inject constructor(
    private val repository: AccountRepository,
) {
    suspend operator fun invoke(account: NewAccount): UUID = try {
        repository.addAccount(account)
    } finally {
        account.wipe()
    }
}

/**
 * Advances an HOTP counter. Only ever called from an explicit user action ("next
 * code"), never from composition or timers.
 */
class IncrementHotpCounterUseCase @Inject constructor(
    private val repository: AccountRepository,
) {
    suspend operator fun invoke(id: UUID): Long? = repository.incrementCounter(id)
}

object AccountSorter {
    fun sort(accounts: List<Account>, order: AccountSortOrder): List<Account> = when (order) {
        AccountSortOrder.CUSTOM -> accounts.sortedWith(compareBy<Account> { it.sortOrder }.thenBy { it.createdAt })
        AccountSortOrder.ISSUER -> accounts.sortedWith(
            compareBy<Account, String>(String.CASE_INSENSITIVE_ORDER) { it.displayTitle }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.accountName },
        )
        AccountSortOrder.ACCOUNT_NAME -> accounts.sortedWith(
            compareBy<Account, String>(String.CASE_INSENSITIVE_ORDER) { it.accountName.ifBlank { it.issuer } }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.issuer },
        )
        AccountSortOrder.NEWEST -> accounts.sortedByDescending { it.createdAt }
        AccountSortOrder.OLDEST -> accounts.sortedBy { it.createdAt }
    }

    /** Case-insensitive match on issuer or account name. */
    fun matches(account: Account, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return account.issuer.contains(q, ignoreCase = true) || account.accountName.contains(q, ignoreCase = true)
    }
}

/** A secret prepared for display after the user authenticated. */
class RevealedSecret(val base32: String, val uri: String) {
    override fun toString(): String = "RevealedSecret(<redacted>)"
}

/** Decrypts a secret for display or QR export. Callers must authenticate the user first. */
class RevealSecretUseCase @Inject constructor(
    private val protector: SecretProtector,
) {
    operator fun invoke(account: Account): RevealedSecret {
        val secret = protector.decrypt(account.id, account.secret)
        try {
            val uri = OtpAuthUriParser.build(
                type = account.type,
                issuer = account.issuer,
                accountName = account.accountName,
                secret = secret,
                algorithm = account.algorithm,
                digits = account.digits,
                periodSeconds = account.period,
                counter = account.counter,
            )
            val grouped = Base32Decoder.encode(secret).chunked(4).joinToString(" ")
            return RevealedSecret(grouped, uri)
        } finally {
            secret.fill(0)
        }
    }
}

/** Explicit, user-confirmed erase of every account, category, key and preference. */
class ResetAppUseCase @Inject constructor(
    private val accounts: AccountRepository,
    private val categories: CategoryRepository,
    private val settings: SettingsRepository,
    private val backups: BackupRepository,
    private val vault: VaultManager,
) {
    suspend operator fun invoke() {
        accounts.deleteAll()
        categories.deleteAll()
        backups.clearAutoBackupKey()
        settings.clear()
        vault.reset()
    }
}
