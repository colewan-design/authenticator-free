# TASKS

Status legend: `[x]` done · `[ ]` open · `[~]` done with a caveat or needs a manual step

Last reviewed: 28 December 2026. Next goal: publish on Google Play (Phase 9).

## Pre-work
- [x] Inspect project directory
- [x] Identify SDK, JDK, Gradle versions (JDK 21, SDK 36, Gradle 8.14.3, AGP 8.13.1, Kotlin 2.2.20)
- [x] Write `docs/PLAN.md` (kept in `docs/` because `PLAN.md` and `plan.md` collide on Windows)
- [x] Write `TASKS.md`
- [x] Define database schema and security architecture

## Phase 1 — Foundation
- [x] Gradle wrapper, version catalog, app module
- [x] Package structure, Hilt application
- [x] Base32 decoder/encoder (RFC 4648)
- [x] HOTP generator (RFC 4226)
- [x] TOTP generator (RFC 6238)
- [x] otpauth URI parser/builder
- [x] RFC test vectors passing

## Phase 2 — Secure persistence
- [x] Room entities, DAOs, converters, database v2 + migration 1→2
- [x] Android Keystore manager (StrongBox when available, self-test, error mapping)
- [x] Vault key envelope encryption (EncryptionManager, VaultManager)
- [x] Account/category repositories
- [x] Settings (DataStore)

## Phase 3 — Account management
- [x] Home screen (search, filters, favourites, cards, countdown, copy, sort)
- [x] Add-account sheet
- [x] Manual entry with validation
- [~] QR scanner (CameraX + bundled ML Kit) — live camera not testable on the emulator; decoding verified via image import
- [x] Import QR from image
- [x] Confirmation screen
- [x] Edit / delete / favourite / colour / icon / category
- [x] Reorder accounts, category management

## Phase 4 — Security
- [x] Biometric / device-credential app lock
- [x] Authentication-bound wrapping key (API 30+ and API 26–29 paths)
- [x] Auto-lock timeout + background concealment
- [x] Screenshot / recents protection
- [x] Sensitive clipboard handling
- [x] Reveal secret / QR behind authentication
- [x] Recovery flow for Keystore invalidation / missing key
- [x] Manifest hardening (permissions, backup rules, exported components)

## Phase 5 — Backup
- [x] Encrypted export (AES-256-GCM + PBKDF2, authenticated header)
- [x] Encrypted import with preview
- [x] Duplicate detection (skip / replace)
- [x] Restore categories and ordering
- [~] Cross-device restore test — automated (independent vaults) and on the emulator after a full reset; a second physical device is still to do (can be done during the Play closed test, Phase 9)

## Phase 6 — Quality assurance
- [x] Unit tests (152 passing)
- [x] Lint (0 errors)
- [x] Instrumentation tests (9 passing on the Android 16 emulator)
- [x] Permission & dependency inspection (merged manifests, aapt2 dump)
- [x] Fix build errors and UI issues
- [ ] Physical device test and comparison with an established authenticator (manual; can be done during the Play closed test, Phase 9)

