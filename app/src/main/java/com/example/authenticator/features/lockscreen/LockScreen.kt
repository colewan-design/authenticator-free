package com.example.authenticator.features.lockscreen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.authenticator.core.security.AuthOutcome
import com.example.authenticator.core.security.UnlockResult
import com.example.authenticator.core.security.VaultManager
import com.example.authenticator.di.IoDispatcher
import androidx.compose.foundation.layout.size
import com.example.authenticator.ui.components.AppLogo
import com.example.authenticator.ui.components.PillButton
import com.example.authenticator.ui.components.rememberSecurityPrompt
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class LockViewModel @Inject constructor(
    private val vault: VaultManager,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _unlocking = MutableStateFlow(false)
    val unlocking: StateFlow<Boolean> = _unlocking.asStateFlow()

    /** Called after BiometricPrompt succeeded; the Keystore makes the final decision. */
    fun onAuthenticated() {
        _unlocking.value = true
        viewModelScope.launch {
            val result = withContext(io) { vault.unlock() }
            _unlocking.value = false
            _message.value = when (result) {
                UnlockResult.Success -> null
                UnlockResult.AuthenticationRequired ->
                    "Android did not accept that authentication for key access. Try again with your PIN, pattern or password."
                is UnlockResult.Failed -> null // The root switches to the recovery screen.
            }
        }
    }

    fun onAuthError(message: String) {
        _message.value = message
    }
}

@Composable
fun LockScreen(viewModel: LockViewModel = hiltViewModel()) {
    val prompt = rememberSecurityPrompt()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val unlocking by viewModel.unlocking.collectAsStateWithLifecycle()
    var autoPrompted by rememberSaveable { mutableStateOf(false) }

    fun authenticate() {
        prompt.authenticate("Unlock Authenticator", "Confirm it's you to see your codes") { outcome ->
            when (outcome) {
                AuthOutcome.Success -> viewModel.onAuthenticated()
                AuthOutcome.Cancelled -> Unit
                is AuthOutcome.Error -> viewModel.onAuthError(outcome.message)
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!autoPrompted) {
            autoPrompted = true
            authenticate()
        }
    }

    LockContent(message = message, unlocking = unlocking, onUnlock = ::authenticate)
}

/** Stateless lock UI (used by UI tests). */
@Composable
fun LockContent(message: String?, unlocking: Boolean, onUnlock: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppLogo(size = 88.dp)
            Spacer(Modifier.height(24.dp))
            Text("Authenticator is locked", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(
                "Your codes are hidden until you confirm it's you.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (message != null) {
                Spacer(Modifier.height(16.dp))
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("lockMessage"),
                )
            }
            Spacer(Modifier.height(32.dp))
            Icon(
                Icons.Outlined.Fingerprint,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp),
            )
            Spacer(Modifier.height(16.dp))
            PillButton(
                text = "Unlock",
                onClick = onUnlock,
                loading = unlocking,
                modifier = Modifier.fillMaxWidth(0.7f),
                testTag = "unlock",
            )
        }
    }
}
