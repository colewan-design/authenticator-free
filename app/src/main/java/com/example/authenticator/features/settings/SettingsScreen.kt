package com.example.authenticator.features.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.ImportExport
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.ScreenLockPortrait
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.StarRate
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TipsAndUpdates
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.example.authenticator.R
import com.example.authenticator.core.security.AuthCapability
import com.example.authenticator.core.security.AuthOutcome
import com.example.authenticator.core.utils.ClockInfo
import com.example.authenticator.domain.model.AccountSortOrder
import com.example.authenticator.domain.model.LockTimeout
import com.example.authenticator.domain.model.ThemeMode
import com.example.authenticator.navigation.AppearanceRoute
import com.example.authenticator.navigation.BackupRoute
import com.example.authenticator.navigation.CategoriesRoute
import com.example.authenticator.navigation.HelpRoute
import com.example.authenticator.navigation.HelpTopics
import com.example.authenticator.navigation.ImportExportRoute
import com.example.authenticator.navigation.PrivacyPolicyRoute
import com.example.authenticator.navigation.RecentlyDeletedRoute
import com.example.authenticator.navigation.ReorderRoute
import com.example.authenticator.navigation.SecurityInfoRoute
import com.example.authenticator.navigation.SecuritySettingsRoute
import com.example.authenticator.navigation.TermsRoute
import com.example.authenticator.ui.components.CenteredBackBar
import com.example.authenticator.ui.components.PillButton
import com.example.authenticator.ui.components.SettingsRow
import com.example.authenticator.ui.components.rememberSecurityPrompt
import com.example.authenticator.ui.theme.HeaderGradient
import kotlinx.coroutines.delay

private val Orange = Color(0xFFFF8A3D)
private val Blue = Color(0xFF1268FF)
private val Purple = Color(0xFF8B5CF6)
private val Red = Color(0xFFE5373D)
private val Teal = Color(0xFF14B8A6)
private val Amber = Color(0xFFF5A623)
private val Green = Color(0xFF22A06B)
private val Pink = Color(0xFFFF4D8D)

