package com.example.authenticator.core.security

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.authenticator.core.utils.Clock
import com.example.authenticator.di.ApplicationScope
import com.example.authenticator.di.IoDispatcher
import com.example.authenticator.domain.model.LockTimeout
import com.example.authenticator.domain.repository.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Pure auto-lock decision logic, driven by a monotonic clock so that changing the
 * wall-clock time cannot extend or shorten the timeout.
 */
class AutoLockPolicy(private val elapsedRealtime: () -> Long) {
    private var backgroundedAt: Long? = null
    private var externalFlowActive = false

    /** Marks the start of an expected trip to another activity (file picker, permission dialog...). */
    fun beginExternalFlow() {
        externalFlowActive = true
    }

    /** The external flow returned without the app being stopped (e.g. an in-window biometric dialog). */
    fun endExternalFlow() {
        externalFlowActive = false
    }

    val isExternalFlowActive: Boolean get() = externalFlowActive

    fun onBackground() {
        backgroundedAt = elapsedRealtime()
    }

    /** Whether the vault must lock the moment the app leaves the foreground. */
    fun lockImmediatelyOnBackground(timeoutMillis: Long): Boolean =
        timeoutMillis <= 0L && !externalFlowActive

    /** Effective timeout; external flows get a short grace period so a file picker does not lock the app. */
    fun effectiveTimeout(timeoutMillis: Long): Long =
        if (externalFlowActive) maxOf(timeoutMillis, EXTERNAL_FLOW_GRACE_MILLIS) else timeoutMillis

    /** Decides on return to the foreground and resets the background bookkeeping. */
    fun shouldLockOnForeground(timeoutMillis: Long): Boolean {
        val since = backgroundedAt
        val timeout = effectiveTimeout(timeoutMillis)
        backgroundedAt = null
        externalFlowActive = false
        if (since == null) return false
        return elapsedRealtime() - since >= timeout
    }

    companion object {
        const val EXTERNAL_FLOW_GRACE_MILLIS = 2 * 60_000L
    }
}

/**
 * Process-wide app lock controller.
 *
 * * Conceals codes as soon as the activity pauses.
 * * App lock enabled (auth-bound vault): locks after the configured timeout in the
 *   background, or immediately when the timeout is "Immediately".
 * * App lock disabled: wipes the vault key in the background and unwraps it silently
 *   on return, so decrypted key material is not kept while the app is not in use.
 */
@Singleton
class AppLockManager @Inject constructor(
    private val vault: VaultManager,
    settingsRepository: SettingsRepository,
    private val clock: Clock,
    @ApplicationScope private val scope: CoroutineScope,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : DefaultLifecycleObserver {

    private val policy = AutoLockPolicy(clock::elapsedRealtime)
    private val _concealed = MutableStateFlow(false)

    /** True while the activity is not in the foreground; UI must hide OTP codes. */
    val concealed: StateFlow<Boolean> = _concealed.asStateFlow()

    @Volatile
    private var timeoutMillis: Long = LockTimeout.DEFAULT.millis
    private var scheduledLock: Job? = null

    init {
        scope.launch {
            settingsRepository.settings.collect { timeoutMillis = it.lockTimeout.millis }
        }
    }

    fun onActivityPaused() {
        _concealed.value = true
    }

    fun onActivityResumed() {
        // Process ON_START (which evaluates the timeout) always runs before onResume,
        // so the external-flow flag can be cleared here safely.
        policy.endExternalFlow()
        _concealed.value = false
    }

    /** Call right before launching a system picker, permission dialog or BiometricPrompt. */
    fun beginExternalFlow() = policy.beginExternalFlow()

    fun endExternalFlow() = policy.endExternalFlow()

    /** Locks now (manual lock button, or after a reset). */
    fun lockNow() {
        scheduledLock?.cancel()
        vault.lock()
    }

    override fun onStop(owner: LifecycleOwner) {
        _concealed.value = true
        policy.onBackground()
        if (vault.isAuthBound) {
            if (policy.lockImmediatelyOnBackground(timeoutMillis)) {
                vault.lock()
            } else {
                val delayMillis = policy.effectiveTimeout(timeoutMillis)
                scheduledLock?.cancel()
                scheduledLock = scope.launch {
                    delay(delayMillis)
                    vault.lock()
                }
            }
        } else if (!policy.isExternalFlowActive) {
            vault.lock()
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        scheduledLock?.cancel()
        scheduledLock = null
        val lockRequired = policy.shouldLockOnForeground(timeoutMillis)
        if (vault.isAuthBound) {
            if (lockRequired) vault.lock()
        } else {
            val state = vault.state.value
            if (state is VaultState.Locked && !state.requiresAuthentication) {
                scope.launch(ioDispatcher) { vault.unlock() }
            }
        }
    }
}
