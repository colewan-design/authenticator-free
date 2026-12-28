# Website source (authenticator.salidumay.com)

The marketing site is a static page with one persistent Three.js canvas and a scroll-driven
story in seven chapters: Hero, 2FA, Passwords, Offline privacy, Security, Backup, Download.
Vite builds it into `../site`, which `deploy/publish.sh` uploads unchanged.

Stack: vanilla ES modules, Three.js 0.188, GSAP 3.15 with ScrollTrigger, Vite 8. Everything is
hosted on this origin; no analytics, cookies, storage or third-party requests.

## Commands

```bash
npm ci
npm run build        # -> ../site (download metadata read from the APK, see vite.config.js)
npm test             # acceptance checks in Chrome on the GPU -> .cache/check/report.json
npm run preview      # serve the built ../site at http://localhost:4173
npm run models       # ../blender/exports/*.glb  -> public/assets/models (Meshopt)
npm run screens      # ../blender/textures/screens/*.png -> public/assets/screens (WebP)
npm run posters      # ../blender/fallback-renders/<chapter>.png -> public/assets/fallback (WebP)
```

Full asset rebuild, from the project root:

```bash
B="C:/Program Files/Blender Foundation/Blender 5.3/blender.exe"
"$B" -b --factory-startup -P blender/build_assets.py                    # models, clips, GLB exports
"$B" -b blender/Authenticator_Master.blend -P blender/bake_environment.py  # studio.hdr
python blender/tools/make_faces.py                                     # card faces for the posters
"$B" -b blender/Authenticator_Master.blend -P blender/render_fallbacks.py  # posters (Cycles)
cd web && npm run models && npm run posters && npm run build && npm test
```

## How it works

| File | Role |
|---|---|
| `index.html` | All content as semantic HTML: every chapter has its text and a poster, the APK and privacy links are plain links. `{{APK_*}}` tokens are filled at build time. |
| `src/main.js` | Menu, pause/play control, and the decision to start the 3D scene (after `load`, on capable devices only). |
| `src/ui/quality.js` | Static fallback for no WebGL 2, software rendering, Save-Data or short screens; initial tier from device capabilities, never the user agent. |
| `src/state/store.js` | Small observable UI store (mode, quality, chapter, progress, failures). No Three.js objects in it. |
| `src/three/SceneManager.js` | Renderer, scene, environment, loading order (hero first, then each chapter), the single render loop on GSAP's ticker, frame-rate watchdog (steps down a tier, then to posters), context loss, disposal. |
| `src/three/Choreography.js` | One GSAP timeline scrubbed by ScrollTrigger; its time is in scroll pixels, so the same value moves the actors, places the composition in the chapter's stage box and picks the phone screens. Reversible by construction. |
| `src/three/poses.json` | Every chapter's enter/exit pose (camera, actor transforms, clip progress). Also read by `blender/render_fallbacks.py`, so posters match the live scene. |
| `src/three/CameraController.js` | Fits each pose's subject box into the stage box of any aspect (view offset on the full-screen canvas); pointer parallax on the high tier. |
| `src/three/AnimationController.js` | Drives the Blender clips by progress (time = progress x duration), not by playing them. |
| `src/three/actors.js` | Wraps GLB nodes in rigs; real screenshots on the phone screen; card faces; countdown rings; finale phones; contact shadows. |
| `src/three/faces.js`, `materials.js` | Canvas-drawn card faces; screen, countdown-ring, cheap-glass, shadow and glow materials. |
| `scripts/check-site.mjs` | Acceptance checks (see below). `scripts/shoot.mjs` / `sheet.py` are look-development helpers. |

Quality tiers: **high** (desktop GPU: transmission glass, parallax, DPR up to 1.75),
**medium** (phones: no transmission pass, DPR 1.5), **low** (DPR 1, small screen textures),
**static** (posters only: reduced motion, no WebGL, context loss, frame rate too low).
`prefers-reduced-motion` starts static; "Play 3D" is an explicit opt-in.

## Checks (`npm test`)

Live, reduced-motion, no-WebGL and no-JavaScript modes; WebGL context loss; pause control by
keyboard; layout at 1440x900, 390x844 and 360x640 (no horizontal overflow, chapter text never
under the 3D stage); CSP violations; requests to other origins; cookies and storage;
reversible scrolling; focus order; links (including the privacy page's links back); privacy
page byte-identical to the live one; APK name, version and SHA-256 on the page; LCP; frame
times while scrolling the journey; 3D asset weights against the plan's budgets.
