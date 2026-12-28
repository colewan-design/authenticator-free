package com.example.authenticator

import android.app.Application
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.authenticator.core.security.AppLockManager
import com.example.authenticator.data.backup.AutoBackupManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class AuthenticatorApp : Application() {

    @Inject
    lateinit var appLockManager: AppLockManager

    @Inject
    lateinit var autoBackupManager: AutoBackupManager

    override fun onCreate() {
        super.onCreate()
        ProcessLifecycleOwner.get().lifecycle.addObserver(appLockManager)
        autoBackupManager.start()
    }
}
