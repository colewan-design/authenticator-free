package com.example.authenticator.features.scanner

import androidx.lifecycle.ViewModel
import com.example.authenticator.core.security.AppLockManager
import com.example.authenticator.features.account.PendingAccountHolder
import com.example.authenticator.features.account.SetupCodeParser
import com.example.authenticator.features.account.SetupCodeResult
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ScannerUiState(
    val message: String? = null,
    val completed: Boolean = false,
    val torchOn: Boolean = false,
)

@HiltViewModel
class ScannerViewModel @Inject constructor(
    private val pendingAccount: PendingAccountHolder,
    private val appLockManager: AppLockManager,
) : ViewModel() {

    private val handled = AtomicBoolean(false)
    private val _state = MutableStateFlow(ScannerUiState())
    val state: StateFlow<ScannerUiState> = _state.asStateFlow()

    /** Hash of the last rejected payload, so the same bad code is reported once. Never the payload itself. */
    private var lastRejectedHash: Int? = null

    /** Called for every decoded frame; only the first valid code is processed. */
    fun onPayload(raw: String) {
        if (handled.get()) return
        when (val result = SetupCodeParser.parse(raw)) {
            is SetupCodeResult.Accounts -> {
                if (handled.compareAndSet(false, true)) {
                    pendingAccount.setImport(result.import)
                    _state.update { it.copy(completed = true, message = null) }
                } else {
                    result.import.wipe()
                }
            }
            is SetupCodeResult.Error -> {
                val hash = raw.hashCode()
                if (hash != lastRejectedHash) {
                    lastRejectedHash = hash
                    _state.update { it.copy(message = result.message) }
                }
            }
        }
    }

    fun onTorchChanged(on: Boolean) = _state.update { it.copy(torchOn = on) }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    fun beginExternalFlow() = appLockManager.beginExternalFlow()
}
