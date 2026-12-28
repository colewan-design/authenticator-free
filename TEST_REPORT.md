# Test Report

_Build: 1.0.0 (versionCode 1) · Date: 23 December 2026_

## Summary

| Suite | Environment | Tests | Result |
|---|---|---|---|
| JVM + Robolectric unit tests (`testDebugUnitTest`) | Windows 11, JDK 21, Robolectric SDK 34 | **152** | **All passed** |
| Instrumented tests (`connectedDebugAndroidTest`) | Emulator `Medium_Phone_API_36.1` (Android 16, x86_64) | **9** | **All passed** |
| Android lint (`lintDebug`) | — | 0 errors | 1 informational warning (`OldTargetApi`: API 36 targeted; newer previews exist) |
| Scripted end-to-end checks on the emulator (adb + uiautomator) | Same emulator | 9 scenarios + redesign tour | **All passed** (details below) |
| Physical device and comparison with an established authenticator app | — | — | **Not performed** (see "Pending manual verification") |

Build artifacts (SHA-256), after the UI redesign that follows the supplied reference:

| File | SHA-256 |
|---|---|
| `dist/authenticator-1.0.0-debug.apk` | `a5ecec122e399a70b59c6329715a398ac9a52a876e86d439e1239aca87766464` |
| `dist/authenticator-1.0.0-release-unsigned.apk` | `c079d40ed2aaf739c56952238af9900fba80813397c50a26ca21c1023cd5fbcb` |
| `dist/authenticator-1.0.0-release-unsigned.aab` | `6da3fd6e311b2f2e2759514feb85156f33eb2411cef0a6a0aba9622745e9e3f6` |

The release signing configuration was checked by signing a release build with a throwaway
key (`apksigner verify` succeeded). That key is not part of the project, and the shipped
release outputs are unsigned.

## Unit tests (152)

Added with the redesign (26 tests):

| Class | Tests | Covers |
|---|---|---|
| `GoogleAuthMigrationParserTest` | 6 | Multi-account transfer payload built from the published schema (TOTP/HOTP, SHA-256, 8 digits, counter, batch info); unencoded base64 with `+`/`/`; MD5, short-secret and 7-digit entries skipped and counted; unknown fields ignored; 6 malformed payloads rejected |
| `PasswordGeneratorTest` | 5 | Every character class present; no-symbol mode; 1,000 unique outputs; ambiguous characters excluded; length bounds |
| `CsvAndBrandTest` | 4 | RFC 4180 quoting; spreadsheet-formula neutralisation; brand matching (whole words only, X/Twitter, domains, no false positives); icon values |
| `VaultItemRepositoryTest` (Robolectric/Room) | 4 | Item fields stored only as ciphertext; ciphertext bound to the item id; update/favourite/soft-delete/restore/delete forever; accounts and items purged only after 30 days |
| `BackupCodecTest` (+4) | 8 | v1 backups still restore; vault items round-trip and are validated; brand icons survive a round trip; v3 rejected as unsupported |
| `BackupRestoreFlowTest` (+1) | 4 | Vault items restored encrypted; skip keeps the existing password, replace overwrites it |
| `BackupCryptoTest` (+1) | 15 | Backups written with the stored derived key (automatic backups) open with the password; a fresh nonce for each file |
| `ComposeUiTest` (+2) | 8 | Brand recognised from the issuer; the four-option add dialog and Cancel |
| `MigrationTest` (updated) | 1 | v1 → v2 → v3 with data intact, v3 columns and tables present |

Original suites:

