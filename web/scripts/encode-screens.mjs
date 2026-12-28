// Real app screenshots (blender/textures/screens/*.png, 1080 x 2400) -> phone-screen
// textures for the website: 720 x 1600 and 540 x 1200 (low tier) WebP.
//   npm run screens
import { mkdir, readdir, stat } from 'node:fs/promises';
import { basename, resolve } from 'node:path';
import sharp from 'sharp';

const SRC = resolve(import.meta.dirname, '..', '..', 'blender', 'textures', 'screens');
const OUT = resolve(import.meta.dirname, '..', 'public', 'assets', 'screens');
await mkdir(OUT, { recursive: true });
for (const f of (await readdir(SRC)).filter((x) => x.endsWith('.png'))) {
  const name = basename(f, '.png');
  for (const [w, h, suffix, q] of [[720, 1600, '', 86], [540, 1200, '-540', 82]]) {
    const out = resolve(OUT, `${name}${suffix}.webp`);
    await sharp(resolve(SRC, f)).resize(w, h, { kernel: 'lanczos3' }).webp({ quality: q, effort: 6 }).toFile(out);
    console.log(`${name}${suffix}.webp`, Math.round((await stat(out)).size / 1024), 'KB');
  }
}
