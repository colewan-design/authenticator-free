package com.example.authenticator.features.account

import com.example.authenticator.core.crypto.OtpAuthData
import com.example.authenticator.core.security.SessionSensitiveCache
import javax.inject.Inject
import javax.inject.Singleton

/** Accounts read from one QR code: a single `otpauth://` code or a Google Authenticator export batch. */
class PendingImport(
    val accounts: List<OtpAuthData>,
    val skipped: Int = 0,
    val batchIndex: Int = 0,
    val batchSize: Int = 1,
    val fromGoogleAuthenticator: Boolean = false,
) {
    fun wipe() = accounts.forEach { it.wipe() }
}

/**
 * Holds scanned or imported accounts between the scanner and the confirmation screen.
 * Secrets are deliberately not passed through navigation arguments or saved instance
 * state, which the system may persist outside the app process.
 *
 * Secrets are wiped on [clear], when replaced, and whenever the vault locks.
 */
@Singleton
class PendingAccountHolder @Inject constructor() : SessionSensitiveCache {
    private var pending: PendingImport? = null

    @Synchronized
    fun set(data: OtpAuthData) = setImport(PendingImport(listOf(data)))

    @Synchronized
    fun setImport(import: PendingImport) {
        pending?.wipe()
        pending = import
    }

    /** The first pending account (single-account flow). */
    @Synchronized
    fun peek(): OtpAuthData? = pending?.accounts?.firstOrNull()

    @Synchronized
    fun peekImport(): PendingImport? = pending

    @Synchronized
    fun clear() {
        pending?.wipe()
        pending = null
    }

    override fun clearSensitiveData() = clear()
}
