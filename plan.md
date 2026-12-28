# PROJECT INSTRUCTIONS

Develop a complete native Android authenticator application using Kotlin. The application must generate time-based and counter-based one-time passwords compatible with standard two-factor authentication services.

The application should be privacy-focused, entirely offline, lightweight, and free from advertisements.

## 1. Non-negotiable requirements

- Use native Kotlin, not Flutter or React Native.
- Use Jetpack Compose and Material 3.
- Use MVVM architecture.
- No advertisements.
- No backend server.
- No Firebase.
- No analytics or tracking.
- No user registration.
- No internet permission.
- All account secrets must be encrypted locally.
- All core features must work in airplane mode.
- Do not implement custom cryptographic primitives.

## 2. Technology stack

| Component | Technology |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose |
| Design system | Material 3 |
| Database | Room |
| Preferences | DataStore |
| Architecture | MVVM |
| State management | StateFlow |
| Dependency injection | Hilt |
| Camera | CameraX |
| QR scanner | Bundled ML Kit Barcode Scanning |
| Cryptography | Java Cryptography Architecture |
| Key protection | Android Keystore |
| Biometrics | AndroidX Biometric |
| File handling | Storage Access Framework |
| Testing | JUnit and Compose UI Testing |

Use compatible stable dependency versions and manage them using the Gradle version catalog.

## 3. Core authentication engine

Implement the following standards:

- RFC 6238 — TOTP
- RFC 4226 — HOTP
- RFC 4648 — Base32 encoding

Support the following configurations:

- HMAC-SHA1
- HMAC-SHA256
- HMAC-SHA512
- Six-digit OTP
- Eight-digit OTP
- Configurable TOTP period, defaulting to 30 seconds
- Configurable HOTP counter

The engine must:

- Generate OTPs locally.
- Use Unix time for TOTP computation.
- Decode Base32 secrets correctly.
- Perform dynamic truncation.
- Preserve leading zeroes in OTP codes.
- Use 64-bit time and counter values.
- Regenerate TOTP codes at the correct time boundary.
- Recalculate immediately when the application resumes.
- Handle device clock changes.
- Increment HOTP counters only through an explicit user action.
- Persist HOTP counter changes atomically.
- Never increment HOTP counters during UI recomposition.

Keep the OTP generation engine independent of Android UI components so that it can be unit-tested.

## 4. Project architecture

Organize the project into the following packages:

```text
app/
└── src/main/java/com/example/authenticator/
    ├── core/
    │   ├── crypto/
    │   │   ├── TotpGenerator.kt
    │   │   ├── HotpGenerator.kt
    │   │   ├── Base32Decoder.kt
    │   │   └── OtpAuthUriParser.kt
    │   ├── security/
    │   │   ├── KeyStoreManager.kt
    │   │   ├── EncryptionManager.kt
    │   │   └── BiometricManager.kt
    │   └── utils/
    ├── data/
    │   ├── local/
    │   │   ├── entity/
    │   │   ├── dao/
    │   │   └── AuthenticatorDatabase.kt
    │   └── repository/
    ├── domain/
    │   ├── model/
    │   ├── repository/
    │   └── usecase/
    ├── features/
    │   ├── home/
    │   ├── onboarding/
    │   ├── scanner/
    │   ├── account/
    │   ├── backup/
    │   ├── settings/
    │   └── lockscreen/
    ├── navigation/
    ├── di/
    └── ui/
        ├── components/
        └── theme/
```

Follow separation of concerns. Composable functions should not directly access the database or perform cryptographic operations.

## 5. Database structure

Create an Account entity containing:

- id: UUID
- issuer: String
- accountName: String
- encryptedSecret: ByteArray
- encryptionIv: ByteArray
- otpType: TOTP or HOTP
- algorithm: SHA1, SHA256, or SHA512
- digits: Integer
- period: Integer
- counter: Long
- categoryId: nullable UUID
- color: String
- icon: String
- isFavorite: Boolean
- sortOrder: Integer
- createdAt: Long
- updatedAt: Long

Create a Category entity containing:

- id
- name
- color
- sortOrder

Do not persist generated OTP codes or decrypted secret keys.

## 6. Application screens

### A. Onboarding

- Application logo.
- Brief explanation of offline authentication.
- Configure biometric or device credential protection.
- Explain the importance of encrypted backups.
- Continue to the home screen.

### B. Home screen

- Search bar.
- Account category filters.
- Favorite accounts.
- List of registered authenticator accounts.
- Service icon.
- Issuer and account name.
- Large, readable OTP code.
- Circular expiration countdown.
- Copy-to-clipboard functionality.
- Floating add-account button.
- Account sorting.

Use a warning color during the final five seconds of a TOTP interval.

Use a shared lifecycle-aware timer instead of creating independent timers for each account.

### C. Add account screen

Provide three options:

1. Scan QR code.
2. Import QR code from an image.
3. Manually enter a setup key.

The manual entry form must include:

- Account name
- Issuer
- Secret key
- OTP type
- Algorithm
- Number of digits
- Time interval or starting counter

Validate all inputs before saving.

### D. QR scanner

- Use CameraX and bundled ML Kit.
- Provide a visible scanning frame.
- Support flashlight controls.
- Handle camera permission denial.
- Prevent duplicate scan processing.
- Decode standard otpauth URIs.
- Display an account confirmation screen before saving.
- Never upload QR images or store camera frames.
- Reject malformed or unsupported QR formats safely.

### E. Account management

Allow users to:

- Edit account labels and metadata.
- Change categories.
- Customize icons and colors.
- Mark accounts as favorites.
- Change sort order.
- Delete accounts with confirmation.

Require authentication before revealing an existing secret or exporting its QR code.