| Class | Tests | Covers |
|---|---|---|
| `HotpGeneratorTest` | 7 | All 10 RFC 4226 vectors; RFC intermediate truncation values; SHA-256/512 vs independent reference; zero padding over 2,000 counters; 64-bit counters; argument validation; caller's secret untouched |
| `TotpGeneratorTest` | 9 | All 18 RFC 6238 vectors (SHA1/256/512, 8 digits); RFC time-step values; leading zeros (`081804`, `003094`); interval boundaries; remaining-time maths; timestamps in 2030, 2038 (`2^31`), 2100, 2286 and 1.2·10¹²; custom periods; invalid input |
| `Base32DecoderTest` | 8 | RFC 4648 vectors (decode and encode); optional padding; case, spaces and hyphens; invalid characters; malformed padding; non-canonical lengths; round trips for lengths 0–64; error messages never echo input |
| `OtpAuthUriParserTest` | 14 | Key URI format example; all parameters; HOTP counter and default; issuer precedence; provider variants (`+`, `%20`, Unicode, lowercase); encoded colon separator; ignored `image`; duplicate parameters; 28 malformed or unsupported inputs including migration, Steam, MD5, 7 digits, bad periods/counters, invalid UTF-8, over-length; redaction; wipe; builder output parses back |
| `EncryptionManagerTest` | 9 | AES-GCM round trip; 2,000 unique nonces; every ciphertext byte flipped is rejected; nonce tampering and truncation rejected; ciphertext bound to account id; locked vault refuses; another vault key cannot decrypt; redacted `toString` |
| `VaultManagerTest` | 14 | First-launch creation; reopen with same key; **encrypted data without key → KEY_MISSING with no new key created**; missing Keystore key keeps wrapped key; invalidated key → KEY_INVALIDATED with nothing erased; corrupted wrapped key; lock wipes key and caches; enabling app lock re-wraps with an auth-bound key (restart requires auth; old ciphertext still opens); failed binding leaves vault unchanged; no secure lock screen; disabling restores device key; Keystore-verified re-authentication; explicit reset; recovery from a transient Keystore error |
| `BackupCryptoTest` | 14 | Round trip; header fields; random salt and nonce; 600k default; **incorrect password**; **corrupted ciphertext**; header tampering (iterations, salt, nonce); out-of-range parameters rejected before the KDF (timed); bad magic or not a backup; truncation at 5 lengths; newer version; oversized file; weak export parameters refused; Unicode passwords |
| `BackupCodecTest` | 4 | Full field round trip; 7 kinds of invalid entry skipped and counted; duplicate ids inside one file; foreign or malformed payloads |
| `CrossDeviceBackupTest` | 2 | **Export on "device A", restore on "device B" with an independent vault and Keystore**; A's device-bound ciphertext is useless on B; wrong password on B |
| `AutoLockPolicyTest` | 9 | Before and after timeout; immediate lock; no background → no lock; external-flow grace and its upper bound; flag reset; monotonic clock |
| `DuplicateDetectorTest` | 6 | Same secret and type; same label (case/whitespace); same id; different account; same secret but different type; undecryptable entries compared by label |
| `AccountInputValidatorTest` | 7 | Valid TOTP/HOTP; name required; secret validation; period and counter ranges; digits, lengths and control characters; redaction |
| `GenerateOtpCodesUseCaseTest` | 7 | RFC codes through the use case; **one decryption per time step, and plaintext zero-filled**; 5-second warning window; **HOTP code never changes without a counter change**; locked vault; corrupted secret flagged, not deleted; cache clearing |
| `AccountDaoTest` (Robolectric/Room) | 6 | Atomic HOTP increment; **50 concurrent increments → exactly 50**; TOTP never incremented; reorder transaction; deleting a category keeps accounts; **HOTP counter persists after closing and reopening the database** |
| `MigrationTest` (Robolectric/Room) | 1 | Database built from the exported v1 schema migrates to v2 with data intact and the new index present; Room validates the result |
| `BackupRestoreFlowTest` (Robolectric/Room) | 3 | Preview detects duplicates; **skip** keeps existing secrets; **replace** overwrites in place; categories merged by name; ordering preserved in an empty app; backup secrets wiped after restore |
| `ComposeUiTest` (Robolectric/Compose) | 6 | Card announces the code digit by digit, including the leading zero, and copies; HOTP card offers an explicit "next code" action and rendering never triggers it; unavailable code cannot be copied; favourite toggle; lock screen; manual entry errors and input |

