package com.example.authenticator.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.example.authenticator.domain.model.VaultItemType
import com.example.authenticator.features.account.ConfirmAccountScreen
import com.example.authenticator.features.account.EditAccountScreen
import com.example.authenticator.features.account.ManualEntryScreen
import com.example.authenticator.features.account.ReorderScreen
import com.example.authenticator.features.backup.BackupScreen
import com.example.authenticator.features.backup.ImportExportScreen
import com.example.authenticator.features.backup.YourDataScreen
import com.example.authenticator.features.passwords.ItemCategoriesScreen
import com.example.authenticator.features.passwords.ItemEditorScreen
import com.example.authenticator.features.passwords.ItemListScreen
import com.example.authenticator.features.passwords.ServicePickerScreen
import com.example.authenticator.features.scanner.ScannerScreen
import com.example.authenticator.features.settings.AppearanceScreen
import com.example.authenticator.features.settings.CategoriesScreen
import com.example.authenticator.features.settings.HelpScreen
import com.example.authenticator.features.settings.PrivacyPolicyScreen
import com.example.authenticator.features.settings.SecurityInfoScreen
import com.example.authenticator.features.settings.SecuritySettingsScreen
import com.example.authenticator.features.settings.TermsScreen
import com.example.authenticator.features.trash.RecentlyDeletedScreen

@Composable
fun AppNavHost(navController: NavHostController) {
    val back: () -> Unit = { navController.popBackStack() }
    NavHost(
        navController = navController,
        startDestination = MainRoute,
        enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 12 } },
        exitTransition = { fadeOut(tween(180)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = { fadeOut(tween(180)) + slideOutHorizontally(tween(220)) { it / 12 } },
    ) {
        composable<MainRoute> { MainScaffold(navController) }

        // 2FA
        composable<ScannerRoute> { entry ->
            ScannerScreen(
                googleAuthenticator = entry.toRoute<ScannerRoute>().googleAuthenticator,
                onBack = back,
                onScanned = {
                    navController.navigate(ConfirmAccountRoute) {
                        popUpTo<ScannerRoute> { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onManualEntry = { navController.navigate(ManualEntryRoute) { popUpTo<ScannerRoute> { inclusive = true } } },
            )
        }
        composable<ManualEntryRoute> {
            ManualEntryScreen(onBack = back, onSaved = { navController.popBackStack(MainRoute, inclusive = false) })
        }
        composable<ConfirmAccountRoute> {
            ConfirmAccountScreen(onFinished = { navController.popBackStack(MainRoute, inclusive = false) })
        }
        composable<EditAccountRoute> { EditAccountScreen(onBack = back) }
        composable<ReorderRoute> { ReorderScreen(onBack = back) }
        composable<CategoriesRoute> { CategoriesScreen(onBack = back) }

        // Passwords
        composable<ItemCategoriesRoute> {
            ItemCategoriesScreen(onBack = back, onOpenType = { type -> navController.navigate(ItemListRoute(type.name)) })
        }
        composable<ItemListRoute> {
            ItemListScreen(
                onBack = back,
                onOpenItem = { item -> navController.navigate(ItemEditorRoute(item.type.name, item.id.toString())) },
                onAdd = { type ->
                    when (type) {
                        null, VaultItemType.LOGIN -> navController.navigate(ServicePickerRoute)
                        else -> navController.navigate(ItemEditorRoute(type.name))
                    }
                },
            )
        }
        composable<ServicePickerRoute> {
            ServicePickerScreen(
                onBack = back,
                onPick = { brand ->
                    navController.navigate(ItemEditorRoute(VaultItemType.LOGIN.name, service = brand?.key)) {
                        popUpTo<ServicePickerRoute> { inclusive = true }
                    }
                },
            )
        }
        composable<ItemEditorRoute> { ItemEditorScreen(onBack = back) }

        // Settings
        composable<BackupRoute> { BackupScreen(onBack = back, onOpenYourData = { navController.navigate(YourDataRoute) }) }
        composable<ImportExportRoute> { ImportExportScreen(onBack = back, onOpenBackup = { navController.navigate(BackupRoute) }) }
        composable<YourDataRoute> { YourDataScreen(onBack = back) }
        composable<RecentlyDeletedRoute> { RecentlyDeletedScreen(onBack = back) }
        composable<SecuritySettingsRoute> { SecuritySettingsScreen(onBack = back) }
        composable<AppearanceRoute> { AppearanceScreen(onBack = back) }
        composable<PrivacyPolicyRoute> { PrivacyPolicyScreen(onBack = back) }
        composable<SecurityInfoRoute> { SecurityInfoScreen(onBack = back) }
        composable<TermsRoute> { TermsScreen(onBack = back) }
        composable<HelpRoute> { entry -> HelpScreen(topic = entry.toRoute<HelpRoute>().topic, onBack = back) }
    }
}
