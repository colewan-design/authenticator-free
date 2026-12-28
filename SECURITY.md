# Security

**Status:** this app has not been independently audited. It is built from standard,
platform-provided cryptography and follows a defensive design, but it should not be
described as production-secure until a qualified third party has reviewed it.

## Goals and threat model

| Threat | Protection |
|---|---|
| Someone picks up the unlocked phone and opens the app | Optional app lock (biometrics or device credential), auto-lock timeout |
| App data copied off the device (backup, device transfer, file extraction) | Secrets encrypted with a key held by the Android Keystore; Android backup and device transfer disabled |
| Shoulder surfing, screenshots, screen recording, recent-apps thumbnails | `FLAG_SECURE` on by default, `setRecentsScreenshotEnabled(false)` on API 33+, codes hidden on pause |
| Other apps reading copied codes | Clipboard marked sensitive; cleared after 30 s |
| Network exfiltration | No `INTERNET` permission (removed even when libraries request it) |
| Malicious QR codes or backup files | Strict parsing and validation; header parameters checked before key derivation; authenticated encryption |
| Lost phone | Password-encrypted, portable backups |

Out of scope: a rooted or otherwise compromised device, malware with accessibility or root
privileges, hardware attacks against the TEE/StrongBox, and a forgotten backup password.

## Cryptography

All primitives come from the platform (Java Cryptography Architecture / Conscrypt and the
Android Keystore). The app implements no cryptographic primitives of its own.

### OTP generation

- HMAC-SHA1/256/512 via `javax.crypto.Mac`; RFC 4226 dynamic truncation; 64-bit counters and
  time steps (`Math.floorDiv`), so behaviour is correct after 2038.
- Verified against every RFC 4226 and RFC 6238 test vector, and against an independent
  implementation (Python `hmac`).

### Key hierarchy

```
Android Keystore AES-256-GCM key  (non-exportable; StrongBox when available, else TEE)
    │  wraps (AES-GCM, random IV chosen by Keystore, AAD "authenticator-vault-key-v1")
    ▼
Vault key (256-bit random)  — stored only wrapped, in noBackupFilesDir, written atomically
    │  encrypts (AES-256-GCM, fresh random 96-bit nonce per encryption, AAD "account:<uuid>")
    ▼
Account secrets in Room (encryptedSecret + encryptionIv)
```

- **App lock off:** the wrapping key does not require authentication. The vault key is
  unwrapped when the app is in use and wiped when it goes to the background.
- **App lock on:** the vault key is re-wrapped with an **authentication-bound** Keystore key:
  - API 30+: `setUserAuthenticationParameters(30, AUTH_BIOMETRIC_STRONG | AUTH_DEVICE_CREDENTIAL)`
  - API 26–29: `setUserAuthenticationValidityDurationSeconds(30)`

  The Keystore releases the vault key only within 30 s of a successful authentication
  (strong biometric or device credential). The app lock is therefore not just a UI screen.
- Switching the lock on or off re-wraps the vault key. The new wrap is decrypted and checked
  before the old key is deleted, so a failure leaves the previous state intact.
- Binding the account id as associated data prevents moving an encrypted secret onto another
  row.
- Generated codes and plaintext secrets are never persisted. Each code computation decrypts
  one secret, computes the HMAC and zero-fills the plaintext. A per-period in-memory code
  cache avoids decrypting every second; it is wiped when the vault locks.

### Failure handling

| Situation | Behaviour |
|---|---|
| `KeyPermanentlyInvalidatedException` (for example, the screen lock was removed) | Recovery screen; nothing is deleted |
| Keystore key or wrapped vault key missing while accounts exist | Recovery screen; no new key is generated |
| Wrapped key fails authentication or is unreadable | Recovery screen |
| Transient Keystore error | Recovery screen with **Try again** |
| `UserNotAuthenticatedException` | The user is asked to authenticate again |
| One account's ciphertext fails authentication | That card shows "could not be decrypted"; other accounts keep working |

The app never hard-codes keys, never silently replaces a missing key, and never deletes
inaccessible accounts automatically. Erasing data always requires explicit confirmation.

### Backups

```
"OTPB" | version (1) | KDF id (1 = PBKDF2-HMAC-SHA256) | iterations (u32 BE)
       | salt length | salt (16 B random) | nonce length (12) | nonce | AES-256-GCM(JSON)
```

- Key: PBKDF2-HMAC-SHA256 (NIST SP 800-132), 600,000 iterations by default; 100,000 to
  5,000,000 accepted on import; minimum password length 8 (12+ recommended).
- The entire header is GCM associated data, so changing any header field fails authentication.
- Iterations, salt and nonce lengths, KDF id, format version and file size (8 MiB) are
  validated **before** the KDF runs, so a crafted file cannot cause excessive work.
- Wrong password and tampering produce the same error ("incorrect password or damaged file").
- Backups depend only on the password, not on the Keystore, so they restore on any device.
- Every restored entry is re-validated with the same rules as manual entry. Invalid entries
  are skipped and counted.
- Exporting requires authentication when the device has a screen lock.
- Payload v2 adds password-vault items; v1 files still restore.

### Password vault (Passwords tab)

- Logins, credit cards, notes and identities store every typed field as one AES-256-GCM
  ciphertext under the same vault key, with a fresh nonce and the associated data
  `vault-item:<uuid>`. Copying a ciphertext onto another row fails authentication.
- Only the item name, type, logo key, favourite flag and timestamps are stored readable, so the
  list can be shown and searched without decrypting.
- Decrypted fields exist only in the editor while the vault is unlocked. They are cleared when
  the app lock engages, when the screen closes, and after saving.
- Copy buttons use the sensitive clipboard (cleared after 30 s). "Generate Password" uses
  `SecureRandom`.

