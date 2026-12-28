// Compresses the Blender exports (blender/exports/*.glb) into web/public/assets/models/.
//   npm run models
// Weld + optional simplification + animation resampling + EXT_meshopt_compression
// (with KHR_mesh_quantization). Quantised meshes of animated nodes move into an unnamed
// child node, so the runtime looks meshes up with meshOf() rather than by node name.
import { readdir, stat, mkdir } from 'node:fs/promises';
import { resolve, basename } from 'node:path';
import { NodeIO } from '@gltf-transform/core';
import { ALL_EXTENSIONS } from '@gltf-transform/extensions';
import { dedup, meshopt, prune, resample, simplify, weld } from '@gltf-transform/functions';
import { MeshoptDecoder, MeshoptEncoder, MeshoptSimplifier } from 'meshoptimizer';

const ROOT = resolve(import.meta.dirname, '..', '..');
const SRC = resolve(ROOT, 'blender', 'exports');
const OUT = resolve(import.meta.dirname, '..', 'public', 'assets', 'models');

// Supporting assets aim for 2k-10k triangles (plan budget); these were above it.
const SIMPLIFY = {
  vault: { ratio: 0.35, error: 0.002 },
  'backup-capsule': { ratio: 0.6, error: 0.0008 },
  fingerprint: { ratio: 0.5, error: 0.0008 },
  shield: { ratio: 0.8, error: 0.0008 },
};

await Promise.all([MeshoptEncoder.ready, MeshoptDecoder.ready, MeshoptSimplifier.ready]);
const io = new NodeIO()
  .registerExtensions(ALL_EXTENSIONS)
  .registerDependencies({ 'meshopt.encoder': MeshoptEncoder, 'meshopt.decoder': MeshoptDecoder });

function triangles(doc) {
  let n = 0;
  for (const mesh of doc.getRoot().listMeshes()) {
    for (const prim of mesh.listPrimitives()) {
      const idx = prim.getIndices();
      n += (idx ? idx.getCount() : prim.getAttribute('POSITION').getCount()) / 3;
    }
  }
  return n;
}

await mkdir(OUT, { recursive: true });
const files = (await readdir(SRC)).filter((f) => f.endsWith('.glb'));
let total = 0;
for (const f of files) {
  const name = basename(f, '.glb');
  const doc = await io.read(resolve(SRC, f));
  const before = triangles(doc);
  const steps = [dedup(), prune({ keepLeaves: true, keepAttributes: true }), weld()];
  const simp = SIMPLIFY[name];
  if (simp) steps.push(simplify({ simplifier: MeshoptSimplifier, ...simp, lockBorder: true }));
  steps.push(resample(), meshopt({ encoder: MeshoptEncoder, level: 'medium' }));
  await doc.transform(...steps);
  const out = resolve(OUT, f);
  await io.write(out, doc);
  const size = (await stat(out)).size;
  total += size;
  const src = (await stat(resolve(SRC, f))).size;
  console.log(`${f.padEnd(22)} ${String(Math.round(before)).padStart(6)} -> ${String(Math.round(triangles(doc))).padStart(6)} tris   ${(src / 1024).toFixed(0).padStart(5)} KB -> ${(size / 1024).toFixed(0).padStart(5)} KB`);
}
console.log(`total ${(total / 1024).toFixed(0)} KB`);
