# Authenticator

A privacy-focused, fully offline two-factor authenticator for Android, written in Kotlin
with Jetpack Compose and Material 3. It generates standard TOTP (RFC 6238) and HOTP
(RFC 4226) codes. It has no account system, no server, no ads, no analytics, and no
internet permission.

> This app has **not** been independently security-audited. See [SECURITY.md](SECURITY.md)
> for the design and its limitations.

## Design

The interface follows the supplied UI reference (`Authenticator Reference` case study):
action blue `#1268FF`, soft surface `#E7F3FF`, the rounded Poppins typeface, a blue
"Welcome to Authenticator" header with the search bar inside it, **2FA / Passwords /
Setting** bottom navigation, a side menu, illustrated onboarding with an app-lock prompt,
and the reference's Settings and Backup screens.

These parts of the reference were adapted to the brief's non-negotiable rules:

| Reference | In the app | Why |
|---|---|---|
| Ad banner | Not included | "No advertisements" |
| Backup to Google Drive | Encrypted backup saved through Android's file picker, where Google Drive can be chosen as the location | "No backend", "No internet permission" |
| Lock with an app password | Biometrics or the device PIN/pattern/password | "Use Android's authentication mechanisms instead of a homemade PIN" |
| Language, Enable Auto Fill, More Apps, Log Out | Not included or replaced ("Log Out" → "Lock app") | No translations exist yet; autofill service and store listing not implemented; there are no user accounts to log out of |

## Features

**2FA tab**
- TOTP and HOTP with HMAC-SHA1, SHA-256 and SHA-512, 6 or 8 digits, configurable period
  (5–300 s, default 30) and HOTP counter.
- Add accounts four ways: **Scan QR Code** (CameraX + bundled ML Kit, works offline),
  **Upload Photo** (system photo picker, no storage permission), **Enter Manually**, or
  **Google Authenticator** (reads its "Transfer accounts" QR codes; experimental, see
  Compatibility).
- Confirmation before saving, with duplicate warnings; multi-account review for transfer codes.
- Account cards with the service logo, name, countdown ring (red in the last 5 seconds),
  large code, copy and edit actions. Search, sort orders, favourites, category filters and a
  "2FA Guide" card.
- Edit label, category, colour, icon or logo; resynchronise the HOTP counter; reorder; delete
  (moves to Recently Deleted).
- Reveal a secret key or QR code behind authentication (screenshots blocked, hides after 60 s).

**Passwords tab** (encrypted vault)
- Item types Login, Credit Card, Notes and Identities, chosen in the "Choose Item Type" dialog.
- "Choose a login service" grid with brand logos, "Generate Password", copy buttons that use
  the sensitive clipboard, favourites, and a Category screen with counts.
- Every typed field is encrypted with AES-256-GCM (bound to the item id); only the name is readable.

**Setting tab and security**
- Password (app lock, auto-lock, screenshot protection), Sync & Backup, Recently Deleted,
  Import & Export, Appearance, Categories, Custom order, Clock accuracy, help pages (2FA Guide,
  importing Google Authenticator, sharing with family), Send feedback, Rate & Review, Terms of
  use, Privacy Policy, Security & limitations, Version, and Reset application data.
- App lock enforced by an authentication-bound Android Keystore key; codes hidden as soon as
  the app leaves the foreground; screenshot and recent-apps protection on by default.

**Backup**
- Choose what to include (authenticator codes, logins, cards, notes, identities).
- "Backup to Drive or Files": password-encrypted portable file (AES-256-GCM,
  PBKDF2-HMAC-SHA256 600,000 iterations).
- "Sync & Backup your All Data": keeps an encrypted backup file up to date automatically in a
  folder you choose (for example a Google Drive folder through the system picker).
- "Export CSV" of logins (plain text, behind a warning and authentication), for moving to
  another password manager.
- Restore with a preview, and skip or replace duplicates. "Your Data" lists and deletes the
  files the app created.
- Recently Deleted keeps deleted authenticators and items for 30 days.

## Compatibility

Works with services that offer standard TOTP/HOTP setup codes (`otpauth://`), for example
Google, GitHub, Facebook, Instagram, Discord, Microsoft accounts (where standard TOTP is
offered), Laravel applications (Fortify, Google2FA) and other RFC-compatible services.

