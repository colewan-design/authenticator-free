package com.example.authenticator.navigation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.example.authenticator.features.home.HomeScreen
import com.example.authenticator.features.home.HomeViewModel
import com.example.authenticator.features.passwords.PasswordsTab
import com.example.authenticator.features.settings.RateUsDialog
import com.example.authenticator.features.settings.SettingsTab
import com.example.authenticator.ui.components.AppLogo
import kotlinx.coroutines.launch

private enum class MainTab(val label: String, val selectedIcon: ImageVector, val icon: ImageVector) {
    TWO_FA("2FA", Icons.Filled.VerifiedUser, Icons.Outlined.VerifiedUser),
    PASSWORDS("Passwords", Icons.Filled.Lock, Icons.Outlined.Lock),
    SETTING("Setting", Icons.Filled.Settings, Icons.Outlined.Settings),
}

/** Bottom navigation (2FA / Passwords / Setting) and the side menu from the reference. */
@Composable
fun MainScaffold(navController: NavHostController) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var rateDialog by remember { mutableStateOf(false) }
    val homeViewModel: HomeViewModel = hiltViewModel()
    val lockAvailable by homeViewModel.lockAvailable.collectAsStateWithLifecycle()
    val openMenu: () -> Unit = { scope.launch { drawerState.open() } }

    // Back closes the side menu instead of leaving the app.
    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            AppDrawer(
                lockAvailable = lockAvailable,
                onRate = {
                    scope.launch { drawerState.close() }
                    rateDialog = true
                },
                onPrivacy = {
                    scope.launch { drawerState.close() }
                    navController.navigate(PrivacyPolicyRoute)
                },
                onShare = {
                    scope.launch { drawerState.close() }
                    shareApp(context)
                },
                onLock = {
                    scope.launch { drawerState.close() }
                    homeViewModel.onLockNow()
                },
            )
        },
    ) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Box(Modifier.weight(1f)) {
                when (MainTab.entries[tab]) {
                    MainTab.TWO_FA -> HomeScreen(
                        onMenu = openMenu,
                        onScan = { navController.navigate(ScannerRoute()) },
                        onScanGoogle = { navController.navigate(ScannerRoute(googleAuthenticator = true)) },
                        onManualEntry = { navController.navigate(ManualEntryRoute) },
                        onOpenAccount = { id -> navController.navigate(EditAccountRoute(id.toString())) },
                        onOpenConfirmation = { navController.navigate(ConfirmAccountRoute) { launchSingleTop = true } },
                        onOpenGuide = { navController.navigate(HelpRoute(HelpTopics.GUIDE)) },
                        onReorder = { navController.navigate(ReorderRoute) },
                        viewModel = homeViewModel,
                    )
                    MainTab.PASSWORDS -> PasswordsTab(
                        onMenu = openMenu,
                        onOpenCategories = { navController.navigate(ItemCategoriesRoute) },
                        onOpenFavorites = { navController.navigate(ItemListRoute(ItemListRouteFilters.FAVORITES)) },
                        onOpenBackup = { navController.navigate(BackupRoute) },
                        onOpenItem = { item -> navController.navigate(ItemEditorRoute(item.type.name, item.id.toString())) },
                        onAddLogin = { navController.navigate(ServicePickerRoute) },
                        onAddItem = { type -> navController.navigate(ItemEditorRoute(type.name)) },
                    )
                    MainTab.SETTING -> SettingsTab(navController = navController, onMenu = openMenu, onRate = { rateDialog = true })
                }
            }
            BottomBar(selected = tab, onSelect = { tab = it })
        }
    }

    if (rateDialog) RateUsDialog(onDismiss = { rateDialog = false })
}

object ItemListRouteFilters {
    const val FAVORITES = "FAVORITES"
}

object HelpTopics {
    const val GUIDE = "guide"
    const val IMPORT_GOOGLE = "import_google"
    const val SHARE_FAMILY = "share_family"
}

@Composable
private fun BottomBar(selected: Int, onSelect: (Int) -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp), clip = false),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(64.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MainTab.entries.forEachIndexed { index, item ->
                val isSelected = index == selected
                val color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(role = Role.Tab) { onSelect(index) }
                        .semantics { this.selected = isSelected }
                        .padding(top = 8.dp),
                ) {
                    Icon(if (isSelected) item.selectedIcon else item.icon, contentDescription = null, tint = color)
                    Text(item.label, color = color, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun AppDrawer(
    lockAvailable: Boolean,
    onRate: () -> Unit,
    onPrivacy: () -> Unit,
    onShare: () -> Unit,
    onLock: () -> Unit,
) {
    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .padding(vertical = 24.dp),
        ) {
            Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                AppLogo(size = 48.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Authenticator", style = MaterialTheme.typography.titleMedium)
                    Text("Offline · no ads · no tracking", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(40.dp))
            DrawerItem(Icons.Outlined.Star, Color(0xFFFF5A7A), "Rate Us", onRate)
            DrawerItem(Icons.Outlined.Policy, Color(0xFFFF8A3D), "Privacy Policy", onPrivacy)
            DrawerItem(Icons.Outlined.Share, Color(0xFF1268FF), "Share App", onShare)
            Spacer(Modifier.weight(1f))
            if (lockAvailable) DrawerItem(Icons.AutoMirrored.Outlined.Logout, Color(0xFF1268FF), "Lock app", onLock)
        }
    }
}

@Composable
private fun DrawerItem(icon: ImageVector, tint: Color, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .background(tint.copy(alpha = 0.14f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun shareApp(context: Context) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(
            Intent.EXTRA_TEXT,
            "Authenticator — free, offline two-factor codes and an encrypted password vault. No ads, no tracking. " +
                "https://authenticator.salidumay.com",
        )
    }
    try {
        context.startActivity(Intent.createChooser(intent, "Share app").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No app can share text; nothing to do.
    }
}
