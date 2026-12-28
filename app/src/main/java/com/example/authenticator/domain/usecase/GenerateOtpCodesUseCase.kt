package com.example.authenticator.domain.usecase

import com.example.authenticator.core.crypto.HotpGenerator
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.core.crypto.TotpGenerator
import com.example.authenticator.core.security.SessionSensitiveCache
import com.example.authenticator.core.security.VaultException
import com.example.authenticator.domain.model.Account
import com.example.authenticator.domain.repository.SecretProtector
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Display state for one account at one instant. */
data class OtpCodeState(
    /** The code, or null when it cannot be computed (vault locked or data damaged). */
    val code: String?,
    val secondsRemaining: Int,
    /** Remaining fraction of the TOTP period in `0..1` (1 for HOTP). */
    val progress: Float,
    /** True during the last [WARNING_SECONDS] of a TOTP period. */
    val isExpiring: Boolean,
    val unavailable: Boolean = false,
) {
    companion object {
        const val WARNING_SECONDS = 5
    }
}

/**
 * In-memory cache of generated codes keyed by account and time step, so each secret is
 * decrypted once per period instead of once per second. Never persisted; wiped when
 * the vault locks.
 */
@Singleton
class OtpCodeCache @Inject constructor() : SessionSensitiveCache {
    private data class Entry(val key: String, val code: String)

    private val entries = HashMap<UUID, Entry>()

    @Synchronized
    fun get(id: UUID, key: String): String? = entries[id]?.takeIf { it.key == key }?.code

    @Synchronized
    fun put(id: UUID, key: String, code: String) {
        entries[id] = Entry(key, code)
    }

    @Synchronized
    fun retainOnly(ids: Set<UUID>) {
        entries.keys.retainAll(ids)
    }

    @Synchronized
    override fun clearSensitiveData() = entries.clear()
}

/**
 * Computes the codes for a list of accounts at [nowMillis]. Each secret is decrypted
 * only when its time step (or HOTP counter) changes, used once and zero-filled.
 * Calling this never changes an HOTP counter.
 */
class GenerateOtpCodesUseCase @Inject constructor(
    private val protector: SecretProtector,
    private val cache: OtpCodeCache,
) {
    operator fun invoke(accounts: List<Account>, nowMillis: Long): Map<UUID, OtpCodeState> {
        val result = HashMap<UUID, OtpCodeState>(accounts.size)
        for (account in accounts) {
            result[account.id] = stateFor(account, nowMillis)
        }
        cache.retainOnly(result.keys)
        return result
    }

    fun stateFor(account: Account, nowMillis: Long): OtpCodeState {
        val timing = timing(account, nowMillis)
        val movingFactor = when (account.type) {
            OtpType.TOTP -> TotpGenerator.timeStep(Math.floorDiv(nowMillis, 1000L), account.period)
            OtpType.HOTP -> account.counter
        }
        val key = cacheKey(account, movingFactor)
        val cached = cache.get(account.id, key)
        if (cached != null) return timing.copy(code = cached)

        val secret = try {
            protector.decrypt(account.id, account.secret)
        } catch (e: VaultException.Corrupted) {
            return timing.copy(code = null, unavailable = true)
        } catch (e: VaultException) {
            return timing.copy(code = null)
        }
        val code = try {
            HotpGenerator.generate(secret, movingFactor, account.digits, account.algorithm)
        } finally {
            secret.fill(0)
        }
        cache.put(account.id, key, code)
        return timing.copy(code = code)
    }

    private fun timing(account: Account, nowMillis: Long): OtpCodeState = when (account.type) {
        OtpType.TOTP -> {
            val remainingMillis = TotpGenerator.millisRemaining(nowMillis, account.period)
            val seconds = TotpGenerator.secondsRemaining(nowMillis, account.period)
            OtpCodeState(
                code = null,
                secondsRemaining = seconds,
                progress = (remainingMillis.toFloat() / (account.period * 1000f)).coerceIn(0f, 1f),
                isExpiring = seconds <= OtpCodeState.WARNING_SECONDS,
            )
        }
        OtpType.HOTP -> OtpCodeState(code = null, secondsRemaining = 0, progress = 1f, isExpiring = false)
    }

    private fun cacheKey(account: Account, movingFactor: Long): String =
        "${account.type}|${account.algorithm}|${account.digits}|${account.period}|$movingFactor|" +
            "${account.secret.hashCode()}|${account.updatedAt}"
}
