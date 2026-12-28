package com.example.authenticator.features.account

import com.example.authenticator.core.crypto.GoogleAuthMigrationParser
import com.example.authenticator.core.crypto.MigrationParseResult
import com.example.authenticator.core.crypto.OtpAuthParseResult
import com.example.authenticator.core.crypto.OtpAuthUriParser

sealed interface SetupCodeResult {
    class Accounts(val import: PendingImport) : SetupCodeResult
    data class Error(val message: String) : SetupCodeResult
}

/** Turns a decoded QR payload into pending accounts (standard or Google Authenticator export). */
object SetupCodeParser {
    fun parse(raw: String): SetupCodeResult {
        if (GoogleAuthMigrationParser.isMigrationUri(raw)) {
            return when (val result = GoogleAuthMigrationParser.parse(raw)) {
                is MigrationParseResult.Failure -> SetupCodeResult.Error(result.error.message)
                is MigrationParseResult.Success -> {
                    val batch = result.batch
                    if (batch.accounts.isEmpty()) {
                        SetupCodeResult.Error("This transfer code contains no supported accounts.")
                    } else {
                        SetupCodeResult.Accounts(
                            PendingImport(
                                accounts = batch.accounts,
                                skipped = batch.skipped,
                                batchIndex = batch.batchIndex,
                                batchSize = batch.batchSize,
                                fromGoogleAuthenticator = true,
                            ),
                        )
                    }
                }
            }
        }
        return when (val result = OtpAuthUriParser.parse(raw)) {
            is OtpAuthParseResult.Success -> SetupCodeResult.Accounts(PendingImport(listOf(result.data)))
            is OtpAuthParseResult.Failure -> SetupCodeResult.Error(result.error.message)
        }
    }
}
