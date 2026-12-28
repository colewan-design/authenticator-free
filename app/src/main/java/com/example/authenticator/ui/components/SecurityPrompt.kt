package com.example.authenticator.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import com.example.authenticator.core.security.AppBiometricManager
import com.example.authenticator.core.security.AppLockManager
import com.example.authenticator.core.security.AuthOutcome
import com.example.authenticator.core.utils.SecureWindowController
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SecurityEntryPoint {
    fun biometricManager(): AppBiometricManager
    fun appLockManager(): AppLockManager
    fun secureWindowController(): SecureWindowController
}

/** Shows Android's own authentication UI (biometrics with device-credential fallback). */
class SecurityPrompt internal constructor(
    private val activity: FragmentActivity?,
    private val biometric: AppBiometricManager,
    private val lockManager: AppLockManager,
) {
    val isDeviceSecure: Boolean get() = biometric.isDeviceSecure()

    fun authenticate(title: String, subtitle: String? = null, onResult: (AuthOutcome) -> Unit) {
        val host = activity
        if (host == null) {
            onResult(AuthOutcome.Error("Authentication is not available."))
            return
        }
        // The device-credential screen may briefly stop the activity; do not treat it as leaving the app.
        lockManager.beginExternalFlow()
        biometric.authenticate(host, title, subtitle) { outcome ->
            lockManager.endExternalFlow()
            onResult(outcome)
        }
    }

    /** Marks the start of a trip to a system picker so it does not trigger the auto-lock. */
    fun beginExternalFlow() = lockManager.beginExternalFlow()
}

@Composable
fun rememberSecurityPrompt(): SecurityPrompt {
    val context = LocalContext.current
    return remember(context) {
        val entryPoint = EntryPointAccessors.fromApplication(context.applicationContext, SecurityEntryPoint::class.java)
        SecurityPrompt(
            activity = context.findActivity() as? FragmentActivity,
            biometric = entryPoint.biometricManager(),
            lockManager = entryPoint.appLockManager(),
        )
    }
}

/** Forces FLAG_SECURE while the calling composable is on screen. */
@Composable
fun SecureWindowEffect() {
    val context = LocalContext.current
    DisposableEffect(context) {
        val controller = EntryPointAccessors
            .fromApplication(context.applicationContext, SecurityEntryPoint::class.java)
            .secureWindowController()
        controller.acquire()
        onDispose { controller.release() }
    }
}
