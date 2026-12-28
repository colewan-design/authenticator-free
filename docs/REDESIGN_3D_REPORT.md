# Immersive 3D website: implementation report

Brief: [REDESIGN_3D_PLAN.md](REDESIGN_3D_PLAN.md) (blue brand), references in
`blender/references/`. Branch `redesign-3d`, 28 December 2026. **Not published**: the site
waits for the owner's approval and a one-time change to the live nginx vhost (below).

## Decisions taken with the owner

- **Stack.** The live site is static HTML on nginx, not Laravel/Vue as the brief assumed. Kept
  static: vanilla ES modules + Three.js 0.188 + GSAP 3.15 (ScrollTrigger), bundled by Vite 8
  into `site/`. `deploy/publish.sh` is unchanged. The brief's Pinia stores became a small
  observable store (`web/src/state/store.js`); its Vue components became semantic HTML
  sections plus the `services/three` classes it named (SceneManager, ModelLoader,
  CameraController, AnimationController, ResourceManager).
- **Hero copy** follows Reference A: "Security without compromise." / "Your accounts. Your
  device. Your control." / Download for Android + Privacy policy.
- **Version control:** git initialised; the previous state is committed on `main`, this work is
  on `redesign-3d`.

## What was built

One persistent WebGL canvas and a native-scroll story in seven chapters (Hero, 2FA,
Passwords, Offline privacy, Security, Backup, Download), each a pinned section with readable
HTML text and a stage box that the 3D composition is framed into. One GSAP timeline, scrubbed
by ScrollTrigger in scroll-pixel units, drives the camera, the actors and the Blender clips,
so every motion reverses when scrolling back. Hero first: the CTA and text are plain HTML
and on screen before any script runs; Three.js loads after the page's `load` event.

| Chapter | Scene (Reference B) | Phone screen (real app) |
|---|---|---|
| Hero | Phone and glass shield rise out of a glowing pedestal; the original logo spins in front of the dark screen and sinks into it as the screen lights up | 2FA |
| 2FA | Three glass code cards lift off the screen, countdown rings run in real time, the first card shows "Copied" | 2FA |
| Passwords | The phone moves aside; the vault's wheel spins, bolts retract, the door opens on glass cards for the real item types | Passwords |
| Offline privacy | Glass case rises around the phone, then crossed-out Wi-Fi and mobile-data badges disappear | 2FA |
| Security | Blue and silver segments assemble into a shield in front of the phone; the fingerprint pulses (app lock and encryption described as two separate safeguards) | 2FA |
| Backup | Glass blocks flow from the phone into a capsule, whose lid seals; text separates the encrypted backup, restore preview and the plain-text CSV export | Backup |
| Download | Three phones align, the centre one on the pedestal; CTA, version, size, compatibility, status, install steps, SHA-256 and certificate in HTML | 2FA, Passwords, Settings |

Every security statement on the page was checked in the app source: AES-256-GCM
(`EncryptionManager`, `KeyStoreManager`), vault key wrapped by an authentication-bound
Android Keystore key (`VaultKeyStorage`, `setUserAuthenticationRequired`), PBKDF2-HMAC-SHA256
with 600,000 iterations (`BackupCrypto`), `FLAG_SECURE` on by default, sensitive clipboard
cleared after 30 s (`SecureClipboard`), auto-lock delays (`AppSettings`), permissions
(manifest: CAMERA, USE_BIOMETRIC, USE_FINGERPRINT, INTERNET removed).

## Files

| Path | |
|---|---|
| `web/` | New site source: `index.html`, `src/` (styles, UI, `three/`), `public/` (fonts, logo, privacy page copied byte-for-byte, models, environment, screenshots, posters), `scripts/` (model, screenshot and poster encoders; `check-site.mjs` acceptance tests), `README.md` |
| `blender/` | `Authenticator_Master.blend`; scripts `authlib.py`, `build_assets.py`, `check_renders.py`, `bake_environment.py`, `render_fallbacks.py`, `tools/`; `exports/` (uncompressed GLB + `asset-meta.json`); `textures/` (lossless screenshots, normal map, faces, HDR); `fallback-renders/` (poster PNGs); `references/`; `README.md` |
| `site/` | Rebuilt by `npm run build` (was hand-written); `privacy.html` is unchanged |
| `deploy/nginx/authenticator.conf` | CSP allows same-origin scripts, WebAssembly (Meshopt decoder) and same-origin blob textures; gzip for JavaScript; MIME types for `.glb`, `.hdr` |
| `deploy/DEPLOYMENT.md` | Build step before publishing; the one-time live vhost change |
| `docs/REDESIGN_3D_PLAN.md` | Copy of the brief |
| `docs/licenses/THIRD_PARTY_ASSETS.md` | three.js (MIT), GSAP (Standard licence), Android robot (CC BY 3.0) |
| `README.md`, `TASKS.md`, `.gitignore` | Layout notes, Phase 10, ignores |

## Assets

All 3D assets are original, built by script in Blender 5.3 (see `blender/README.md`).
Triangles are as rendered; sizes are the Meshopt-compressed GLBs the browser loads.

| GLB | Triangles | Size | Clip |
|---|---:|---:|---|
| phone (phone, pedestal, glass shield, finale slots) | 15,366 | 170 KB | PhoneReveal, FinalReveal |
| logo | 1,164 | 31 KB | (runtime) |
| otp-cards | 7,626 | 34 KB | CardSpread |
| vault | 9,900 | 152 KB | VaultOpen |
| category-cards | 3,000 | 15 KB | VaultOpen |
| shield | 5,860 | 110 KB | ShieldAssemble |
| fingerprint | 5,672 | 72 KB | FingerprintPulse |
| enclosure | 5,360 | 96 KB | EnclosureForm |
| backup-capsule | 9,364 | 154 KB | BackupSeal |
| **all models** | | **833 KB** | |

