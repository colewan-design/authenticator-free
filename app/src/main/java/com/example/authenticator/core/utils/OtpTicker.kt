package com.example.authenticator.core.utils

import com.example.authenticator.di.ApplicationScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The single shared timer behind every countdown in the app.
 *
 * Emits the current wall-clock time immediately on subscription and then just after
 * every whole-second boundary, so a TOTP code changes within a few milliseconds of
 * its period boundary. Time is re-read on every tick instead of being accumulated,
 * so device clock changes are picked up on the next tick; [notifyClockChanged]
 * forces an immediate tick.
 *
 * The flow is shared with `WhileSubscribed(0)`: it stops as soon as the UI stops
 * collecting (app in background) and restarts with a fresh value on resume.
 */
@Singleton
class OtpTicker @Inject constructor(
    private val clock: Clock,
    @ApplicationScope scope: CoroutineScope,
) {
    private val clockChanged = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    val ticks: Flow<Long> = channelFlow {
        launch { clockChanged.collect { send(clock.nowMillis()) } }
        while (isActive) {
            val now = clock.nowMillis()
            send(now)
            delay(millisUntilNextSecond(now) + BOUNDARY_SLACK_MILLIS)
        }
    }.shareIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 0, replayExpirationMillis = 0),
        replay = 1,
    )

    fun notifyClockChanged() {
        clockChanged.tryEmit(Unit)
    }

    companion object {
        /** Small offset so the tick lands just after the boundary rather than just before. */
        private const val BOUNDARY_SLACK_MILLIS = 5L

        fun millisUntilNextSecond(nowMillis: Long): Long = 1000L - Math.floorMod(nowMillis, 1000L)
    }
}
