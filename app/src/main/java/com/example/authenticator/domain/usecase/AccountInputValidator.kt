package com.example.authenticator.domain.usecase

import com.example.authenticator.core.crypto.Base32Decoder
import com.example.authenticator.core.crypto.InvalidBase32Exception
import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpLimits
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.domain.model.NewAccount

/** Raw form input for manual account entry. */
data class AccountInput(
    val issuer: String,
    val accountName: String,
    val secret: String,
    val type: OtpType,
    val algorithm: OtpAlgorithm,
    val digits: Int,
    val period: String,
    val counter: String,
) {
    override fun toString(): String = "AccountInput(issuer=$issuer, accountName=$accountName, secret=<redacted>)"
}

data class AccountInputErrors(
    val issuer: String? = null,
    val accountName: String? = null,
    val secret: String? = null,
    val digits: String? = null,
    val period: String? = null,
    val counter: String? = null,
) {
    val hasErrors: Boolean
        get() = listOf(issuer, accountName, secret, digits, period, counter).any { it != null }
}

sealed interface AccountValidationResult {
    data class Valid(val account: NewAccount) : AccountValidationResult
    data class Invalid(val errors: AccountInputErrors) : AccountValidationResult
}

/** Validates manual entry before anything is saved. */
object AccountInputValidator {
    const val MAX_FIELD_LENGTH = 128

    fun validate(input: AccountInput): AccountValidationResult {
        val issuer = input.issuer.trim()
        val accountName = input.accountName.trim()

        val issuerError = when {
            issuer.length > MAX_FIELD_LENGTH -> "Use at most $MAX_FIELD_LENGTH characters."
            issuer.any { it.isISOControl() } -> "Contains unsupported characters."
            else -> null
        }
        val accountError = when {
            accountName.isEmpty() && issuer.isEmpty() -> "Enter an account name or issuer."
            accountName.length > MAX_FIELD_LENGTH -> "Use at most $MAX_FIELD_LENGTH characters."
            accountName.any { it.isISOControl() } -> "Contains unsupported characters."
            else -> null
        }

        var secretBytes: ByteArray? = null
        val secretError = if (Base32Decoder.normalize(input.secret).trimEnd('=').isEmpty()) {
            "Enter the setup key."
        } else {
            try {
                val decoded = Base32Decoder.decode(input.secret)
                when {
                    decoded.size < OtpLimits.MIN_SECRET_BYTES -> {
                        decoded.fill(0)
                        "The key is too short (at least 16 characters)."
                    }
                    decoded.size > OtpLimits.MAX_SECRET_BYTES -> {
                        decoded.fill(0)
                        "The key is too long."
                    }
                    else -> {
                        secretBytes = decoded
                        null
                    }
                }
            } catch (_: InvalidBase32Exception) {
                "Only letters A–Z and digits 2–7 are allowed."
            }
        }

        val digitsError = if (input.digits !in OtpLimits.SUPPORTED_DIGITS) "Choose 6 or 8 digits." else null

        var period = OtpLimits.DEFAULT_PERIOD_SECONDS
        var counter = 0L
        var periodError: String? = null
        var counterError: String? = null
        when (input.type) {
            OtpType.TOTP -> {
                val parsed = input.period.trim().toIntOrNull()
                if (parsed == null || parsed !in OtpLimits.MIN_PERIOD_SECONDS..OtpLimits.MAX_PERIOD_SECONDS) {
                    periodError = "Enter ${OtpLimits.MIN_PERIOD_SECONDS}–${OtpLimits.MAX_PERIOD_SECONDS} seconds."
                } else {
                    period = parsed
                }
            }
            OtpType.HOTP -> {
                val parsed = input.counter.trim().toLongOrNull()
                if (parsed == null || parsed < 0) {
                    counterError = "Enter a whole number of 0 or more."
                } else {
                    counter = parsed
                }
            }
        }

        val errors = AccountInputErrors(issuerError, accountError, secretError, digitsError, periodError, counterError)
        if (errors.hasErrors) {
            secretBytes?.fill(0)
            return AccountValidationResult.Invalid(errors)
        }
        return AccountValidationResult.Valid(
            NewAccount(
                issuer = issuer,
                accountName = accountName,
                secret = requireNotNull(secretBytes),
                type = input.type,
                algorithm = input.algorithm,
                digits = input.digits,
                period = period,
                counter = counter,
            ),
        )
    }
}