## Instrumented tests (9, Android 16 emulator)

| Test | Result |
|---|---|
| `MigrationTestHelper` 2→3 (accounts keep data, `deletedAt` added, `vault_items` created) | Passed |
| Real Keystore: AES-GCM with Keystore-generated random IVs, tampered ciphertext and wrong AAD rejected | Passed |
| Real Keystore: missing key reported | Passed |
| Real Keystore + file storage: vault survives restart and decrypts secrets | Passed |
| Real Keystore: deleted key is reported as KEY_MISSING; wrapped key kept and no new key created | Passed |
| `MigrationTestHelper` 1→2 against exported schemas | Passed |
| Installed package requests no `INTERNET`/`ACCESS_NETWORK_STATE` | Passed |
| Only the launcher activity is exported; exported receivers and services have permissions | Passed |
| `FLAG_ALLOW_BACKUP` is off | Passed |

## End-to-end checks on the emulator

Driven by adb and uiautomator against the installed debug APK. Codes were compared with an
**independent TOTP implementation (Python `hmac`/`hashlib`)** at the emulator's own clock.

| # | Scenario | Result |
|---|---|---|
| 1 | First launch: onboarding, then home. Screenshot with protection on (default) is **entirely black** (`FLAG_SECURE`) | Passed |
| 2 | Manual entry of GitHub-style (16-char) and Laravel-style (32-char) keys; displayed codes match the reference | Passed (`496549`, `747808` matched) |
| 3 | Airplane mode on, cold start: codes still generated and correct | Passed |
| 4 | Airplane mode: **QR import from an image** through the system photo picker; bundled ML Kit decodes offline; confirmation screen; code matches | Passed (Discord-style URI, `813465` matched) |
| 5 | App lock with a device PIN: enabling creates the auth-bound Keystore key and re-wraps the vault key; with "Immediately", leaving and returning shows the lock screen; **no codes in the UI tree while locked**; PIN unlock restores codes | Passed |
| 6 | Encrypted export through the Storage Access Framework, with authentication first: 1,141-byte file for 3 accounts. The picker trip did not trigger the auto-lock (grace period) | Passed |
| 7 | Reset application data (with authentication), then **restore the backup into a fresh vault with a new key**: preview lists 3 accounts; all 3 codes match the reference after restore | Passed |
| 8 | HOTP (RFC 4226 secret): counter 0 → `755224`; unchanged across recompositions; "next code" → `287082`; **same value after force-stopping the process** | Passed |
| 9 | Lock and unlock while on Settings: returns to the same screen; code with a leading zero (`065006`) displayed correctly | Passed |

### Redesign tour (after following the UI reference)

| # | Check | Result |
|---|---|---|
| R1 | Installed the new build **over** the previous version: Room migrated the real database v2 → v3 and the existing account still showed a correct code | Passed |
| R2 | Screens compared with the reference: onboarding pages 1–3 and the "Lock Authenticator with Password" prompt, 2FA home (blue header, search, 2FA Guide, Authentications, FAB, bottom navigation), four-option add dialog, side menu, Passwords tab (Category / Favorite tiles, Sync & Backup card), Choose Item Type, service grid, login form, Setting list, Backup screen | Matches reference layout (ads and Google Drive integration intentionally absent) |
| R3 | Saved a Facebook login with a generated password: listed with logo and domain; reopening decrypted the username | Passed |
| R4 | Back with the side menu open closes the menu (bug found during the tour and fixed) | Passed |
| R5 | Whole settings rows toggle their switch (bug found during the tour and fixed) | Passed |
| R6 | Fresh install: onboarding → Skip → new account shows its brand logo and a code matching the independent reference | Passed |
| R7 | **Sync & Backup**: switch on → backup password → folder created and chosen in the system folder picker → encrypted file written immediately (910 B) and **rewritten automatically** after adding a note (1,264 B) | Passed |
| R8 | That device-written file **decrypted on the PC by an independent Java/JCA program** with the password: header v1 / PBKDF2 600,000 / 16-byte salt / 12-byte nonce; payload v2 lists the GitHub 2FA account, Facebook login and Wi-Fi note; a wrong password is rejected | Passed |
| R9 | Whole "Sync & Backup your All Data" row toggles (third instance of the switch-only bug, fixed) | Passed |