/** Setting tab from the reference: blue header and a list of rows with coloured icons. */
@Composable
fun SettingsTab(
    navController: NavHostController,
    onMenu: () -> Unit,
    onRate: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val prompt = rememberSecurityPrompt()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var clockDialog by remember { mutableStateOf(false) }
    var resetDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp))
                    .background(HeaderGradient)
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onMenu) { Icon(Icons.Outlined.Menu, contentDescription = "Open menu", tint = Color.White) }
                Text("Password Authenticator", color = Color.White, style = MaterialTheme.typography.titleMedium)
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
            ) {
                SettingsRow(Icons.Outlined.Password, Orange, "Password", { navController.navigate(SecuritySettingsRoute) })
                SettingsRow(Icons.Outlined.CloudSync, Blue, "Sync & Backup", { navController.navigate(BackupRoute) })
                SettingsRow(Icons.Outlined.DeleteOutline, Red, "Recently Deleted", { navController.navigate(RecentlyDeletedRoute) })
                SettingsRow(Icons.Outlined.ImportExport, Amber, "Import & Export", { navController.navigate(ImportExportRoute) })
                SettingsRow(Icons.Outlined.Palette, Purple, "Appearance", { navController.navigate(AppearanceRoute) })
                SettingsRow(Icons.Outlined.Category, Teal, "Categories", { navController.navigate(CategoriesRoute) })
                SettingsRow(Icons.Outlined.SwapVert, Blue, "Custom order", { navController.navigate(ReorderRoute) })
                SettingsRow(Icons.Outlined.AccessTime, Green, "Clock accuracy", { clockDialog = true })
                SettingsRow(Icons.Outlined.QrCode2, Green, "How to Import Google Authenticator", {
                    navController.navigate(HelpRoute(HelpTopics.IMPORT_GOOGLE))
                })
                SettingsRow(Icons.Outlined.Groups, Purple, "How to share with your family?", {
                    navController.navigate(HelpRoute(HelpTopics.SHARE_FAMILY))
                })
                SettingsRow(Icons.Outlined.TipsAndUpdates, Blue, "2FA Guide", { navController.navigate(HelpRoute(HelpTopics.GUIDE)) })
                SettingsRow(Icons.Outlined.Feedback, Orange, "Send feedback", {
                    if (!sendFeedback(context)) viewModel.showMessage("No email app is installed.")
                })
                SettingsRow(Icons.Outlined.StarRate, Amber, "Rate & Review", onRate)
                SettingsRow(Icons.Outlined.Description, Blue, "Terms of use", { navController.navigate(TermsRoute) })
                SettingsRow(Icons.Outlined.Policy, Pink, "Privacy Policy", { navController.navigate(PrivacyPolicyRoute) })
                SettingsRow(Icons.Outlined.Security, Teal, "Security & limitations", { navController.navigate(SecurityInfoRoute) })
                SettingsRow(Icons.Outlined.Info, Blue, "Version", null, subtitle = state.version)
                HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow(
                    Icons.Outlined.DeleteForever,
                    Red,
                    "Reset application data",
                    { resetDialog = true },
                    subtitle = "Erase all accounts, passwords, keys and settings",
                    titleColor = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (clockDialog) ClockDialog(read = viewModel::clockInfo, onDismiss = { clockDialog = false })
    if (resetDialog) {
        ResetDialog(
            onConfirm = {
                resetDialog = false
                if (state.lockEnabled) {
                    prompt.authenticate("Reset application data", "Confirm it's you") { outcome ->
                        if (outcome == AuthOutcome.Success) viewModel.resetAllData()
                    }
                } else {
                    viewModel.resetAllData()
                }
            },
            onDismiss = { resetDialog = false },
        )
    }
}

/** "Password" screen: app lock, auto-lock and screenshot protection. */
@Composable
fun SecuritySettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val prompt = rememberSecurityPrompt()
    val snackbar = remember { SnackbarHostState() }
    var timeoutDialog by remember { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        viewModel.refreshCapability()
        onPauseOrDispose { }
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { CenteredBackBar(title = "Password", onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            Text(
                "Authenticator uses your phone's own screen lock and biometrics. No separate app password is stored.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            val lockToggleEnabled = !state.busy && (state.lockEnabled || state.capability != AuthCapability.NOT_AVAILABLE)
            val toggleLock: (Boolean) -> Unit = { enable ->
                if (enable) {
                    viewModel.prepareAppLock {
                        prompt.authenticate("Turn on app lock", "Confirm it's you") { outcome ->
                            if (outcome == AuthOutcome.Success) viewModel.completeAppLock() else viewModel.cancelAppLock()
                        }
                    }
                } else {
                    prompt.authenticate("Turn off app lock", "Confirm it's you") { outcome ->
                        if (outcome == AuthOutcome.Success) viewModel.disableAppLock()
                    }
                }
            }
            // The whole row toggles (larger touch target, works with TalkBack).
            SettingsRow(
                icon = Icons.Outlined.Fingerprint,
                iconTint = Orange,
                title = "App lock",
                subtitle = when {
                    state.capability == AuthCapability.NOT_AVAILABLE && !state.lockEnabled -> "Set a screen lock on this device first"
                    state.capability == AuthCapability.BIOMETRIC_AND_CREDENTIAL -> "Biometrics, with your screen lock as a fallback"
                    else -> "Use your device PIN, pattern or password"
                },
                onClick = if (lockToggleEnabled) ({ toggleLock(!state.lockEnabled) }) else null,
                trailing = { Switch(checked = state.lockEnabled, enabled = lockToggleEnabled, onCheckedChange = null) },
            )
            SettingsRow(
                icon = Icons.Outlined.Timer,
                iconTint = Blue,
                title = "Auto-lock",
                subtitle = if (state.lockEnabled) state.settings.lockTimeout.label else "Turn on the app lock first",
                onClick = if (state.lockEnabled) ({ timeoutDialog = true }) else null,
            )
            SettingsRow(
                icon = Icons.Outlined.ScreenLockPortrait,
                iconTint = Teal,
                title = "Screenshot protection",
                subtitle = "Block screenshots, screen recording and the recent-apps preview",
                onClick = { viewModel.setScreenshotProtection(!state.settings.screenshotProtection) },
                trailing = { Switch(checked = state.settings.screenshotProtection, onCheckedChange = null) },
            )
        }
    }

    if (timeoutDialog) {
        ChoiceDialog(
            title = "Lock the app",
            options = LockTimeout.entries,
            selected = state.settings.lockTimeout,
            label = { it.label },
            onSelect = viewModel::setLockTimeout,
            onDismiss = { timeoutDialog = false },
        )
    }
}

/** Appearance: theme, dynamic colour and default sort order. */
@Composable
fun AppearanceScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var themeDialog by remember { mutableStateOf(false) }
    var sortDialog by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { CenteredBackBar(title = "Appearance", onBack = onBack) },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            SettingsRow(Icons.Outlined.DarkMode, Purple, "Theme", { themeDialog = true }, subtitle = state.settings.themeMode.label)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SettingsRow(
                    icon = Icons.Outlined.Palette,
                    iconTint = Pink,
                    title = "Dynamic colours",
                    subtitle = "Use colours from your wallpaper",
                    onClick = { viewModel.setDynamicColor(!state.settings.dynamicColor) },
                    trailing = { Switch(checked = state.settings.dynamicColor, onCheckedChange = null) },
                )
            }
            SettingsRow(Icons.AutoMirrored.Outlined.Sort, Blue, "Sort accounts by", { sortDialog = true }, subtitle = state.settings.sortOrder.label)
        }
    }
    if (themeDialog) {
        ChoiceDialog("Theme", ThemeMode.entries, state.settings.themeMode, { it.label }, viewModel::setTheme) { themeDialog = false }
    }
    if (sortDialog) {
        ChoiceDialog("Sort accounts by", AccountSortOrder.entries, state.settings.sortOrder, { it.label }, viewModel::setSortOrder) {
            sortDialog = false
        }
    }
}

