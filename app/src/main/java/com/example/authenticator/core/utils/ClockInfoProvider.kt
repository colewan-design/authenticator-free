package com.example.authenticator.core.utils

import android.content.Context
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.inject.Inject

data class ClockInfo(
    val localTime: String,
    val utcTime: String,
    val timeZone: String,
    val automaticTime: Boolean?,
    val automaticTimeZone: Boolean?,
)

/**
 * Describes the device clock. The app has no network access, so it cannot compare
 * against an external time source; it reports what the system uses instead.
 */
class ClockInfoProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: Clock,
) {
    fun current(): ClockInfo {
        val now = Instant.ofEpochMilli(clock.nowMillis())
        val zone = ZoneId.systemDefault()
        return ClockInfo(
            localTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(zone).format(now),
            utcTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC).format(now),
            timeZone = zone.id,
            automaticTime = readGlobal(Settings.Global.AUTO_TIME),
            automaticTimeZone = readGlobal(Settings.Global.AUTO_TIME_ZONE),
        )
    }

    private fun readGlobal(name: String): Boolean? = try {
        Settings.Global.getInt(context.contentResolver, name) == 1
    } catch (_: Settings.SettingNotFoundException) {
        null
    }
}
