package com.example.authenticator.navigation

import kotlinx.serialization.Serializable

// Type-safe navigation routes. No route ever carries a secret: arguments end up in
// saved state, which the system may persist outside the app process.

/** Bottom-navigation host: 2FA, Passwords and Setting tabs. */
@Serializable
data object MainRoute

@Serializable
data class ScannerRoute(val googleAuthenticator: Boolean = false)

@Serializable
data object ManualEntryRoute

@Serializable
data object ConfirmAccountRoute

@Serializable
data class EditAccountRoute(val accountId: String)

@Serializable
data object ReorderRoute

@Serializable
data object CategoriesRoute

/** "Sync & Backup" screen from the reference. */
@Serializable
data object BackupRoute

@Serializable
data object ImportExportRoute

@Serializable
data object YourDataRoute

@Serializable
data object RecentlyDeletedRoute

@Serializable
data object SecuritySettingsRoute

@Serializable
data object AppearanceRoute

@Serializable
data object PrivacyPolicyRoute

@Serializable
data object SecurityInfoRoute

@Serializable
data object TermsRoute

@Serializable
data class HelpRoute(val topic: String)

// Passwords area

@Serializable
data object ItemCategoriesRoute

/** filter: a VaultItemType name, or "FAVORITES". */
@Serializable
data class ItemListRoute(val filter: String)

@Serializable
data object ServicePickerRoute

/** itemId null = new item. service: brand key preselected from the service grid. */
@Serializable
data class ItemEditorRoute(val type: String, val itemId: String? = null, val service: String? = null)