/** Reference "Rate us" prompt. Opens the store page; never shown automatically. */
@Composable
fun RateUsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var stars by remember { mutableIntStateOf(5) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                androidx.compose.foundation.Image(
                    painterResource(R.drawable.onboard_passwords),
                    contentDescription = null,
                    modifier = Modifier.size(width = 180.dp, height = 150.dp),
                )
                Text("Rate us", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(6.dp))
                Text(
                    "How was your experience? Please Give us your feedback.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (1..5).forEach { index ->
                        Icon(
                            if (index <= stars) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                            contentDescription = "$index star${if (index > 1) "s" else ""}",
                            tint = if (index <= stars) Amber else MaterialTheme.colorScheme.outline,
                            modifier = Modifier
                                .size(40.dp)
                                .clickable(role = Role.Button) { stars = index },
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                PillButton(
                    text = "Rate us",
                    onClick = {
                        openStorePage(context)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(0.8f),
                )
                TextButton(onClick = onDismiss) { Text("Cancel", color = MaterialTheme.colorScheme.onSurface) }
            }
        }
    }
}

private fun openStorePage(context: Context) {
    val market = Intent(Intent.ACTION_VIEW, "market://details?id=${context.packageName}".toUri())
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(market)
    } catch (_: ActivityNotFoundException) {
        // No store app on this device.
    }
}

/** Opens the user's email app with a prefilled subject. Returns false if none is installed. */
private fun sendFeedback(context: Context): Boolean {
    val intent = Intent(Intent.ACTION_SENDTO, "mailto:support@omaykan.com".toUri())
        .putExtra(Intent.EXTRA_SUBJECT, "Authenticator feedback")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

@Composable
fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { option ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = option == selected,
                                role = Role.RadioButton,
                                onClick = {
                                    onSelect(option)
                                    onDismiss()
                                },
                            )
                            .padding(vertical = 12.dp),
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(label(option), modifier = Modifier.padding(start = 16.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun ClockDialog(read: () -> ClockInfo, onDismiss: () -> Unit) {
    var info by remember { mutableStateOf(read()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            info = read()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clock accuracy") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Device time: ${info.localTime}")
                Text("UTC: ${info.utcTime}")
                Text("Time zone: ${info.timeZone}")
                Text(
                    "Automatic date & time: " + when (info.automaticTime) {
                        true -> "On"
                        false -> "Off"
                        null -> "Unknown"
                    },
                )
                Text(
                    "Time-based codes are calculated from the device clock in UTC. If codes are rejected, turn on " +
                        "automatic date & time in system settings. The time zone does not matter. This app has no " +
                        "network access, so it cannot check the time against a server itself.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun ResetDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    var understood by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Erase everything?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "All accounts, passwords, categories, encryption keys and settings will be permanently deleted from this " +
                        "device. Unless you have a backup, you may lose access to services protected by these codes.",
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.selectable(selected = understood, role = Role.Checkbox, onClick = { understood = !understood }),
                ) {
                    Checkbox(checked = understood, onCheckedChange = null)
                    Text("I understand this cannot be undone", modifier = Modifier.padding(start = 8.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = understood) {
                Text("Erase", color = if (understood) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