Screenshots were taken with screenshot protection temporarily off (it is on by default, so
in-app captures are black); onboarding was captured from the emulator host.

## Requirement coverage

| Requirement (brief §10) | Evidence |
|---|---|
| RFC 6238 vectors, all hash algorithms | `TotpGeneratorTest.rfc6238TestVectors` |
| RFC 4226 vectors | `HotpGeneratorTest.rfc4226TestVectors` |
| Base32 decoding | `Base32DecoderTest` |
| Leading zeros | `TotpGeneratorTest.preservesLeadingZeroes`, `ComposeUiTest`, E2E #9 |
| Interval boundaries | `TotpGeneratorTest.intervalBoundaries`, `remainingTimeAtBoundaries` |
| Timestamps beyond 2038 | `TotpGeneratorTest.timestampsBeyond2038` |
| HOTP counter persistence | `AccountDaoTest` (atomic, concurrent, reopen), E2E #8 |
| QR URI parsing / malformed QR codes | `OtpAuthUriParserTest` |
| Duplicate accounts | `DuplicateDetectorTest`, `BackupRestoreFlowTest` |
| Encryption and decryption | `EncryptionManagerTest`, `KeystoreInstrumentedTest` |
| Tampered ciphertext rejection | `EncryptionManagerTest`, `BackupCryptoTest`, `KeystoreInstrumentedTest` |
| Incorrect backup passwords | `BackupCryptoTest`, `CrossDeviceBackupTest` |
| Corrupted backup files | `BackupCryptoTest`, `BackupCodecTest` |
| Cross-device backup restoration | `CrossDeviceBackupTest`, E2E #7 (fresh vault, new key) |
| App locking and background behaviour | `AutoLockPolicyTest`, `VaultManagerTest`, E2E #5, #9 |
| Database migrations | `MigrationTest`, `MigrationInstrumentedTest` |
| Airplane mode including QR scanning | E2E #3, #4 (image import with the bundled model; live camera not possible on the emulator) |

## Pending manual verification

These need a person and real hardware, and **have not been performed**:

1. **Physical device.** Install `dist/authenticator-1.0.0-debug.apk` on at least one physical
   phone (ideally Android 10 or older and Android 14 or newer).
2. **Comparison with an established authenticator.** Create a disposable test secret (for
   example, a fresh 2FA enrolment on a throwaway account, or `otpauth://totp/Test:me?secret=JBSWY3DPEHPK3PXP`).
   Add it to this app and to an established authenticator, and confirm both show the same
   codes over several periods, including 8-digit / SHA-256 and HOTP variants.
3. **Live camera scanning**, including in airplane mode, the torch, and permission denial
   followed by "Open app settings".
4. **Real biometrics:** fingerprint and face unlock, lockout after failed attempts, and
   biometric enrolment changes.
5. **Removing the device screen lock** with the app lock on: the recovery screen should
   appear, and restoring from a backup should work.
6. **Accessibility pass** with TalkBack, large font sizes and dark theme.
7. **Recent-apps thumbnail** with screenshot protection off (codes should be hidden on pause).
8. **Google Authenticator transfer import** with a real export from Google Authenticator,
   using disposable test accounts (verified so far only with generated payloads).
9. **Sync & Backup to a Google Drive folder** chosen in the system picker on a device with the
   Drive app signed in (verified on the emulator with a local folder; Drive's document provider
   was not available there).
