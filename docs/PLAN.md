# Implementation Plan — Offline Authenticator for Android

> The original project brief lives in `/plan.md` (repository root). On Windows file
> systems `PLAN.md` and `plan.md` are the same path, so this implementation plan is
> kept in `docs/PLAN.md` to avoid overwriting the brief.

## 0. Environment inspection (done before coding)

| Item | Found |
|---|---|
| OS | Windows 11 Pro |
| JDK | OpenJDK 21.0.9 (Android Studio JBR) |
| Android SDK | `%LOCALAPPDATA%\Android\Sdk` — platforms 31, 33–36, 36.1, 37; build-tools up to 36.1.0 |
| Gradle | 8.14.3 and 9.6.0 present in the wrapper cache |
| Emulator | AVD `Medium_Phone_API_36.1`, system images API 30/33/34/36 |
| Project directory | Empty except for the brief |

### Toolchain decision

| Component | Version | Reason |
|---|---|---|
| Gradle | 8.14.3 | Cached locally, supported by AGP 8.13 |
| Android Gradle Plugin | 8.13.1 | Cached locally; mature AGP 8 DSL (AGP 9 changes the Kotlin/DSL model) |
| Kotlin | 2.2.20 | Cached locally, Compose compiler plugin bundled |
| KSP | 2.2.20-2.0.4 | Matches Kotlin 2.2.20 |
| compileSdk / targetSdk | 36 | Installed; required by current AndroidX |
| minSdk | 26 (Android 8.0) | `PBKDF2WithHmacSHA256`, adaptive icons, Keystore AES-GCM |

All library versions are pinned in `gradle/libs.versions.toml`.

## 1. Architecture

MVVM with a clean separation between layers:

```
UI (Compose screens)  ──observes──▶  ViewModel (StateFlow)
                                         │ calls
                                         ▼
                                   Use cases (domain)
                                         │ depend on interfaces
                                         ▼
               Repositories (data) ── Room / DataStore / SAF
                         │
                         ▼
          Security core (Keystore, AES-GCM, vault, backup crypto)
          OTP engine (pure Kotlin/JCA, no Android dependency)
```

Rules:

* Composables never touch Room, DataStore or crypto. They receive immutable UI state
  and emit events.
* ViewModels orchestrate use cases; they do not hold decrypted secrets beyond the
  operation that needs them.
* `core/crypto` (TOTP/HOTP/Base32/otpauth parser) is plain Kotlin + `javax.crypto`
  and is fully unit-tested on the JVM.
* Hilt wires everything; Android-specific security classes sit behind interfaces so
  the logic can be tested with fakes.

## 2. Package layout

```
com.example.authenticator
├── core/crypto        TotpGenerator, HotpGenerator, Base32Decoder, OtpAuthUriParser, OtpParameters
├── core/security      KeyStoreManager, EncryptionManager, VaultManager, BackupCrypto,
│                      BiometricManager (AppBiometricManager), AppLockManager
├── core/utils         Clock/TimeProvider, OtpTicker, SecureClipboard, ByteArray wiping, formatting
├── data/local         Room entities, DAOs, converters, AuthenticatorDatabase (+ migrations)
├── data/backup        Backup payload (kotlinx.serialization) + mapping
├── data/repository    AccountRepositoryImpl, CategoryRepositoryImpl, SettingsRepositoryImpl, BackupRepositoryImpl
├── domain/model       Account, Category, AppSettings, backup preview models
├── domain/repository  Repository interfaces, SecretProtector
├── domain/usecase     Generate OTP, add/validate account, HOTP increment, duplicates, backup, sorting
├── features/*         home, onboarding, scanner, account, backup, settings, lockscreen
├── navigation         Type-safe routes and NavHost
├── di                 Hilt modules
└── ui                 theme + reusable components
```

> **Revision note:** the UI was later rebuilt to follow the supplied UI reference (blue palette,
> 2FA / Passwords / Setting navigation, encrypted password vault, automatic backups). Schema
> version 3 adds `accounts.deletedAt` (Recently Deleted) and the `vault_items` table: id, type,
> title, serviceIcon, encryptedData + encryptionIv (AES-256-GCM, AAD `vault-item:<id>`),
> isFavorite, createdAt, updatedAt, deletedAt. See IMPLEMENTATION_REPORT.md.

