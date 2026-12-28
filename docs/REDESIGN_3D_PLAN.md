# Authenticator — Immersive 3D Website Redesign
**Project:** https://authenticator.salidumay.com/  
**Creative direction:** Your Digital Fortress — light, blue-and-white, existing brand preserved  
**Stack:** Laravel 11 · Vue 3 Options API · Pinia · Three.js · GSAP · Blender  
**Status:** Revised brand-aligned implementation specification (supersedes the earlier emerald concept)

## 1. Objective

Redesign the marketing website as a premium, responsive, real-time 3D product experience. Use a single persistent 3D canvas and a continuous scroll-driven narrative to demonstrate the Android app's 2FA codes, password vault, privacy, encryption, biometric access and encrypted backup controls. Prioritize trustworthy product communication, fast loading, and immediate access to the APK.

Blender is the source of truth for editable geometry, materials and mechanical animation. The website controls the scene, camera and feature transitions at runtime. This is not a redesign of the Android app itself.

## 2. Current-site audit and constraints

The existing public page describes offline TOTP/HOTP authentication, saved credentials, account management, encrypted backups, device locking and APK download. Retain its meaningful information and functionality:
- TOTP/HOTP support, compatible hash algorithms and code lengths.
- Search, code countdown, one-tap copy and account enrollment/import.
- Passwords, categories and favourites.
- User-selected backup content, location and encryption; keep CSV export separate and warn users that exports may be unencrypted.
- The stated lack of internet permission, ads, accounts and tracking.
- Android 8.0+ compatibility, current APK version and file size, Play Store availability, installation steps, current APK SHA-256 and signing certificate fingerprint.
- Privacy policy and support contact.
- Locally hosted resources; no analytics, cookies or third-party tracking added by the redesign.

