package com.example.authenticator.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.authenticator.navigation.HelpTopics
import com.example.authenticator.ui.components.CenteredBackBar
import com.example.authenticator.ui.components.SoftCard

private data class InfoSection(val heading: String, val body: String)

@Composable
private fun InfoScreen(title: String, intro: String, sections: List<InfoSection>, onBack: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { CenteredBackBar(title = title, onBack = onBack) },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(intro, style = MaterialTheme.typography.bodyLarge)
            sections.forEach { section ->
                SoftCard {
                    Text(section.heading, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Text(section.body, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) = InfoScreen(
    title = "Privacy Policy",
    intro = "Authenticator works entirely on your device. It has no account system, no server, no advertising, no " +
        "analytics and no tracking, and it does not request internet access.",
    sections = listOf(
        InfoSection(
            "What is stored",
            "Account labels, item names and encrypted secrets (2FA keys, passwords, card numbers, notes and identity " +
                "details) are stored in the app's private storage. Secrets are encrypted with AES-256-GCM under a key " +
                "protected by the Android Keystore. One-time codes are generated on demand and never stored.",
        ),
        InfoSection(
            "What is shared",
            "Nothing. The app has no network permission, so it cannot send data anywhere. Android cloud backup and " +
                "device-to-device transfer are disabled for the app's data. Backup files are written only where you choose.",
        ),
        InfoSection(
            "Camera",
            "Used only while the QR scanner is open. Frames are analysed in memory by an on-device model bundled with " +
                "the app and are never saved or uploaded.",
        ),
        InfoSection(
            "Images and files",
            "Images you pick for QR import and backup files you choose are read only when you select them, through " +
                "Android's system pickers.",
        ),
        InfoSection("Clipboard", "Copied codes and passwords are marked as sensitive and cleared after 30 seconds."),
        InfoSection(
            "Third-party components",
            "The app bundles Google's ML Kit barcode-scanning model, which includes a usage-logging component. Because " +
                "the app holds no internet permission, it cannot transmit anything. Service logos come from Simple Icons " +
                "(CC0) and remain trademarks of their owners.",
        ),
        InfoSection(
            "Deleting your data",
            "Use Settings → Reset application data, or uninstall the app. Backup files you exported are yours to keep or delete.",
        ),
        InfoSection(
            "Contact",
            "Questions about this policy can be sent to support@omaykan.com. The full policy is published at " +
                "authenticator.salidumay.com/privacy.html.",
        ),
    ),
    onBack = onBack,
)

@Composable
fun SecurityInfoScreen(onBack: () -> Unit) = InfoScreen(
    title = "Security & limitations",
    intro = "This app has not been independently audited. It uses standard, platform-provided cryptography and keeps " +
        "secrets on this device only.",
    sections = listOf(
        InfoSection(
            "How secrets are protected",
            "Each secret is encrypted with AES-256-GCM and a fresh random nonce using a 256-bit vault key. The vault key " +
                "is stored only encrypted by a non-exportable Android Keystore key. With the app lock on, Android requires " +
                "your biometrics or screen lock before that key can be used.",
        ),
        InfoSection(
            "While the app is open",
            "After you unlock, the vault key is kept in memory so codes can be generated. It is erased when the app locks.",
        ),
        InfoSection(
            "Rooted or compromised devices",
            "On a rooted device, or one running malware with elevated privileges, an attacker may be able to read the " +
                "app's memory while it is unlocked or capture the screen. No app can fully protect secrets on a " +
                "compromised device.",
        ),
        InfoSection(
            "Removing the screen lock",
            "If the app lock is on and you remove your device's screen lock, Android permanently deletes the key that " +
                "protects your data. It can then only be recovered from a backup.",
        ),
        InfoSection(
            "Backups",
            "Backups are encrypted with your password (PBKDF2-HMAC-SHA256, 600,000 iterations, and AES-256-GCM). " +
                "CSV exports are not encrypted; delete them after use.",
        ),
        InfoSection(
            "Compatibility",
            "Standard TOTP (RFC 6238) and HOTP (RFC 4226) codes are supported. Push approvals, passkeys, Steam Guard and " +
                "other proprietary systems are not.",
        ),
    ),
    onBack = onBack,
)

@Composable
fun TermsScreen(onBack: () -> Unit) = InfoScreen(
    title = "Terms of use",
    intro = "By using Authenticator you agree to these terms.",
    sections = listOf(
        InfoSection(
            "Your responsibility",
            "You are responsible for keeping backups and your service recovery codes. If you lose this device and have " +
                "no backup, nobody — including the app's developers — can recover your codes or passwords.",
        ),
        InfoSection(
            "No warranty",
            "The app is provided \"as is\", without warranty of any kind. It has not been independently audited.",
        ),
        InfoSection(
            "Lawful use",
            "Use the app only for accounts you are entitled to access.",
        ),
        InfoSection(
            "Trademarks",
            "Service names and logos shown in the app belong to their respective owners and are used only to help you " +
                "recognise your accounts. Their use does not imply endorsement.",
        ),
    ),
    onBack = onBack,
)

@Composable
fun HelpScreen(topic: String, onBack: () -> Unit) {
    when (topic) {
        HelpTopics.IMPORT_GOOGLE -> InfoScreen(
            title = "Import Google Authenticator",
            intro = "Move your codes from Google Authenticator without retyping each key.",
            sections = listOf(
                InfoSection(
                    "1. Export from Google Authenticator",
                    "Open Google Authenticator, tap the menu, choose \"Transfer accounts\" → \"Export accounts\", " +
                        "select the accounts and continue. It shows one or more QR codes.",
                ),
                InfoSection(
                    "2. Scan here",
                    "In this app, tap + on the 2FA tab and choose \"Google Authenticator\". Scan the first QR code, " +
                        "review the accounts and add them. If there are several QR codes, repeat for each one.",
                ),
                InfoSection(
                    "3. Check and clean up",
                    "Compare a few codes in both apps. When everything matches, you can remove the accounts from the " +
                        "other app. Transfer QR codes contain your secrets: never photograph or share them.",
                ),
                InfoSection(
                    "Compatibility note",
                    "This import follows the publicly documented transfer format. It has been tested with generated " +
                        "test data, not with every version of Google Authenticator. Accounts it cannot read are skipped and " +
                        "counted, never half-imported.",
                ),
            ),
            onBack = onBack,
        )
        HelpTopics.SHARE_FAMILY -> InfoScreen(
            title = "Share with your family",
            intro = "Authenticator has no cloud account, so sharing happens through encrypted backup files you control.",
            sections = listOf(
                InfoSection(
                    "Share selected data",
                    "Go to Settings → Sync & Backup, choose which data to include (for example only Logins), and tap " +
                        "\"Backup to Drive or Files\". Choose a strong password.",
                ),
                InfoSection(
                    "Hand over the file and password separately",
                    "Send the backup file one way (for example a shared folder) and tell the password another way " +
                        "(for example in person).",
                ),
                InfoSection(
                    "Restore on their phone",
                    "On the other phone, open Settings → Import & Export → Restore from backup, pick the file and " +
                        "enter the password. Duplicates can be skipped or replaced.",
                ),
                InfoSection(
                    "Think twice about 2FA codes",
                    "Sharing a two-factor secret gives the other person full second-factor access to that account. " +
                        "Prefer each person having their own account and second factor where the service allows it.",
                ),
            ),
            onBack = onBack,
        )
        else -> InfoScreen(
            title = "2FA Guide",
            intro = "Two-factor authentication (2FA) adds a one-time code to your password, so a stolen password alone " +
                "is not enough to sign in.",
            sections = listOf(
                InfoSection(
                    "Turn on 2FA at the service",
                    "Open the service's security settings (often \"Two-step verification\" or \"Authenticator app\") " +
                        "and choose to set up an authenticator app.",
                ),
                InfoSection(
                    "Add it here",
                    "Tap + on the 2FA tab, then Scan QR Code. If you cannot scan, choose Enter Manually and type the " +
                        "setup key the service shows. Most services use 6 digits, SHA1 and 30 seconds.",
                ),
                InfoSection(
                    "Confirm with a code",
                    "Type the current code from this app into the service. The ring shows how long the code stays valid; " +
                        "it turns red in the last 5 seconds.",
                ),
                InfoSection(
                    "Keep recovery codes",
                    "Services usually give you recovery codes. Store them offline. Also make an encrypted backup in " +
                        "Settings → Sync & Backup.",
                ),
                InfoSection(
                    "Codes rejected?",
                    "Time-based codes depend on the phone clock. Turn on automatic date & time in Android settings " +
                        "(see Settings → Clock accuracy).",
                ),
            ),
            onBack = onBack,
        )
    }
}
