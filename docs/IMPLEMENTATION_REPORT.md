# Final Implementation Report

## Revision: following the UI reference

The first version used its own teal design and only loosely borrowed from the supplied
reference. Without asking, it treated the brief's "teal or emerald accent / original
interface" lines as overriding the reference. After review, the UI was rebuilt to follow the
reference as is:

- Palette and type from the reference's "Typography & colour" sheet (action blue `#1268FF`,
  soft surface `#E7F3FF`, white, dark text, rounded Poppins).
- Screens rebuilt to the reference: illustrated onboarding with the "Lock Authenticator with
  Password" prompt; 2FA home with header, search, 2FA Guide card and Authentications cards;
  four-option add dialog; bottom navigation (2FA / Passwords / Setting); side menu; Passwords
  tab with Category / Favorite tiles and Sync & Backup card; Choose Item Type; service grid;
  login form; Category screen; Settings list; Backup and Your Data screens; Rate Us dialog.
- New functionality the reference requires: an encrypted password vault (four item types),
  brand logos, Google Authenticator transfer import (experimental), automatic encrypted
  backups to a chosen folder, data selection for backups, CSV export of logins, Recently
  Deleted, and help pages.
- Adapted to the brief's non-negotiable rules: no ads; "Backup to Google Drive" uses the
  system file picker (Drive selectable) instead of a network API; the app lock uses Android's
  authentication instead of an app password. Language, Auto Fill and More Apps were not built
  (see README "Design").

## Outcome

A complete native Android authenticator (Kotlin, Jetpack Compose, Material 3, MVVM, Hilt,
Room, DataStore, CameraX, bundled ML Kit, AndroidX Biometric, Storage Access Framework)
covering every screen and requirement in the brief:

- It builds: debug APK, R8-minified release APK and AAB.
- 152 unit tests and 9 instrumented tests pass, and lint reports no errors.
- It was exercised end to end on an Android 16 emulator, including airplane mode, the app
  lock with a real device credential, and a full backup and restore cycle.

It has **not** been independently audited, nor tested on a physical device. See
TEST_REPORT.md for the remaining manual checks.

## What was built

| Area | Implementation |
|---|---|
| OTP engine | `core/crypto`: RFC 6238 TOTP, RFC 4226 HOTP, RFC 4648 Base32 codec, strict `otpauth://` parser and builder. Pure Kotlin with JCA; no Android dependency |
| Secure storage | Envelope encryption: Keystore-wrapped vault key → AES-256-GCM per secret, account id as AAD. Auth-bound wrapping key when the app lock is on. Recovery states instead of data loss |
| Persistence | Room v2 (accounts, categories) with an explicit 1→2 migration and no destructive fallback; DataStore for preferences |
| Home | Search, category chips, favourites section, account cards with monospaced codes, a shared lifecycle-aware ticker, countdown rings with a 5-second warning, copy, sort menu, FAB with three add options |
| Add account | QR scanner (frame overlay, torch, permission states, duplicate-scan guard), QR import from image, manual entry with validation, confirmation screen with duplicate warning |
| Manage | Edit label, category, colour, icon and favourite; HOTP counter resync; reveal key and QR behind authentication; accessible reorder; delete with confirmation; category management |
| Security | BiometricPrompt app lock, auto-lock timeouts, concealment on pause, `FLAG_SECURE` and recents protection, sensitive clipboard with auto-clear, manifest hardening, no network permission |
| Backup | Password-encrypted portable format with an authenticated header, preview, duplicate skip/replace, restoration of categories and order |
| Settings | Theme, dynamic colour, app lock, auto-lock, screenshot protection, sort order, categories, backup, clock accuracy, privacy policy, security limitations, version, reset |

## Notable design decisions

1. **Envelope encryption instead of encrypting each secret directly with a Keystore key.**
   Codes refresh every second. An authentication-bound Keystore key cannot be used for every
   decryption without constant prompts, so the vault key is unwrapped once per unlocked
   session. Plaintext secrets still live only for one HMAC computation. Switching the app lock
   on or off re-wraps one key instead of re-encrypting every row, and each switch is verified
   before the old key is deleted.
2. **The app-lock state is derived from the wrapped key** (`authBound` flag), not from a
   preference, so the UI can never claim a protection the Keystore does not enforce.
3. **PBKDF2-HMAC-SHA256 (600,000 iterations)** for backups. It is in the platform JCA on
   every supported Android version and is a vetted KDF. Argon2 would need a third-party
   native or slow pure-Java implementation.
4. **minSdk 26.** It gives `PBKDF2WithHmacSHA256`, `java.time` and adaptive icons, with
   version-specific Keystore and BiometricPrompt code paths for API 26–29 and API 30+.
5. **Secrets never enter navigation arguments or saved state.** Scanned data goes through an
   in-memory holder that is wiped on lock. ViewModels holding a revealed secret or a decrypted
   backup preview clear themselves when the vault locks.
6. **No brand logos.** Service avatars use letters or generic icons, avoiding trademark issues
   and remote image loading.
7. **Single shared ticker** (`OtpTicker`, `WhileSubscribed(0)` with replay expiry). It stops in
   the background and emits fresh time immediately on resume. Codes are cached per time step.

## Deviations from the brief

| Brief | Implementation | Reason |
|---|---|---|
| `PLAN.md` in the project root | `docs/PLAN.md` | On Windows `PLAN.md` and the existing `plan.md` (the brief) are the same file; writing the plan there would have overwritten the brief |
| `core/security/BiometricManager.kt` | File present; class named `AppBiometricManager` | Avoids clashing with `androidx.biometric.BiometricManager` |
| Database migrations | Schema v2 adds an `(issuer, accountName)` index; v1 was the initial development schema | Gives a real, tested migration path and the infrastructure for future schema changes |
| Proprietary migration QR formats | Google Authenticator transfer import, labelled experimental | Required by the reference's "Google Authenticator" option; verified with generated payloads only, so compatibility is not claimed |
| Plaintext export | CSV of logins only, opt-in behind a warning and authentication; never 2FA secrets | Required by the reference's "Export CSV"; the brief only forbids plaintext export *by default* |
| "Teal or emerald primary accent" | Reference blue `#1268FF` | The user asked to follow the UI reference as is |
| Monospaced codes | Poppins with tabular figures | Matches the reference's "Distinct code digits" while keeping equal-width digits |

## Verified on the emulator

Onboarding, manual entry, codes matching an independent implementation, airplane mode cold
start, offline QR image import with bundled ML Kit, app lock with an auth-bound key and device
PIN, `FLAG_SECURE`, encrypted export through SAF, reset followed by restore into a fresh vault,
HOTP increment and persistence across process death, and back-stack preservation across lock
and unlock.

## Known issues and follow-ups

- Physical-device testing and comparison with an established authenticator are still to do
  (TEST_REPORT.md lists the steps).
- `applicationId` is `com.example.authenticator`. Change it before publishing.
- UI strings are in Kotlin, not string resources. Move them to `strings.xml` before localising.
- Release APK is about 24 MB because the bundled ML Kit model ships for four ABIs. The AAB
  delivers only the device's ABI. ABI splits could shrink side-loaded APKs.
- Optional future work: import from other authenticators' export formats (after testing them),
  an Argon2id KDF option, drag-and-drop reordering in addition to the accessible buttons, and
  a home-screen widget.
