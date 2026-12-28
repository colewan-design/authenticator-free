package com.example.authenticator.features.onboarding

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.authenticator.R
import com.example.authenticator.core.security.AppBiometricManager
import com.example.authenticator.core.security.AuthCapability
import com.example.authenticator.core.security.AuthOutcome
import com.example.authenticator.domain.repository.SettingsRepository
import com.example.authenticator.features.settings.AppLockController
import com.example.authenticator.ui.components.PillButton
import com.example.authenticator.ui.components.rememberSecurityPrompt
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val appLock: AppLockController,
    private val biometric: AppBiometricManager,
) : ViewModel() {
    private val _capability = MutableStateFlow(biometric.capability())
    val capability: StateFlow<AuthCapability> = _capability.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun refreshCapability() {
        _capability.value = biometric.capability()
    }

    fun prepareLock(onReady: () -> Unit) {
        viewModelScope.launch {
            val error = appLock.prepareEnable()
            _message.value = error
            if (error == null) onReady()
        }
    }

    fun completeLock(then: () -> Unit) {
        viewModelScope.launch {
            val error = appLock.completeEnable()
            _message.value = error
            if (error == null) then()
        }
    }

    fun cancelLock() {
        viewModelScope.launch { appLock.cancelEnable() }
    }

    fun finish() {
        viewModelScope.launch { settingsRepository.setOnboardingCompleted(true) }
    }
}

private data class Page(@param:DrawableRes val image: Int, val title: String, val body: String)

private val pages = listOf(
    Page(R.drawable.onboard_secure, "Secure Your Account", "Secure all your accounts by 2FA Authenticator"),
    Page(R.drawable.onboard_passwords, "Protect Your Passwords", "Keep logins, cards and notes encrypted on this device"),
    Page(R.drawable.onboard_backup, "Sync & Backup", "Back up everything with your own password — no account needed"),
)

/** Onboarding from the reference: three illustrated pages, then the app-lock prompt. */
@Composable
fun OnboardingScreen(viewModel: OnboardingViewModel = hiltViewModel()) {
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val prompt = rememberSecurityPrompt()
    val capability by viewModel.capability.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var showLockPrompt by remember { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        viewModel.refreshCapability()
        onPauseOrDispose { }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Color.White) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { index ->
                val page = pages[index]
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        painter = painterResource(page.image),
                        contentDescription = null,
                        modifier = Modifier.size(width = 280.dp, height = 234.dp),
                    )
                    Spacer(Modifier.height(36.dp))
                    Text(page.title, style = MaterialTheme.typography.headlineSmall, color = Color(0xFF0B1630), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text(page.body, style = MaterialTheme.typography.bodyMedium, color = Color(0xFF3A4660), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(20.dp))
                    PageIndicator(count = pages.size, current = pagerState.currentPage)
                }
            }
            PillButton(
                text = "Next",
                onClick = {
                    if (pagerState.currentPage < pages.lastIndex) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    } else {
                        showLockPrompt = true
                    }
                },
                modifier = Modifier.width(220.dp),
                testTag = "onboardingNext",
            )
            Spacer(Modifier.height(32.dp))
        }
    }

    if (showLockPrompt) {
        LockPromptDialog(
            available = capability != AuthCapability.NOT_AVAILABLE,
            message = message,
            onSkip = {
                showLockPrompt = false
                viewModel.finish()
            },
            onUsePassword = {
                viewModel.prepareLock {
                    prompt.authenticate("Lock Authenticator", "Confirm it's you") { outcome ->
                        if (outcome == AuthOutcome.Success) {
                            viewModel.completeLock {
                                showLockPrompt = false
                                viewModel.finish()
                            }
                        } else {
                            viewModel.cancelLock()
                        }
                    }
                }
            },
        )
    }
}

/** Reference "Lock Authenticator with Password" prompt, backed by Android's screen lock. */
@Composable
private fun LockPromptDialog(available: Boolean, message: String?, onSkip: () -> Unit, onUsePassword: () -> Unit) {
    Dialog(onDismissRequest = {}) {
        Surface(shape = RoundedCornerShape(20.dp), color = Color.White) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Lock Authenticator with Password",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFF0B1630),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (available) {
                        "Use your phone's PIN, pattern, password or fingerprint to open the Authenticator and keep your information safe"
                    } else {
                        "Set a screen lock on this phone to protect the Authenticator. You can turn the lock on later in Settings."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF3A4660),
                    textAlign = TextAlign.Center,
                )
                message?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = onSkip, modifier = Modifier.weight(1f)) {
                        Text("Skip", color = Color(0xFF0B1630))
                    }
                    PillButton(
                        text = "Use Password",
                        onClick = onUsePassword,
                        enabled = available,
                        modifier = Modifier.weight(1.4f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PageIndicator(count: Int, current: Int) {
    Row(
        modifier = Modifier.semantics { contentDescription = "Page ${current + 1} of $count" },
        horizontalArrangement = Arrangement.Center,
    ) {
        repeat(count) { index ->
            val selected = index == current
            val width by animateDpAsState(if (selected) 8.dp else 6.dp, label = "dotWidth")
            val color by animateColorAsState(if (selected) Color(0xFF1268FF) else Color(0xFFC9D6EE), label = "dotColor")
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .size(width)
                    .background(color, CircleShape),
            )
        }
    }
}
