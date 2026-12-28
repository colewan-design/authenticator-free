// Cycles poster renders (blender/fallback-renders/<chapter>.png, 1320 x 1200 RGBA) ->
// fallback images for every chapter: <chapter>.webp (1320 w) and <chapter>-760.webp,
// with transparency so they sit on the page background like the live scene.
//   npm run posters
import { mkdir, stat } from 'node:fs/promises';
import { resolve } from 'node:path';
import sharp from 'sharp';
import POSES from '../src/three/poses.json' with { type: 'json' };

const SRC = resolve(import.meta.dirname, '..', '..', 'blender', 'fallback-renders');
const OUT = resolve(import.meta.dirname, '..', 'public', 'assets', 'fallback');
await mkdir(OUT, { recursive: true });
let total = 0;
for (const name of POSES.chapters) {
  for (const [w, suffix, q] of [[1320, '', 82], [760, '-760', 80]]) {
    const out = resolve(OUT, `${name}${suffix}.webp`);
    await sharp(resolve(SRC, `${name}.png`))
      .resize(w, null, { kernel: 'lanczos3' })
      .webp({ quality: q, alphaQuality: 90, effort: 6, smartSubsample: true })
      .toFile(out);
    const size = (await stat(out)).size;
    total += size;
    console.log(`${name}${suffix}.webp`, Math.round(size / 1024), 'KB');
  }
}
console.log('total', Math.round(total / 1024), 'KB');