Also: baked studio environment `studio.hdr` 79 KB; five real screenshots 13 to 59 KB each
(720 x 1600 WebP, plus 540 x 1200 for the low tier); seven posters 39 to 106 KB each (plus
760 px versions; 681 KB for all 14 files). JavaScript about 220 KB gzipped (three.js
165 KB, GSAP 43 KB, site 13 KB); everything but the 3 KB entry script loads only when the 3D
scene starts. (KB = 1,024 bytes throughout.) Hero assets (phone, logo,
environment): 279 KB. Budgets in the brief: phone 10k to 20k triangles, supporting assets
2k to 10k, under 3 MB initial and 10 MB total; all met.

## Tests

`cd web && npm run build && npm test`: **35 of 35 checks pass** (Chrome 159 on an NVIDIA
GTX 1650, D3D11). Highlights from `web/.cache/check/report.json`:

| Check | Result |
|---|---|
| Hero CTA in HTML and on screen before 3D loads | yes |
| LCP (local) | 0.84 s |
| Desktop 1440 x 900, high tier, whole journey scrolled in 8 s | median 16.7 ms, p95 16.8 ms per frame (60 fps, vsync) |
| Phone viewport 390 x 844, medium tier, CPU throttled 4x | median 16.7 ms, p95 16.8 ms |
| Draw calls / triangles per frame (worst chapter) | 32 / 29k |
| Text and 3D stage overlap, horizontal overflow (1440 x 900, 390 x 844, 360 x 640) | none |
| Reversible: same scene at the same scroll position going down and back up | identical state |
| Reduced motion | static posters, compact layout, no 3D downloaded, "Play 3D" opt-in |
| No WebGL (`--disable-3d-apis`) | static posters, download link intact |
| WebGL context loss | posters, canvas hidden, no blocked content |
| No JavaScript | content, posters, nav links, APK and privacy links all present |
| Pause / play by keyboard; focus order; focus ring | pass |
| CSP violations, console errors, other-origin requests, cookies, storage | none |
| Links; privacy page identical to the live one; APK file, version and SHA-256 on the page | pass |

Also checked by eye on rendered screenshots: every chapter and transition on desktop and
phone, the intro, the posters, and multi-angle renders of every asset
(`blender/check_renders.py`).

## Differences from the references

- **Phone screens** are real screenshots of the app (blue "Password Authenticator" header,
  letter avatars), as the brief requires, not the references' illustrative screens. Demo data
  is fictional: 2FA accounts Northwind Bank, Acme Mail, Contoso Cloud, Lumen Chat (on
  `example` domains); vault items Atlas Cloud, Nexus Mail, Orbit Store, Pioneer ID (the
  reference's names), a "Personal" identity and a "Router setup" note.
- **Logo:** the original mark (`site/assets/img/logo.svg`), not the reference's illustrative one.
- **Hero:** a small proof row (offline by design, no ads or tracking, encrypted vault) under the
  buttons, which the brief asks for and Reference A does not show; delete `<ul class="proof">`
  to match A exactly. Headline in Poppins Bold (the heaviest weight the site has; A looks
  heavier).
- **Vault:** Reference C hinges the door on the left; here it hinges on the right so the door
  swings away from the phone, as Reference B composes it. Colours follow C (ceramic door,
  silver bolts, blue hub) rather than B's silver door.
- **Shield core** follows C (ceramic with a blue fingerprint) rather than B (blue with a
  white fingerprint). **Enclosure** follows C (rectangular case, chamfered top) rather than B's
  hexagonal prism. **Capsule** takes its shape from C and its padlock and blue bands from B.
- **Download chapter:** the right phone shows the app's Settings list. The app's switch-based
  "Password" settings screen was not used, because on the test emulator it showed the app lock
  and screenshot protection switched off (screenshots need protection off), which would
  misrepresent the defaults.
- **Pause / play control** at the bottom right (required by the brief; not in the references).

## Known limitations and next steps

1. **Server change needed before publishing.** The live vhost's CSP blocks all scripts. The page
   degrades safely (posters, inline menu links) but the 3D scene will not start until the CSP
   and gzip lines are copied into the live vhost (`deploy/DEPLOYMENT.md`).
2. **No real-device benchmarks yet.** Frame times were measured on a desktop GPU and on an
   emulated phone viewport (CPU throttled, but the GPU was still the desktop's). Measure on a
   mid-range and a low-end Android phone and an iPhone; the runtime already steps down a tier,
   then to posters, when frames stay above ~42 ms.
3. **Chrome only.** Safari and Firefox were not available here; check transmission glass,
   `svh` units and sticky pinning there.
4. **LCP was measured locally**; check it over the real network after publishing.
5. Posters are `loading="lazy"` but still load as their chapter approaches, even when the live
   scene hides them (about 350 KB over a full scroll on desktop). They are kept as an instant
   fallback for context loss or slow frames.
6. Two notification icons and a "3G" label that Android's demo mode would not hide were painted
   out of the screenshots' status bar (`blender/tools/prepare_screens.py`); the app UI is
   untouched.
7. The intro (reveal and logo) plays once per load and is skipped if the page opens scrolled.