### Automatic backups ("Sync & Backup")

- When enabled, the app derives the backup key once from the user's backup password
  (PBKDF2-HMAC-SHA256, 600,000 iterations, random salt). It stores salt, iteration count and
  derived key **encrypted with the vault key** (AES-256-GCM, AAD `auto-backup-key-v1`) in
  `noBackupFilesDir`. The password itself is never stored.
- Each automatic backup uses the standard backup format with a fresh nonce, so it opens with
  the password on any device. Files are written only while the vault is unlocked, only when
  data changed, and only to the folder the user picked (persisted SAF permission). The app
  needs no network permission, even when that folder belongs to a cloud provider.
- The derived key is only as protected as the vault key, the same level as the TOTP secrets.
  Turning the feature off, or resetting the app, deletes it.

### Plaintext CSV export (opt-in)

- "Export CSV" writes saved logins (name, URL, username, password, note) in **plain text** for
  migration to another password manager. It is never automatic, it requires an explicit
  warning confirmation plus authentication, and 2FA secrets are never included. Fields are
  RFC 4180-quoted, and values starting with `= + - @` are prefixed to prevent spreadsheet
  formula injection. "Your Data" lists the file so it can be deleted afterwards.

### Recently Deleted

- Deleted authenticators and items are kept (still encrypted) for 30 days so mistakes can be
  undone, then purged automatically. "Delete forever" removes them immediately.

### Google Authenticator transfer codes

- `otpauth-migration://` payloads are parsed by a bounds-checked protocol-buffer reader (no
  cryptography involved). Every account is validated with the same limits as `otpauth://`
  codes. Unsupported or invalid entries (MD5, bad lengths) are skipped and counted.
  Secrets are held in memory only until they are added or the screen closes.

## Android platform hardening

- **Permissions:** `CAMERA` (runtime, scanner only), `USE_BIOMETRIC`/`USE_FINGERPRINT`
  (normal permissions, from AndroidX Biometric), and an internal signature permission added
  by AndroidX Core for non-exported receivers. `INTERNET` and `ACCESS_NETWORK_STATE` are
  removed with `tools:node="remove"`.
- **Exported components:** only the launcher activity. `ProfileInstallReceiver` is exported
  by AndroidX but protected by `android.permission.DUMP`. Library services and providers
  (ML Kit, CameraX, Room, AndroidX Startup) are not exported. In debug builds, the Compose
  test and preview activities are forced to `exported="false"`.
- **Backups:** `allowBackup="false"`; `dataExtractionRules` (Android 12+) and
  `fullBackupContent` (Android 11 and lower) exclude every domain from cloud backup and
  device-to-device transfer.
- **Secrets in transit inside the app:** never passed through navigation arguments or
  `rememberSaveable` (saved state can be persisted by the system). Scanned accounts are held
  in an in-memory holder that is wiped on save, cancel, lock and screen exit.
- **Logging:** the code base contains no logging of secrets, QR payloads, passwords or codes.
  Release builds strip all `android.util.Log` calls with R8. `toString()` of every
  secret-bearing type is redacted.
- **Input:** setup-key and password fields disable autocorrect and suggestions
  (`KeyboardType.Password`).
- **Auto-lock** uses `SystemClock.elapsedRealtime()`, so changing the wall clock cannot extend
  the unlocked period. Trips to system pickers get a bounded grace period (2 minutes) so
  that choosing a file does not lock the app.

## Known limitations

1. **Rooted or compromised devices.** While the app is unlocked, the vault key is in process
   memory. Root, a debugger or malicious instrumentation can read it, capture the screen
   despite `FLAG_SECURE`, or use the Keystore as the app. No app can protect secrets on a
   compromised device.
2. **Memory hygiene on the JVM.** Byte arrays are zero-filled, but `String`s (typed setup keys,
   passwords in text fields, decoded QR payloads, Base32 secrets inside the backup JSON) and
   the internal copy inside `SecretKeySpec` cannot be wiped reliably. They become eligible
   for garbage collection quickly but may stay in memory for a while.
3. **App lock disabled.** Without the app lock, anyone with the unlocked phone can open the
   app. Secrets are still encrypted at rest, but the wrapping key is usable without
   authentication.
4. **Removing the device screen lock** with the app lock on makes Android permanently delete
   the auth-bound key. Accounts can then be recovered only from a backup. Export a backup
   before changing device security settings.
5. **Weak biometrics on Android 8–10.** BiometricPrompt cannot combine strong biometrics with
   the device credential on API 26–29. If a weak biometric is used there, the Keystore
   rejects key access and the app asks for the PIN/pattern/password.
6. **Labels are not encrypted.** Issuer, account name, item names, colour, icon and category
   are stored in plaintext in app-private storage (protected by Android's app sandbox and
   file-based encryption). Everything typed into a password-vault item is encrypted.
7. **Bundled ML Kit** includes Google's usage-logging transport component. With no network
   permission it cannot transmit, but its (unexported) components remain in the manifest.
8. **Backup strength** depends on the password. PBKDF2 is not memory-hard; a long passphrase
   is strongly recommended.
9. **Clock.** TOTP depends on the device clock. Without network access, the app can only show
   the clock state and recommend automatic time.
10. **No independent audit** and no testing on a physical device yet (see TEST_REPORT.md).
11. **CSV exports and backup folders** are outside the app's control once written. A CSV is
    plain text; backups are only as strong as their password.
12. **Google Authenticator import** has been verified with generated payloads only, not yet
    with a real export.

## Reporting a vulnerability

Please report security issues privately to the project maintainer instead of opening a
public issue. Include steps to reproduce, the affected version, and the device and Android
version.