## Phase 8 — Follow the UI reference (revision)
- [x] Review all 14 reference images
- [x] Reference palette (action blue #1268FF, soft surface #E7F3FF) and Poppins typeface
- [x] "Welcome to Authenticator" header with search, 2FA Guide card, Authentications list
- [x] 2FA / Passwords / Setting bottom navigation, side menu, Rate Us dialog
- [x] Four-option add dialog incl. Google Authenticator transfer import (experimental)
- [x] Brand logos (Simple Icons, CC0) with automatic matching
- [x] Illustrated onboarding + "Lock Authenticator with Password" prompt (Android auth)
- [x] Passwords vault: Login / Credit Card / Notes / Identities, service grid, generator, favourites, categories
- [x] Settings list as in the reference; Password, Appearance, help, Terms screens
- [x] Backup screen: data selection, Sync & Backup (auto-backup to a chosen folder), CSV export, Your Data
- [x] Recently Deleted (30-day retention), schema v3 + migration 2→3
- [x] Tests for the new parts (152 unit / 9 instrumented), on-device tour and fixes
- [~] Not built: ads, Google Drive API, in-app password, Language, Auto Fill service, More Apps (see README "Design")

## Phase 7 — Release
- [x] Debug APK (`dist/authenticator-1.0.0-debug.apk`)
- [x] Release build + signing instructions (verified with a throwaway key)
- [x] Signed release 1.0.0 with the real key (`dist/authenticator-1.0.0.apk`, `.aab`)
- [x] 1.0.1 (versionCode 2): new logo, traced to vector from the supplied PNG, used for the launcher icon (blue mark on white), in-app logo, website and favicon. Published on the website; `dist/authenticator-1.0.1.apk`, `.aab`. Play Store icon: `store-listing/icon-512.png`
- [x] README, SECURITY, PRIVACY_POLICY, TEST_REPORT
- [x] Final implementation report (`docs/IMPLEMENTATION_REPORT.md`)

## Phase 9 — Google Play release
Checked on 23 December 2026 against `dist/authenticator-1.0.0-release-unsigned.apk` and Play's current rules.

Already met
- [x] Targets API 36 (Android 16), the minimum for new apps since 31 August 2026
- [x] 16 KB page-size support: every 64-bit native library (ML Kit, CameraX, Compose, DataStore) has 16 KB ELF alignment and 16 KB zip alignment
- [x] Release build produces an AAB, with R8 code and resource shrinking on
- [x] No permission needs a Play declaration form: only CAMERA, USE_BIOMETRIC and USE_FINGERPRINT; no INTERNET, no foreground service
- [x] Rate Us dialog does no review gating: every star count opens the same store page
- [x] Signed release APK smoke-tested on the emulator: onboarding, home, manual account entry, TOTP code matches an independent calculation, no crashes

Blockers in the code and documents
- [x] `applicationId` is now `com.salidumay.authenticator` (permanent). The Kotlin namespace stays `com.example.authenticator` because it is internal only. 152 unit tests and lint pass; instrumented tests were not rerun
- [x] Privacy policy contact is support@omaykan.com (in the app, `PRIVACY_POLICY.md` and the site). https://authenticator.salidumay.com/privacy.html is live: HTTP 200, HTTP redirects to HTTPS, Let's Encrypt certificate valid to 23 March 2027 (checked 28 December 2026)
- [x] Settings feedback opens an email to support@omaykan.com; "Share App" includes the website link
- [x] Release key created: `C:\Users\USER\signing-keys\authenticator-release.jks` (password in `keystore.properties`). Signed `dist/authenticator-1.0.0.apk` and `.aab`
- [ ] Back up the release key and `keystore.properties` offline. Losing them means no update can ever reach people who installed from the website
- [ ] Raise `versionCode` before every upload

Website (`site/`)
- [x] Landing page (`index.html`) and privacy policy page (`privacy.html`) built from the UI reference: palette, glass cards, annotated screens, structure diagram, onboarding screens. No external resources, cookies or scripts; checked at desktop and 390 px widths
- [x] Contact placeholders replaced with support@omaykan.com
- [x] Deployed to the VPS (187.124.138.58) with the APK downloader: `deploy/publish.sh`, `deploy/nginx/authenticator.conf`, `deploy/DEPLOYMENT.md`. Pages, headers, APK MIME type and APK checksum verified by IP
- [x] DNS record `A authenticator 187.124.138.58` (added in hPanel, 23 December 2026)
- [x] Let's Encrypt certificate issued with HTTP→HTTPS redirect; renews automatically via the certbot timer. https://authenticator.salidumay.com is live
- [ ] Use https://authenticator.salidumay.com/privacy.html as the Play privacy policy URL
- [ ] After publishing: replace "Coming soon to Google Play" with the official Google Play badge linking to the store listing

Play Console setup (manual)
- [ ] Developer account: one-time fee, identity verification, Android device verification
- [ ] Create the app (this also registers the package name for Android developer verification). Under Play App Signing, upload the existing release key as the app signing key ("use my own key"), so people who installed from the website can update from Play
- [ ] Until then, register the package name and signing key for Android developer verification: sideloaded installs on certified devices in Brazil, Indonesia, Singapore and Thailand need it since 30 September 2026, worldwide from 2027
- [ ] Store listing: enter the assets below in Play Console
  - [x] Name "Salidumay Authenticator" (23/30), short description (≤ 80) and full description (≤ 4,000): `store-listing/description.md`
  - [x] 512 × 512 icon, 32-bit PNG: `store-listing/icon-512.png`
  - [x] 1024 × 500 feature graphic, 24-bit PNG, in three variants (choose one): `store-listing/feature-graphic-{blue,light,dark}.png`, built by `store-listing/blender/feature_graphic.py`
  - [ ] At least 2 phone screenshots (4 or more at ≥ 1080 px, for promotion eligibility). The emulator's 1080 × 2400 screen is too tall for Play (the long side may be at most twice the short side), so frame them on a 1080 × 1920 canvas or capture at 9:16. Use demo accounts with no brand names, and turn screenshot protection off first (it blocks captures)
  - [~] Promo video (optional): `store-listing/video/promo.mp4` is built (28 December 2026): 33.0 s, 1920 × 1080 at 30 fps, 990 frames, H.264 High, AAC 48 kHz at -13.8 LUFS, 21.4 MB; scripts and steps in `store-listing/video/README.md`. Left to do by hand: upload it to YouTube (public or unlisted, ads off, not age-restricted) and paste the URL in Play Console → Main store listing → Video. The rendered frames (`store-listing/video/frames/`, 1.6 GB) can be deleted once the upload is done
- [ ] Data safety: no data collected or shared (the app has no network access); the camera is used on the device only
- [ ] Content rating questionnaire, target audience (not aimed at children), ads: none
- [ ] App access: no sign-in needed; the optional app lock uses the device's own PIN or biometrics

Testing tracks
- [ ] Internal testing: install the signed release from Play and run the main flows (R8 only runs on release builds); read the pre-launch report
- [ ] Closed test: at least 12 testers opted in continuously for 14 days (personal accounts created after 13 November 2023). Covers the physical-device test (Phase 6) and the second-device restore test (Phase 5)
- [ ] Apply for production access, then release in stages

Policy risks to clear before submitting
- [ ] Confirm the rights to the `Authenticator Reference` design: Play's Impersonation policy removes apps that copy another app's look
- [ ] Keep third-party brand logos (Simple Icons) and the name "Google Authenticator" out of the app name, icon and screenshots; in the description, mention Google Authenticator import only as a fact, with no implied affiliation
- [ ] After publishing on Play: add the Play Store link to the "Share App" text (it links the website for now)

## Phase 10 — Immersive 3D website (blue brand), branch `redesign-3d`
Brief: `docs/REDESIGN_3D_PLAN.md`, references in `blender/references/`. Report: `docs/REDESIGN_3D_REPORT.md`.
Owner decisions (28 December 2026): static site with vanilla JS + Three.js + GSAP (no Laravel/Vue/Pinia), Reference A hero copy, work on a git branch.
- [x] Audit: existing site, deploy workflow, download metadata, privacy page; security claims checked in the app source
- [x] Real app screenshots with fictional demo data (emulator): 2FA, Passwords, Category, Settings, Backup
- [x] Blender: 9 assets, shared materials, 8 animation clips, master .blend, GLB exports (`blender/`)
- [x] Baked studio environment map; Meshopt-compressed models (833 KB in total)
- [x] Website in `web/` (Vite -> `site/`): one canvas, scroll-scrubbed GSAP timeline, quality tiers, static fallback, pause control
- [x] Cycles posters for every chapter (fallback), posed from the live choreography
- [x] Acceptance checks: `cd web && npm test`
- [x] Owner approval (28 December 2026)
- [x] Live vhost updated (CSP, gzip, .glb/.hdr types); previous file kept at `/root/nginx-backups/authenticator.20261228-074350` on the VPS
- [ ] Benchmark on real phones (mid-range and low-end) and adjust tiers if needed
- [x] Published with `deploy/publish.sh` (28 December 2026); verified over HTTPS: CSP served, scene live in Chrome, no CSP violations or other-origin requests, APK SHA-256 matches. Previous release `20261223-161650` kept for rollback
- [x] `redesign-3d` merged into `main`; pushed to github.com/colewan-design/authenticator-free
