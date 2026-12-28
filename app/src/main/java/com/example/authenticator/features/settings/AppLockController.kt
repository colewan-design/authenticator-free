package com.example.authenticator.features.settings

import com.example.authenticator.core.security.VaultException
import com.example.authenticator.core.security.VaultManager
import com.example.authenticator.di.IoDispatcher
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Enables and disables the app lock by switching the vault key between a plain and
 * an authentication-bound Keystore wrapping key. Shared by onboarding and settings.
 *
 * Enabling: [prepareEnable] → BiometricPrompt → [completeEnable] (or [cancelEnable]).
 * Disabling: BiometricPrompt → [disable].
 */
class AppLockController @Inject constructor(
    private val vault: VaultManager,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun prepareEnable(): String? = withContext(io) {
        try {
            vault.prepareAuthBinding()
            null
        } catch (e: VaultException) {
            "The app lock could not be set up. Make sure a screen lock is set on this device."
        }
    }

    suspend fun completeEnable(): String? = withContext(io) {
        try {
            vault.completeAuthBinding()
            null
        } catch (e: VaultException.AuthenticationRequired) {
            vault.cancelAuthBinding()
            "Android did not accept that authentication for key access. Try again with your PIN, pattern or password."
        } catch (e: VaultException) {
            vault.cancelAuthBinding()
            "The app lock could not be turned on. Your accounts are unchanged."
        }
    }

    suspend fun cancelEnable() = withContext(io) { vault.cancelAuthBinding() }

    suspend fun disable(): String? = withContext(io) {
        try {
            vault.removeAuthBinding()
            null
        } catch (e: VaultException) {
            "The app lock could not be turned off. Your accounts are unchanged."
        }
    }
}