## 3. Database schema (Room, version 2)

`accounts`

| Column | Type | Notes |
|---|---|---|
| id | TEXT (UUID) PK | Also used as AES-GCM associated data |
| issuer | TEXT | |
| accountName | TEXT | |
| encryptedSecret | BLOB | AES-256-GCM ciphertext + tag |
| encryptionIv | BLOB | 96-bit random nonce |
| otpType | TEXT | `TOTP` / `HOTP` |
| algorithm | TEXT | `SHA1` / `SHA256` / `SHA512` |
| digits | INTEGER | 6 or 8 |
| period | INTEGER | TOTP step in seconds (default 30) |
| counter | INTEGER (64-bit) | HOTP moving factor |
| categoryId | TEXT (UUID) NULL | FK → categories.id, `ON DELETE SET NULL` |
| color | TEXT | `#RRGGBB` |
| icon | TEXT | Generic icon key |
| isFavorite | INTEGER | |
| sortOrder | INTEGER | Custom ordering |
| createdAt / updatedAt | INTEGER | Unix millis |

Indices: `categoryId`, `(issuer, accountName)` (added in v2).

`categories`: id (TEXT UUID PK), name, color, sortOrder.

Generated codes and decrypted secrets are never persisted.

Migration `1 → 2` adds the `(issuer, accountName)` index used by duplicate detection.
Schema JSON files are exported to `app/schemas` and verified by migration tests.

## 4. Security architecture

### 4.1 Key hierarchy (envelope encryption)

```
Android Keystore key  "vault_wrap_v1" / "vault_wrap_auth_v1"   (AES-256-GCM, non-exportable,
        │                                                      StrongBox when available)
        │ wraps (AES-GCM, random IV, AAD = "authenticator-vault-key-v1")
        ▼
Vault key (VK) — 256-bit random AES key, stored only in wrapped form in
        noBackupFilesDir/vault/vault.key (AtomicFile)
        │ encrypts (AES-256-GCM, fresh 96-bit random nonce, AAD = "account:" + id)
        ▼
Account secrets in Room (encryptedSecret + encryptionIv)
```

* **App lock off:** the wrapping key has no user-authentication requirement. VK is
  unwrapped at start-up and wiped when the app goes to the background.
* **App lock on:** VK is re-wrapped with an *authentication-bound* Keystore key:
  * API 30+: `setUserAuthenticationParameters(30 s, BIOMETRIC_STRONG | DEVICE_CREDENTIAL)`
  * API 26–29: `setUserAuthenticationValidityDurationSeconds(30)`
  The Keystore refuses to unwrap VK unless the user authenticated within the
  window. VK lives in memory only while the app is unlocked and is zeroed on lock.
* Switching lock on/off re-wraps VK only (no record re-encryption). The new wrap is
  verified (unwrap round-trip) before the old key is deleted.
* Each OTP computation decrypts one secret, computes the HMAC and zero-fills the
  plaintext immediately.

### 4.2 Failure handling

| Condition | Behaviour |
|---|---|
| Wrapped VK present but Keystore key missing | Recovery screen (`KeyMissing`) |
| `KeyPermanentlyInvalidatedException` (e.g. screen lock removed) | Recovery screen (`KeyInvalidated`) |
| Accounts present but no wrapped VK | Recovery screen (`KeyMissing`) |
| `UserNotAuthenticatedException` | Re-prompt the user |
| GCM tag failure | Recovery screen (`Corrupted`) |

Data is never erased automatically and keys are never silently regenerated. The
user explicitly chooses "Reset and restore from backup" or "Reset app".

### 4.3 App lock & privacy

* `BiometricPrompt` with strong biometrics or device credential (API 30+); weak
  biometric + device credential on API 26–29 (Keystore still enforces that the
  authentication produced a valid auth token).
* Auto-lock timeout measured with `SystemClock.elapsedRealtime()` (immune to wall-clock
  changes): Immediately, 30 s, 1 min, 5 min, 15 min.
* Codes are concealed in `onPause`; `FLAG_SECURE` (default on) blocks screenshots and
  recent-apps previews; `setRecentsScreenshotEnabled(false)` on API 33+.
* Revealing a secret/QR or exporting a backup requires a fresh authentication and
  forces `FLAG_SECURE` while visible.