The app does **not** support push approvals, passkeys, Steam Guard or other proprietary
systems. Compatibility with any specific service has been checked against the RFC vectors and
an independent implementation, not against live service accounts. See
[TEST_REPORT.md](TEST_REPORT.md).

**Google Authenticator import is experimental.** The `otpauth-migration://` transfer format is
read according to its publicly documented protocol-buffer layout and tested with generated
payloads. It has not yet been tested against an export from a real Google Authenticator
installation. Unsupported entries (such as MD5) are skipped and reported, never half-imported.

Service logos come from [Simple Icons](https://simpleicons.org) (CC0). They are trademarks of
their owners and are shown only to identify services. Brands that Simple Icons does not
distribute (for example Microsoft, LinkedIn, Amazon or Slack) appear as letter avatars.

## Requirements

| | |
|---|---|
| Android | 8.0 (API 26) or newer; target API 36 |
| Build JDK | 17 or newer (Android Studio's bundled JBR 21 works) |
| Android SDK | Platform 36, Build-Tools 36.x |
| Gradle | 8.14.3 via the included wrapper |
| Android Gradle Plugin | 8.13.1 |
| Kotlin | 2.2.20 |

## Project layout

```
app/src/main/java/com/example/authenticator/
├── core/crypto        OTP engine: TOTP, HOTP, Base32, otpauth parser (pure Kotlin + JCA)
├── core/security      Keystore, AES-GCM, vault key, backup crypto, biometrics, app lock
├── core/utils         Clock, shared ticker, secure clipboard, QR renderer
├── data               Room (entities, DAOs, migrations), DataStore, repositories, backup codec
├── domain             Models, repository interfaces, use cases
├── features           home, onboarding, scanner, account, backup, settings, lockscreen
├── navigation         Type-safe routes, NavHost, root gate
├── di                 Hilt modules
└── ui                 Theme and shared components
```

See [docs/PLAN.md](docs/PLAN.md) for the architecture and
[docs/IMPLEMENTATION_REPORT.md](docs/IMPLEMENTATION_REPORT.md) for the final report.

The website (authenticator.salidumay.com) lives next to the app:

```
web/        source of the site: HTML, CSS, Three.js scene, build and test scripts (Vite)
blender/    Blender sources of the 3D assets, environment bake, poster renders
site/       built website, generated by `cd web && npm run build`; deploy/publish.sh uploads it
deploy/     nginx vhost and publish script
```

See [web/README.md](web/README.md), [blender/README.md](blender/README.md) and
[docs/REDESIGN_3D_REPORT.md](docs/REDESIGN_3D_REPORT.md).

## Building

Open the folder in Android Studio, or use the command line. The first build downloads
dependencies; after that, the app itself never needs network access.

```bash
# Windows: use gradlew.bat
./gradlew :app:assembleDebug          # debug APK → app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest      # JVM + Robolectric unit tests
./gradlew :app:lintDebug              # Android lint
./gradlew :app:connectedDebugAndroidTest   # instrumented tests (device or emulator required)
```

Prebuilt outputs from the last verified build are in `dist/`:

| File | Purpose |
|---|---|
| `authenticator-1.0.0-debug.apk` | Installable debug build (package `com.example.authenticator.debug`) |
| `authenticator-1.0.0-release-unsigned.apk` | R8-minified release build, unsigned |
| `authenticator-1.0.0-release-unsigned.aab` | Release App Bundle, unsigned |

Install the debug APK with `adb install dist/authenticator-1.0.0-debug.apk`, or copy it to
the phone and open it (allow installs from that source when Android asks).

## Release build and signing

1. **Application ID:** `com.salidumay.authenticator` (set 23 December 2026, permanent). The
   Kotlin `namespace` stays `com.example.authenticator`; it is internal and never shown to
   users or Google Play. The backup format string `com.example.authenticator.backup` is a file
   format identifier, not the package, and must not change or old backups stop restoring.
2. **Release key:** `C:\Users\USER\signing-keys\authenticator-release.jks`, alias
   `authenticator`, RSA 4096, valid until 2056, certificate SHA-256
   `40:6C:DB:91:E4:C3:B3:95:B7:E5:3B:2B:12:F3:92:5A:64:20:F5:A1:20:F0:0D:70:32:43:87:97:97:6B:66:BC`.
   Its password is in `keystore.properties`. Keep offline backups of both files: every update
   to the APK on the website must be signed with this key, and losing it means people who
   installed the app can never receive another update. To create a key from scratch:

   ```bash
   keytool -genkeypair -v -keystore release.jks -storetype PKCS12 -alias release \
     -keyalg RSA -keysize 4096 -validity 10950
   ```

3. **Provide the signing values** without committing them, using either:

   - a `keystore.properties` file in the project root (already in `.gitignore`):

     ```properties
     storeFile=release.jks
     storePassword=…
     keyAlias=release
     keyPassword=…
     ```

   - or environment variables `AUTH_RELEASE_STORE_FILE`, `AUTH_RELEASE_STORE_PASSWORD`,
     `AUTH_RELEASE_KEY_ALIAS`, `AUTH_RELEASE_KEY_PASSWORD`.

4. **Build:**

   ```bash
   ./gradlew :app:assembleRelease   # signed APK → app/build/outputs/apk/release/app-release.apk
   ./gradlew :app:bundleRelease     # signed AAB → app/build/outputs/bundle/release/app-release.aab
   ```

   Without signing values, Gradle produces `app-release-unsigned.apk` and an unsigned AAB.
   Sign those yourself with `apksigner` (APK) or `jarsigner` (AAB), or let Play App Signing
   manage the app signing key.

5. **Verify:** `apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk`.

Release builds use R8 with resource shrinking and strip `android.util.Log` calls.

## Using the app

1. **First launch:** swipe through the three onboarding pages, then choose **Use Password**
   (locks the app with your phone's screen lock or fingerprint) or **Skip**.
2. **Add an authenticator:** on the **2FA** tab tap **+**, then choose:
   - **Scan QR Code:** point the camera at the setup QR code on the service's 2FA page.
   - **Upload Photo:** pick a screenshot of the setup QR code.
   - **Enter Manually:** type the key shown by the service (leave SHA1, 6 digits and 30 s
     unless the service says otherwise).
   - **Google Authenticator:** in Google Authenticator open *Transfer accounts → Export
     accounts* and scan the code it shows.
   Check the details and add the account, then enter the current code on the service's website.
3. **Use a code:** tap a card or its copy button. The clipboard is cleared after 30 seconds.
   For counter-based (HOTP) accounts, tap ↻ for the next code.
4. **Save a password:** on the **Passwords** tab tap **+** → Login → pick the service (or
   *New Log in*) → fill in the form → **Save**. Credit cards, notes and identities work the same way.
5. **Back up:** **Setting → Sync & Backup** → choose what to include → **Backup to Drive or
   Files**, or turn on **Sync & Backup your All Data** and pick a folder. Keep the password
   safe; you need it to restore. Also keep each service's recovery codes.
6. **Restore:** **Setting → Import & Export → Choose backup file** → enter the password →
   review → choose what happens to duplicates → **Restore**.
7. **Undo a delete:** **Setting → Recently Deleted** → Restore (within 30 days).
8. **Time problems:** if codes are rejected, open **Setting → Clock accuracy** and turn on
   automatic date & time in Android settings.

## Documentation

| Document | Contents |
|---|---|
| [docs/PLAN.md](docs/PLAN.md) | Implementation plan, architecture, schema, security design |
| [TASKS.md](TASKS.md) | Phase checklist |
| [SECURITY.md](SECURITY.md) | Threat model, cryptography, limitations, reporting |
| [PRIVACY_POLICY.md](PRIVACY_POLICY.md) | Privacy policy |
| [deploy/DEPLOYMENT.md](deploy/DEPLOYMENT.md) | Website and APK downloads at authenticator.salidumay.com: server layout, DNS/TLS, publishing, rollback |
| [TEST_REPORT.md](TEST_REPORT.md) | Test results, on-device verification, pending manual checks |
| [docs/IMPLEMENTATION_REPORT.md](docs/IMPLEMENTATION_REPORT.md) | Final implementation report |
| [plan.md](plan.md) | Original project brief |
