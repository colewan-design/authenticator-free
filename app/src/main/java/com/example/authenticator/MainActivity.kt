package com.example.authenticator

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.authenticator.core.security.AppLockManager
import com.example.authenticator.core.utils.OtpTicker
import com.example.authenticator.navigation.AuthenticatorRoot
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

/**
 * Single activity. Extends [FragmentActivity] because BiometricPrompt requires it.
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var appLockManager: AppLockManager

    @Inject
    lateinit var ticker: OtpTicker

    private val viewModel: MainViewModel by viewModels()

    private val timeChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            ticker.notifyClockChanged()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Secure by default before the first frame; relaxed only if the user disables it.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.windowSecure.collect(::applyWindowSecurity)
            }
        }

        setContent {
            AuthenticatorRoot(viewModel = viewModel)
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        ContextCompat.registerReceiver(this, timeChangeReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        ticker.notifyClockChanged()
    }

    override fun onStop() {
        unregisterReceiver(timeChangeReceiver)
        super.onStop()
    }

    override fun onPause() {
        // Hide codes immediately; FLAG_SECURE keeps them out of the recents thumbnail.
        appLockManager.onActivityPaused()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        appLockManager.onActivityResumed()
    }

    private fun applyWindowSecurity(secure: Boolean) {
        if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!secure)
        }
    }
}