Sources: [Current Authenticator website](https://authenticator.salidumay.com/) content and owner-supplied homepage screenshot, inspected 28 December 2026. Read download metadata dynamically from the existing implementation, rather than hardcoding values from the audit. Validate all security statements against the Android application before publishing; distinguish user-initiated backup/export from normal offline operation.

## 3. Creative direction — Your Digital Fortress (existing brand preserved)

Preserve the existing Authenticator brand from the supplied screenshot: blue geometric logo, royal blue primary CTAs, dark navy typography, white surfaces, soft ice-blue and lavender gradients, bright rounded 3D illustrations and the clear product-first layout. This is an upgrade of the existing visual language, not a rebrand. Create an airy premium cinematic product showcase with visible material depth and soft directional shadows. No emerald/green accent palette, no black studio or forced dark theme; do not replace the original logo or typography.

| Token | Value | Use |
|---|---|---|
| Royal Blue | #155EEF | Primary actions and anodized metal |
| Deep Navy | #10214A | Main typography and high-contrast labels |
| Sky Blue | #78B3FF | Glass highlights and supporting accents |
| Ice White | #F0F8FF | Main background and ceramic surfaces |
| Lavender | #E5E4FF | Subtle gradient highlights |

These are approximate visual tokens derived from the supplied screenshot, not exact CSS samples. Before implementation, extract actual tokens, gradient stops, fonts, spacing and logo from the existing source and reuse them. Retain existing font assets and weight hierarchy; do not introduce a new typeface unless the owner explicitly approves it.

Lighting: high-key softbox studio environment, large white key and fill, subtle cobalt/sky-blue rim, soft ambient shadows and broad metallic reflections. Materials: polished anodized royal-blue aluminum, brushed silver, satin-white ceramic and clear or frosted blue-tinted glass. Use accurate app screenshots as phone screen textures, not AI-generated substitutes. Keep true app interface theme; do not change the Android UI to match a mockup.

Layout: simple top nav, restrained text, clear downloads, large visual compositions, a consistent rhythm between chapters. Alternate text alignment only when it improves legibility; do not use fixed-width text overlays on small screens.

## 4. Reference pack

Use the three generated reference concepts accompanying this document:
- **Reference A — Homepage design:** desktop hero and mobile counterpart with the original blue-and-white visual identity. Establish composition, atmosphere, hierarchy and responsive layout.
- **Reference B — Cinematic storyboard:** six subsequent visual chapters after the hero: 2FA, password vault, offline privacy, encryption, backup and download.
- **Reference C — Blender modeling sheet:** consistent views of the device, shield, mechanical vault and supporting assets.

These are corrected blue-and-white art-direction references, not approved UI screenshots, exact dimensions or production geometry. The generated homepage mark is illustrative and differs from the original; replace it with the exact original logo asset, not a recreation. Replace illustrative screen content with real app screenshots. Preserve the original headline by default, optionally using the proposed tagline with owner approval.

## 5. Homepage experience and scene choreography

Percentages are approximate progress points for a complete desktop journey. The page remains native-scrollable; no forced scrolling, wheel hijacking or unskippable intro. Each section has readable HTML content and a stable visual independently of the 3D animation.

| Scroll | Chapter | Headline | Camera / object action |
|---:|---|---|---|
| 0–15% | Hero | Security without compromise. | Phone and glass shield emerge from a softly illuminated white pedestal, slight rotation, screen illuminates, camera settles into a three-quarter product view. |
| 15–30% | 2FA | Every second. Secure. | Camera pushes into device, sample account cards separate from the screen, timer rings animate, code copy is demonstrated. |
| 30–45% | Passwords | Everything important. Protected. | Device translates aside; a mechanical vault opens and categorized cards become visible. |
| 45–60% | Offline privacy | Your data stays yours. | Phone recenters; glass enclosure forms around it and external connection indicators disappear. |
| 60–75% | Security | Built to protect. | Metallic shield assembles and fingerprint pulse activates; camera reveals layers of protection. |
| 75–90% | Backup | Back up on your terms. | Cipher-like abstract blocks transition into an encrypted storage capsule; show user-controlled export/restore concept. |
| 90–100% | Download | Take control of your digital security. | Three devices align, showcasing actual 2FA, Passwords and Settings screens; final CTA remains in HTML. |

### Hero

Desktop: small, accessible navigation with Features, Backup, Security, Privacy Policy and Get the App; left text column, right focal 3D smartphone, open icy-white gradient space with high-contrast navy typography. Mobile: headline and immediate CTA followed by bounded 3D viewport. No essential text baked into media.

Copy:
- H1: Offline two-factor codes. (Existing headline; “Security without compromise.” is an optional approved marketing variant shown in the design reference.)
- Supporting text: Your accounts, verification codes and saved logins. On your device, under your control.
- Primary CTA: Download for Android.
- Secondary CTA: Explore features.
- Supporting proof: offline by design, no ads, encrypted vault (verify claims).

### Product chapters

2FA: demonstrate code recognition, service/domain labels, countdown, copy, QR enrollment, manual entry and compatible imports. Use fictional demo account names and codes.

Passwords: show real categories and favourites; never reveal personal credentials, card details or secrets.

Offline privacy: visualize normal offline operation. Do not claim backups or user-initiated exports can never leave the device.

Security: depict device lock and encryption as distinct safeguards. Verify AES-256-GCM, Android Keystore and biometric implementation before reproducing claims.

Backup: explicitly separate password-encrypted backups from CSV export and demonstrate restore preview. Do not imply automatic cloud synchronization beyond implemented capabilities.

Download: show current version, size, compatibility, status, APK link, support, installation instructions and current checksums. Keep privacy page reachable and fully accessible.

## 6. Blender production specification

### Asset inventory

| Asset | Purpose | Priority | Export filename |
|---|---|---|---|
| Generic Android phone | Main product hero, reused across sections | Critical | phone.glb |
| Original Authenticator logo | Brand and device screen moment | Critical | logo.glb |
| OTP cards and rings | Code feature demonstration | High | otp-cards.glb |
| Mechanical vault | Saved information | High | vault.glb |
| Category cards | Vault visualization | High | category-cards.glb |
| Segmented shield | Encryption visualization | High | shield.glb |
| Privacy enclosure | Offline concept | Medium | enclosure.glb |
| Fingerprint scanner | Biometric concept | Medium | fingerprint.glb |
| Storage capsule | Backup demonstration | Medium | backup-capsule.glb |

### Source organization

```text
blender/
  Authenticator_Master.blend
  assets/
  textures/
  references/
  exports/
  fallback-renders/
Collections:
  PRODUCT / FEATURE_CARDS / SECURITY / BACKUP
  LIGHTING / CAMERAS / ANIMATION / EXPORT
```

Use meaningful object names, real-world units, applied transforms, consistent pivots and a uniform orientation. Create a separate screen plane with UVs spanning 0–1 so screenshots can be swapped at runtime. Model rounded corners, side buttons and subtle glass/metal separation, without copying a specific branded device. Use reusable materials with baked roughness/metallic/normal maps and a minimal material count.

Animation clips: PhoneReveal, CardSpread, VaultOpen, EnclosureForm, ShieldAssemble, FingerprintPulse, BackupSeal, FinalReveal. Store reusable actions and animate mechanisms cleanly. Ensure reverse playback is visually coherent.

### Export and delivery

1. Build the phone and hero lighting first; approve the visual before modeling additional assets.
2. Import actual logo vector and device screenshots supplied by the project.
3. Create asset geometry, UVs and baked PBR maps; remove invisible geometry.
4. Build editable animation actions; do not depend on Blender-only procedural shaders or simulation playback in the browser.
5. Export GLB meshes with named objects and animation clips. Check coordinate conversion, scale, normals, texture appearance and animation playback.
6. Compress web models using Meshopt or Draco when beneficial; use KTX2 textures where appropriate.
7. Produce optimized WebP fallback composition for every chapter and a hero poster.
8. Keep original .blend sources and uncompressed textures outside the public runtime bundle; retain optimized exports separately.

### Proposed budgets (validate in prototype)

- Phone: target 10k–20k triangles; supporting assets: generally 2k–10k triangles each.
- Keep visible geometry and draw calls low; merge compatible static objects.
- Main textures: 1K–2K; secondary textures: 512–1024.
- Reuse meshes/materials and instance repeated elements.
- Aim for under 3 MB initial compressed 3D assets and under 10 MB total compressed 3D assets; these are targets, not guarantees.
- Reflections use an efficient baked environment map; avoid heavy real-time shadow/reflection setups on mobile.

## 7. Architecture

Retain Laravel 11 and Vue 3 Options API. Use Pinia for UI preferences, state, progress, active chapter, failures, quality tier and reduced-motion settings. Keep Three.js renderer, scene, camera, meshes, GPU resources and animation mixers in non-reactive services or markRaw references, not deeply reactive store state.

```text
resources/js/
  components/
    three/
      ImmersiveScene.vue
      SceneLoader.vue
      SceneFallback.vue
    sections/
      HeroSection.vue
      AuthenticationSection.vue
      PasswordVaultSection.vue
      PrivacySection.vue
      SecuritySection.vue
      BackupSection.vue
      DownloadSection.vue
    layout/
  store/
    useSceneStore.js
    useAnimationStore.js
    useLoadingStore.js
    usePerformanceStore.js
  services/three/
    SceneManager.js
    ModelLoader.js
    CameraController.js
    AnimationController.js
    ResourceManager.js
public/assets/
  models/
  textures/
  screenshots/
  fallback/
  fonts/
```

Adapt this suggested folder structure to existing project conventions; inspect the repository before changing files.

### Runtime approach

- One persistent WebGL canvas (Three.js) beneath or beside HTML content, with an independently readable HTML hero and all CTA buttons.
- GSAP ScrollTrigger maps native scroll progress to camera position, camera target, object transforms and GLTF animation clip progress. Scrub smoothly; ensure backward navigation works.
- Use a single render loop with time delta, capped pixel ratio and offscreen/hidden tab handling. Avoid competing RAF loops.
- Use GLTFLoader and the relevant decoder/transcoder for compressed assets, hosted locally.
- Load initial hero asset first; prefetch secondary models as chapters approach; dispose unused GPU resources on route unmount and remove scroll listeners.
- Recalculate scene sizing and scroll triggers after viewport/layout changes.
- Keep navigation anchors, privacy routes, APK download and installation instructions functional without the canvas.
- Keep app information in semantic HTML; don't encode important text in GLB textures.
- Implement optional keyboard-accessible pause/reduced motion controls; respect prefers-reduced-motion.

## 8. Responsive and fallback strategy

| Tier | Treatment |
|---|---|
| Desktop capable GPU | Full hero, scene transitions, subtle parallax, efficient environment reflections. |
| Mid-range mobile | Reduced geometry, textures, no hover effects, shorter camera path, capped DPR. |
| Low-end mobile | Static or very light 3D, reduced animation and simplified scene. |
| Reduced-motion / no WebGL / context loss | Static WebP posters, normal HTML content; no blocked download. |

Target 60 FPS desktop and 30–60 FPS capable mobile; LCP under 2.5 seconds under representative test conditions. Keep layout stable while assets load. Use a genuine quality test and automatic fallback, not user-agent detection alone.

## 9. Implementation roadmap

Estimated 17 working days, depending on asset quality and testing effort. Prototype and validate one scene before scaling across the whole page.

| Phase | Days | Output |
|---|---|---|
| 1. Audit and art direction | 1–2 | Approved references, existing feature audit, asset inventory |
| 2. Blender modeling | 3–6 | Hero phone, screen texture system, secondary models |
| 3. Animation and asset optimization | 6–8 | Editable clips, compressed GLB exports, fallback posters |
| 4. Laravel/Vue integration | 8–11 | Components, Pinia stores, renderer and loader |
| 5. Scroll narrative | 11–13 | Reversible timeline, all sections connected |
| 6. Responsive and accessibility | 13–15 | Quality tiers, static fallback, keyboard and motion preferences |
| 7. QA and deployment | 16–17 | Verified links, visual and performance tests, production release |

## 10. Acceptance checklist

- [ ] Existing content, download links and privacy page still function.
- [ ] Actual brand identity and screenshots used; all demonstration data fictional.
- [ ] Original editable Blender source files plus web-optimized GLB exports.
- [ ] Continuous, reversible scroll-driven experience with smooth transitions.
- [ ] Hero CTA visible and usable before 3D completes loading.
- [ ] Mobile layout works without horizontal overflow or overlapping text.
- [ ] Touch, keyboard, focus order, contrast and reduced-motion options tested.
- [ ] No-WebGL and context-loss fallbacks tested.
- [ ] No third-party analytics/tracking or unnecessary external resources.
- [ ] Real device benchmarks recorded; frame rate and loading budget reviewed.
- [ ] No real password or OTP secrets embedded in assets, snapshots or code.
- [ ] Current APK metadata and checksums verified.
- [ ] Security and backup claims checked against implemented app behavior.
- [ ] Existing routing and deployment workflow preserved.

## 11. Claude Code implementation brief

Use this document and the three design references as the project specification. You are a senior creative frontend engineer and Blender technical artist. First inspect the existing Authenticator website repository, routes, existing styles, APK download implementation, privacy policy and real app screenshots/logo. Do not rewrite backend functionality or change security claims without verification.

Create a branch, extract and reuse the existing logo, typography, light-mode CSS variables and blue gradients, then implement one approved hero prototype. The old emerald reference kit is superseded; use only the revised blue-brand references. Use Blender for all editable 3D assets. If available, use Blender MCP or Blender Python to construct organized geometry, materials, UVs and actions; inspect actual renders from multiple angles. Export optimized GLB assets, not baked screenshots as substitutes for the central 3D model. Use actual app screenshot textures.

Implement in Laravel/Vue Options API, Pinia and Three.js with locally hosted resources. Use GSAP ScrollTrigger for a reversible scroll journey with accessible HTML sections. Do not add decorative headings or text that repeat the visual. Do not build a series of separate WebGL canvases. Preserve existing APK download and privacy flows exactly. Keep reduced-motion and static fallback functional throughout.

Before expanding the hero, test the desktop and mobile layout, render performance, loading responsiveness and download link. Then build the remaining scenes in the order in this plan. Report files changed, Blender source locations, asset sizes, test results, known limitations and any differences from the references. Never publish until site owner approval.

## 12. Design decisions and limitations

The light blue-and-white visual identity is based on the supplied screenshot, and the suggested exact colors are approximations pending source inspection. The seven-scene narrative, editable generic phone and real-time rendering are proposed choices. Preserve existing logo, fonts and theme tokens. The target performance budgets require validation on actual hardware. The public marketing page content and the owner-supplied visual screenshot were inspected, but the existing CSS source and Android security implementation have not yet been audited. Generated references establish art direction only, not production-ready Blender meshes or accurate Android interface reproductions.