### F. Backup and restore

- Export accounts into a password-encrypted backup file.
- Import encrypted backup files.
- Preview accounts before restoring.
- Detect duplicate accounts.
- Allow users to skip or replace duplicates.
- Restore all OTP configurations, categories, and ordering.

Use authenticated encryption with AES-256-GCM and a vetted password-based key derivation function.

Store the backup format version, KDF parameters, random salt, and nonce in the file header. Authenticate the header and validate parameters before processing.

Backup files must be portable across Android devices. Do not encrypt portable backups exclusively with a device-bound Keystore key.

Do not export plaintext secrets by default.

### G. Settings

Include:

- Light, dark, and system themes.
- Biometric authentication.
- Automatic locking timeout.
- Screenshot protection.
- Account sorting preferences.
- Backup and restore.
- Clock accuracy information.
- Privacy policy.
- Application version.
- Reset application data.

### H. Lock screen

Support:

- Fingerprint authentication.
- Supported biometric authentication.
- Android device credential fallback.
- Automatic lock when returning after the configured timeout.
- Immediate concealment of OTP codes when the app goes into the background.

Use Android's authentication mechanisms instead of implementing a homemade PIN storage system.

## 7. Security requirements

Security is more important than additional features.

Implement the following:

- AES-256-GCM encryption for stored account secrets.
- Android Keystore-protected encryption keys.
- Unique random nonce for every encryption operation.
- Authentication-bound key access appropriate to the supported Android versions.
- Sensitive clipboard handling.
- Screenshot and recent-app preview protection.
- Exclusion of secret-bearing files from automatic Android backups.
- No logging of secrets, QR payloads, backup passwords, or OTP codes.
- No unnecessary Android permissions.
- No unprotected exported application components.
- Minimal lifetime of decrypted secrets in memory.
- Safe handling of Keystore invalidation and authentication errors.

Never hardcode encryption keys, automatically erase inaccessible accounts, or silently replace a missing encryption key.

Document the limitations of protection on rooted or compromised devices.

## 8. UI and visual design

Create an original, modern, minimalist interface.

Design characteristics:

- Material 3 design principles.
- Teal or emerald primary accent.
- Clean typography.
- Rounded account cards.
- Prominent monospaced authentication codes.
- Circular countdown indicators.
- Consistent line icons.
- Smooth, subtle animations.
- Dynamic light and dark themes.
- Accessible contrast and touch targets.

Avoid unnecessary decorative elements and excessive gradients.

The design should prioritize quickly locating and copying authentication codes.

## 9. Compatibility

Support standard TOTP provisioning used by services such as:

- Google
- GitHub
- Facebook
- Instagram
- Discord
- Microsoft accounts where standard TOTP is offered
- Laravel-based applications
- Other RFC-compatible authentication services

Do not assume proprietary push-based approvals, passkeys, Steam Guard, or proprietary token systems use standard TOTP.

Treat proprietary migration QR formats as separate optional integrations. Do not claim compatibility until tested.

## 10. Testing requirements

Implement automated tests for:

- Official RFC 6238 TOTP test vectors.
- All supported TOTP hash algorithms.
- Official RFC 4226 HOTP test vectors.
- Base32 decoding.
- OTP leading zeroes.
- OTP interval boundaries.
- Timestamps beyond 2038.
- HOTP counter persistence.
- QR URI parsing.
- Malformed QR codes.
- Duplicate accounts.
- Encryption and decryption.
- Tampered ciphertext rejection.
- Incorrect backup passwords.
- Corrupted backup files.
- Cross-device backup restoration.
- App locking and background behavior.
- Database migrations.

Test on a physical Android device and compare generated codes with an established authenticator using disposable test secrets.

Confirm that the installed application works in airplane mode, including QR scanning.

## 11. Implementation workflow

Before coding:

1. Inspect the existing project directory.
2. Identify installed Android SDK and Gradle versions.
3. Create a detailed PLAN.md.
4. Create a TASKS.md checklist.
5. Establish the database schema and security architecture.

Implement the project in phases:

### Phase 1: Foundation
- Initialize Android project.
- Configure dependencies.
- Establish project architecture.
- Implement OTP engine.
- Complete RFC test vectors.

### Phase 2: Secure persistence
- Implement Room database.
- Implement Keystore and encryption.
- Implement account repository.

### Phase 3: Account management
- Build home screen.
- Implement manual account creation.
- Implement QR scanner and URI parser.
- Implement editing, deletion, search, and sorting.

### Phase 4: Security
- Implement biometric protection.
- Implement automatic locking.
- Implement screenshot protection.
- Verify sensitive data handling.

### Phase 5: Backup
- Implement encrypted export.
- Implement encrypted import.
- Test backup recovery on another device.

### Phase 6: Quality assurance
- Run unit tests.
- Run lint checks.
- Run instrumentation tests.
- Inspect permissions and dependencies.
- Fix build errors and UI issues.

### Phase 7: Release
- Generate installable debug APK.
- Configure release build and signing instructions.
- Document installation and usage.
- Produce a final implementation report.

Update TASKS.md after each completed phase.

## 12. Final deliverables

Produce:

- Complete Android Studio project.
- PLAN.md.
- TASKS.md.
- README.md.
- SECURITY.md.
- TEST_REPORT.md.
- PRIVACY_POLICY.md.
- Installable debug APK.
- Release APK/AAB build instructions.

Do not stop after creating a mockup or project skeleton. Implement working functionality, run tests, build the application, and resolve errors.

Do not describe the application as production-secure or security-audited unless an independent audit has actually been performed.

Begin implementation now.

UI reference: C:\Users\USER\Downloads\Authenticator Reference