* Clipboard: `EXTRA_IS_SENSITIVE`, auto-clear after 30 s if still ours.
* Secrets never pass through navigation arguments or `rememberSaveable` (no
  persisted saved-state). Scanned accounts are held in an in-memory holder that is
  wiped on save, cancel or lock.

### 4.4 Backup format (portable, password based)

```
offset  size  field
0       4     magic "OTPB"
4       1     format version (1)
5       1     KDF id (1 = PBKDF2-HMAC-SHA256)
6       4     iterations (big endian, default 600 000; accepted 100 000 – 5 000 000)
10      1     salt length (16 – 64)
11      n     salt (random, 16 bytes when exporting)
11+n    1     nonce length (must be 12)
12+n    12    nonce (random)
24+n    …     AES-256-GCM ciphertext + 128-bit tag of a UTF-8 JSON payload
```

* The whole header is the GCM associated data, so any header change fails
  authentication.
* Parameters are validated **before** running the KDF (prevents DoS with huge
  iteration counts). File size limit 8 MiB.
* The key is derived only from the password, so files restore on any device.
* Wrong password and tampering both surface as "incorrect password or damaged file".

### 4.5 Manifest hardening

* Only `CAMERA` permission. `INTERNET`/`ACCESS_NETWORK_STATE` that libraries merge
  in are removed with `tools:node="remove"`.
* `allowBackup="false"`, `fullBackupContent` and `dataExtractionRules` exclude every
  domain (cloud backup and device transfer).
* Only the launcher activity is exported.
* Release builds: R8 + resource shrinking, `android.util.Log` calls stripped.

## 5. OTP engine

* RFC 4226 HOTP: HMAC over the 8-byte big-endian counter, dynamic truncation,
  `mod 10^digits`, zero-padded.
* RFC 6238 TOTP: `T = floor(unixSeconds / period)` with 64-bit `Math.floorDiv`.
* HMAC-SHA1/256/512 via `javax.crypto.Mac`. No custom primitives.
* RFC 4648 Base32 decoder: case-insensitive, ignores spaces/hyphens, optional
  padding, rejects invalid characters.
* `otpauth://` parser: totp/hotp, label `Issuer:Account`, `secret`, `issuer`,
  `algorithm`, `digits`, `period`, `counter`; strict validation; migration URIs and
  proprietary types rejected with explicit errors; the `image` parameter is ignored.

## 6. Timer model

A single `OtpTicker` (application singleton) emits the wall-clock time aligned to the
next second boundary. It is collected through `collectAsStateWithLifecycle`, so it
stops in the background and emits immediately on resume. Codes are cached per
`(account, time step)` and recomputed only when the step changes. Clock changes take
effect on the next tick (≤ 1 s), and `ACTION_TIME_CHANGED` triggers an immediate tick.

HOTP counters change only from an explicit "next code" button. The increment is a
single `UPDATE … SET counter = counter + 1` inside a Room transaction.

## 7. Screens

Onboarding (3 pages) · Home (search, category chips, favourites section, account
cards with countdown ring, copy, FAB → add sheet, sort menu) · Scanner (CameraX +
bundled ML Kit, frame overlay, torch, permission handling) · Import from image ·
Manual entry · Confirm account · Edit account (metadata, category, colour, icon,
favourite, counter, reveal secret/QR, delete) · Reorder · Categories · Backup &
restore · Settings · Clock information · Privacy policy · Lock screen · Recovery.

## 8. Testing strategy

* JVM unit tests: RFC 6238/4226 vectors, all algorithms, Base32, leading zeros,
  boundaries, post-2038 timestamps, URI parsing (valid and malformed), AES-GCM
  tamper detection, backup crypto (wrong password, corrupted, header tampering,
  oversized parameters, cross-device), duplicate detection, vault state machine,
  auto-lock policy.
* Robolectric: Room DAO (HOTP counter persistence and concurrency), migrations
  1→2 via `MigrationTestHelper`, Compose UI tests of key components.
* Instrumented (emulator): real Android Keystore encryption/tamper tests.
* Manual: physical device comparison against an established authenticator,
  airplane-mode run (procedure documented in TEST_REPORT.md).

## 9. Phases

See `TASKS.md` for the live checklist.
