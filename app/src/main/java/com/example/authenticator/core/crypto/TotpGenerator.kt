package com.example.authenticator.core.crypto

/**
 * RFC 6238 time-based one-time password generator built on [HotpGenerator].
 *
 * All time values are 64-bit Unix timestamps, so the generator keeps working after
 * 19 January 2038.
 */
object TotpGenerator {
    /** T0 from RFC 6238 §4.1 — the Unix epoch. */
    private const val T0 = 0L

    /** Time step number `T = floor((unixSeconds - T0) / period)`. */
    fun timeStep(unixTimeSeconds: Long, periodSeconds: Int): Long {
        require(periodSeconds > 0) { "Period must be positive" }
        require(unixTimeSeconds >= 0) { "Time must not be before the Unix epoch" }
        return Math.floorDiv(unixTimeSeconds - T0, periodSeconds.toLong())
    }

    fun generate(
        secret: ByteArray,
        unixTimeSeconds: Long,
        periodSeconds: Int = OtpLimits.DEFAULT_PERIOD_SECONDS,
        digits: Int = OtpLimits.DEFAULT_DIGITS,
        algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    ): String = HotpGenerator.generate(
        secret = secret,
        counter = timeStep(unixTimeSeconds, periodSeconds),
        digits = digits,
        algorithm = algorithm,
    )

    fun generateAtMillis(
        secret: ByteArray,
        unixTimeMillis: Long,
        periodSeconds: Int = OtpLimits.DEFAULT_PERIOD_SECONDS,
        digits: Int = OtpLimits.DEFAULT_DIGITS,
        algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    ): String = generate(secret, Math.floorDiv(unixTimeMillis, 1000L), periodSeconds, digits, algorithm)

    /** Milliseconds until the current code expires, in `1..period*1000`. */
    fun millisRemaining(unixTimeMillis: Long, periodSeconds: Int): Long {
        require(periodSeconds > 0) { "Period must be positive" }
        val periodMillis = periodSeconds * 1000L
        return periodMillis - Math.floorMod(unixTimeMillis, periodMillis)
    }

    /** Whole seconds until the current code expires, in `1..period`. */
    fun secondsRemaining(unixTimeMillis: Long, periodSeconds: Int): Int {
        require(periodSeconds > 0) { "Period must be positive" }
        val seconds = Math.floorDiv(unixTimeMillis, 1000L)
        return (periodSeconds - Math.floorMod(seconds, periodSeconds.toLong())).toInt()
    }

    /** Unix time (ms) at which the code valid at [unixTimeMillis] expires. */
    fun nextBoundaryMillis(unixTimeMillis: Long, periodSeconds: Int): Long =
        unixTimeMillis + millisRemaining(unixTimeMillis, periodSeconds)
}
