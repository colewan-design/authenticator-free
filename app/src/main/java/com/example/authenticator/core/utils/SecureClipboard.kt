package com.example.authenticator.core.utils

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import com.example.authenticator.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Copies OTP codes to the clipboard as sensitive content and clears them again.
 *
 * * Marks the clip with `EXTRA_IS_SENSITIVE`, which hides the preview on Android 13+
 *   and asks keyboards not to store it.
 * * Clears the clipboard after [CLEAR_AFTER_MILLIS] unless something else was copied
 *   in the meantime.
 */
@Singleton
class SecureClipboard @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val clipboard: ClipboardManager? = context.getSystemService(ClipboardManager::class.java)
    private var clearJob: Job? = null

    private val lock = Any()
    private var ourClipActive = false
    private var pendingOwnChanges = 0
    private var copiedText: String? = null

    private val changeListener = ClipboardManager.OnPrimaryClipChangedListener {
        synchronized(lock) {
            // The listener is also notified, asynchronously, about our own copy.
            if (pendingOwnChanges > 0) {
                pendingOwnChanges--
            } else {
                ourClipActive = false
                copiedText = null
            }
        }
    }

    init {
        clipboard?.addPrimaryClipChangedListener(changeListener)
    }

    /** Returns true when the platform shows its own copy confirmation (Android 13+). */
    val systemShowsConfirmation: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun copySensitive(label: String, text: String) {
        val manager = clipboard ?: return
        val clip = ClipData.newPlainText(label, text)
        clip.description.extras = PersistableBundle().apply {
            putBoolean(EXTRA_IS_SENSITIVE, true)
        }
        synchronized(lock) {
            pendingOwnChanges++
            ourClipActive = true
            copiedText = text
        }
        manager.setPrimaryClip(clip)
        clearJob?.cancel()
        clearJob = scope.launch {
            delay(CLEAR_AFTER_MILLIS)
            clearIfStillOurs(manager)
        }
    }

    private fun clearIfStillOurs(manager: ClipboardManager) {
        val expected = synchronized(lock) { if (ourClipActive) copiedText else null } ?: return
        try {
            // Android 10+ hides the clipboard from apps in the background (null). When the
            // content is readable, only clear it if it is still the code we copied.
            val current = manager.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
            if (current != null && current != expected) return
            synchronized(lock) { pendingOwnChanges++ }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                manager.clearPrimaryClip()
            } else {
                manager.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        } catch (_: SecurityException) {
            // Some OEM builds restrict background clipboard access; nothing else to do.
        } finally {
            synchronized(lock) {
                ourClipActive = false
                copiedText = null
            }
        }
    }

    companion object {
        const val CLEAR_AFTER_MILLIS = 30_000L

        /** `ClipDescription.EXTRA_IS_SENSITIVE` (API 33); the key is honoured as a hint on older releases. */
        private val EXTRA_IS_SENSITIVE: String =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ClipDescription.EXTRA_IS_SENSITIVE
            } else {
                "android.content.extra.IS_SENSITIVE"
            }
    }
}
