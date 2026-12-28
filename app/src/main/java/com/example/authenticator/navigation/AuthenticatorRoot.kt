package com.example.authenticator.navigation

import android.app.Activity
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.navigation.compose.rememberNavController
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.authenticator.AppGate
import com.example.authenticator.MainViewModel
import com.example.authenticator.domain.model.ThemeMode
import com.example.authenticator.features.lockscreen.LockScreen
import com.example.authenticator.features.lockscreen.RecoveryScreen
import com.example.authenticator.features.onboarding.OnboardingScreen
import com.example.authenticator.ui.components.PrivacyCover
import com.example.authenticator.ui.theme.AuthenticatorTheme

/**
 * Root of the UI. The navigation graph — and therefore every code — is composed only
 * while the vault is unlocked. While the app is paused a cover is drawn on top.
 */
@Composable
fun AuthenticatorRoot(viewModel: MainViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val gate by viewModel.gate.collectAsStateWithLifecycle()
    val concealed by viewModel.concealed.collectAsStateWithLifecycle()
    val resetting by viewModel.resetting.collectAsStateWithLifecycle()

    // Hoisted so the back stack (and its ViewModels, which wipe their own secrets on lock)
    // survives the lock screen: after unlocking, the user returns to the same screen.
    // A new controller is created after a reset/onboarding.
    val navController = key(settings?.onboardingCompleted) { rememberNavController() }

    val themeMode = settings?.themeMode ?: ThemeMode.SYSTEM
    AuthenticatorTheme(themeMode = themeMode, dynamicColor = settings?.dynamicColor ?: false) {
        SystemBarAppearance(themeMode)
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                Crossfade(targetState = gate, label = "gate") { current ->
                    when (current) {
                        AppGate.Loading -> PrivacyCover()
                        AppGate.Locked -> LockScreen()
                        is AppGate.Recovery -> RecoveryScreen(
                            reason = current.reason,
                            resetting = resetting,
                            onRetry = viewModel::retryVault,
                            onErase = viewModel::eraseAndStartOver,
                        )
                        AppGate.Onboarding -> OnboardingScreen()
                        AppGate.Ready -> AppNavHost(navController = navController)
                    }
                }
                if (concealed && (gate == AppGate.Ready || gate == AppGate.Onboarding)) {
                    PrivacyCover()
                }
            }
        }
    }
}

@Composable
private fun SystemBarAppearance(themeMode: ThemeMode) {
    val view = LocalView.current
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
}
