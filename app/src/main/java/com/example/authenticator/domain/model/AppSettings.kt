package com.example.authenticator.domain.model

enum class ThemeMode(val label: String) {
    SYSTEM("System default"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class LockTimeout(val millis: Long, val label: String) {
    IMMEDIATELY(0L, "Immediately"),
    SECONDS_30(30_000L, "After 30 seconds"),
    MINUTE_1(60_000L, "After 1 minute"),
    MINUTES_5(5 * 60_000L, "After 5 minutes"),
    MINUTES_15(15 * 60_000L, "After 15 minutes"),
    ;

    companion object {
        val DEFAULT = MINUTE_1
    }
}

enum class AccountSortOrder(val label: String) {
    CUSTOM("Custom order"),
    ISSUER("Issuer (A–Z)"),
    ACCOUNT_NAME("Account name (A–Z)"),
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val lockTimeout: LockTimeout = LockTimeout.DEFAULT,
    val screenshotProtection: Boolean = true,
    val sortOrder: AccountSortOrder = AccountSortOrder.CUSTOM,
    val onboardingCompleted: Boolean = false,
    /** "2FA Guide" card switch on the home screen. */
    val showTwoFaGuide: Boolean = false,
    val backupSelection: BackupSelection = BackupSelection(),
    /** "Sync & Backup": encrypted backups written automatically to a folder the user chose. */
    val autoBackupEnabled: Boolean = false,
    val autoBackupFolder: String? = null,
    val lastBackupAt: Long = 0L,
    val lastAutoBackupError: String? = null,
    /** Backup and export files created by the app ("Your Data"). */
    val writtenFiles: Set<String> = emptySet(),
)
