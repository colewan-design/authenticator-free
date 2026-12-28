# Blender sources for the website's 3D scene

Blender is the source of truth for every 3D asset of the website: geometry, materials, UVs
and the mechanical animation clips. Everything is built by script from scratch, so it can be
regenerated and changed reproducibly. Blender 5.3 (Cycles on the GPU with OptiX).

| File | What it is |
|---|---|
| `Authenticator_Master.blend` | Editable master file, written by `build_assets.py`. Collections: PRODUCT, FEATURE_CARDS, SECURITY, BACKUP, LIGHTING, CAMERAS, ANIMATION, EXPORT (one child collection per GLB). |
| `authlib.py` | Shared helpers: brand palette, the minimal shared material set, outline/mesh builders, NLA-track animation helper, softbox studio, three.js <-> Blender coordinate conversion. |
| `build_assets.py` | Models all assets, creates the clips, saves the master file, exports `exports/*.glb` and `exports/asset-meta.json`. |
| `check_renders.py` | Multi-angle check renders of each asset (look development): `fallback-renders/check/`. |
| `bake_environment.py` | Bakes the softbox studio into the equirectangular HDR used for reflections on the web (`textures/studio_env.hdr`, copied to `web/public/assets/textures/studio.hdr`). |
| `render_fallbacks.py` | Cycles posters of every chapter, posed from `web/src/three/poses.json` (the live choreography): `fallback-renders/<chapter>.png`. `--quick` renders small framing checks. |
| `tools/prepare_screens.py` | Real app screenshots from the emulator -> `textures/screens/` (only the status bar's stray notification icons are painted out). |
| `tools/make_faces.py` | Card faces for the posters, drawn like the website draws them at runtime. |
| `textures/` | Sources kept out of the public bundle: screenshots (lossless), brushed-metal normal map, card faces, environment map. |
| `references/` | The three art-direction references of the redesign brief. |

```bash
B="C:/Program Files/Blender Foundation/Blender 5.3/blender.exe"
"$B" -b --factory-startup -P blender/build_assets.py
"$B" -b blender/Authenticator_Master.blend -P blender/check_renders.py
"$B" -b blender/Authenticator_Master.blend -P blender/bake_environment.py
python blender/tools/make_faces.py
"$B" -b blender/Authenticator_Master.blend -P blender/render_fallbacks.py -- --samples 192
```

## Assets

| GLB | Objects | Clip(s) |
|---|---|---|
| `phone.glb` | Generic Android phone (royal-blue anodized frame, black glass front, ice-white back, camera module, side buttons, separate `Phone_Screen` plane with UVs 0..1 for 9:20 screenshots), white pedestal with glowing rim, frosted glass hero shield, `FinalSlot_L/C/R` | PhoneReveal, FinalReveal |
| `logo.glb` | The original logo mark, extruded from `site/assets/img/logo.svg` | (intro, driven at runtime) |
| `otp-cards.glb` | Three frosted glass code cards with face planes, ring tracks and countdown arcs (UV.x = angle) | CardSpread |
| `vault.glb` | Round vault: ceramic ring with bolts, blue lining, glowing back, hinge (right), door with locking bolts and a spoked wheel | VaultOpen |
| `category-cards.glb` | Four glass cards for the real item types (Login, Credit Card, Notes, Identities) | VaultOpen |
| `shield.glb` | Six blue/silver shield segments around a ceramic core | ShieldAssemble |
| `fingerprint.glb` | Fingerprint ridges, ring and pulse ring (placed on the shield core at runtime) | FingerprintPulse |
| `enclosure.glb` | Ceramic base with light strip, four glass walls and a chamfered cap with bright edges, crossed-out Wi-Fi and mobile-data badges | EnclosureForm |
| `backup-capsule.glb` | Storage capsule with bands, padlock, lid, sealing ring and six cipher blocks | BackupSeal |

Conventions: metres at real-world scale; models face -Y (front view), which the glTF
exporter turns into +Z, Y up; transforms applied to mesh data except animated pivots; one
NLA track per object and clip, every action spanning the whole clip so tracks line up; clips
merge per name on export (`export_animation_mode='NLA_TRACKS'`). Materials are Principled
BSDF only (glTF PBR plus clearcoat, transmission, IOR and emissive strength). The brushed
normal map is the only baked texture; screen and card content is supplied at runtime.
