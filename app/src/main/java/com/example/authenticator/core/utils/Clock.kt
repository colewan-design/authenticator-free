package com.example.authenticator.core.utils

import android.os.SystemClock
import javax.inject.Inject
import javax.inject.Singleton

/** Time source abstraction so OTP and lock logic can be tested deterministically. */
interface Clock {
    /** Wall-clock Unix time in milliseconds (used for TOTP). */
    fun nowMillis(): Long

    /** Monotonic time since boot, including deep sleep (used for lock timeouts). */
    fun elapsedRealtime(): Long
}

@Singleton
class SystemClockImpl @Inject constructor() : Clock {
    override fun nowMillis(): Long = System.currentTimeMillis()
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
}
