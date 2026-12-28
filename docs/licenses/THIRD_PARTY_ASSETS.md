# Third-party assets

| Asset | Source | Licence |
|---|---|---|
| Poppins font (Regular, Medium, SemiBold, Bold) — `app/src/main/res/font/` | Google Fonts (`github.com/google/fonts/ofl/poppins`) | SIL Open Font License 1.1 — see `Poppins-OFL.txt` |
| Service logo glyphs — `app/src/main/res/drawable/brand_*.xml` | Simple Icons 16.41.0 (`simpleicons.org`) | CC0 1.0 (public domain dedication) |

The service logos are trademarks of their respective owners. They are included only so users
can recognise the services their accounts belong to; their use does not imply endorsement.
Brands that Simple Icons does not distribute are shown as letter avatars instead of redrawn
logos.

Onboarding illustrations (`onboard_*.xml`) and the app icon are original vector artwork made
for this project.

## Website (3D redesign, `web/`)

Bundled into the site and served from the same origin (no CDN):

| Component | Version | Licence |
|---|---|---|
| three.js, including its GLTFLoader, HDRLoader and the meshoptimizer decoder (`three/examples/jsm`) | 0.188.0 | MIT (meshoptimizer decoder: MIT) |
| GSAP with ScrollTrigger | 3.15.1 | GSAP Standard "no charge" licence, https://gsap.com/standard-license |
| Poppins (website copy, `web/public/assets/fonts/`) | — | SIL Open Font License 1.1 |
| Android robot (icon on the "Download for Android" button) | — | Reproduced or modified from work created and shared by Google, used according to the Creative Commons 3.0 Attribution License; the attribution is in the site footer |

Build tools only (not shipped): Vite, glTF-Transform, meshoptimizer, sharp, puppeteer-core.

All 3D models, materials, animation clips, the studio environment map and the poster renders
are original work built by the scripts in `blender/`. Phone screens are real screenshots of
this app with fictional demo data.
