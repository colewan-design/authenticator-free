package com.example.authenticator.core.security

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import androidx.biometric.BiometricManager as AndroidXBiometricManager

enum class AuthCapability {
    /** Strong biometrics enrolled, device credential available as fallback. */
    BIOMETRIC_AND_CREDENTIAL,

    /** No usable biometrics, but a PIN, pattern or password is set. */
    CREDENTIAL_ONLY,

    /** No secure lock screen — the app lock cannot be enabled. */
    NOT_AVAILABLE,
}

sealed interface AuthOutcome {
    data object Success : AuthOutcome
    data object Cancelled : AuthOutcome
    data class Error(val message: String) : AuthOutcome
}

/**
 * Thin wrapper around AndroidX BiometricPrompt. Uses Android's own authentication
 * (biometrics with device-credential fallback); the app never stores a PIN.
 */
@Singleton
class AppBiometricManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /**
     * API 30+: strong biometrics or device credential, matching the Keystore key's
     * `AUTH_BIOMETRIC_STRONG | AUTH_DEVICE_CREDENTIAL`. API 26–29 do not support that
     * combination in BiometricPrompt; weak biometrics or credential are requested and
     * the Keystore still enforces that a valid auth token exists.
     */
    val allowedAuthenticators: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        } else {
            BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        }

    fun isDeviceSecure(): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    fun capability(): AuthCapability {
        if (!isDeviceSecure()) return AuthCapability.NOT_AVAILABLE
        val biometric = AndroidXBiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG)
        return if (biometric == AndroidXBiometricManager.BIOMETRIC_SUCCESS) {
            AuthCapability.BIOMETRIC_AND_CREDENTIAL
        } else {
            AuthCapability.CREDENTIAL_ONLY
        }
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String? = null,
        onResult: (AuthOutcome) -> Unit,
    ) {
        if (!isDeviceSecure()) {
            onResult(AuthOutcome.Error("Set up a screen lock (PIN, pattern or password) on this device first."))
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onResult(AuthOutcome.Success)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    onResult(if (cancelled) AuthOutcome.Cancelled else AuthOutcome.Error(errString.toString()))
                }

                // onAuthenticationFailed: a single rejected attempt; the prompt stays open.
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .apply { if (subtitle != null) setSubtitle(subtitle) }
            .setAllowedAuthenticators(allowedAuthenticators)
            .setConfirmationRequired(false)
            .build()
        prompt.authenticate(info)
    }
}
