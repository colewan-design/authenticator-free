// Vite builds the static website into ../site, which deploy/publish.sh uploads unchanged.
//
// Download metadata is read from the project at build time, never typed by hand:
//   version      app/build.gradle.kts            versionName
//   APK          app/build/outputs/apk/release/app-release.apk (what publish.sh uploads),
//                else dist/authenticator-<version>.apk
//   size, SHA-256  computed from that APK
//   certificate  EXPECTED_CERT in deploy/publish.sh (publish.sh refuses any other signer)
// publish.sh still checks that the built page names the APK's SHA-256 and file name.
import { createHash } from 'node:crypto';
import { existsSync, readFileSync, statSync } from 'node:fs';
import { resolve } from 'node:path';
import { defineConfig } from 'vite';

const ROOT = resolve(import.meta.dirname, '..');

function downloadMeta() {
  const gradle = readFileSync(resolve(ROOT, 'app/build.gradle.kts'), 'utf8');
  const version = gradle.match(/versionName\s*=\s*"([^"]+)"/)?.[1];
  if (!version) throw new Error('versionName not found in app/build.gradle.kts');
  const candidates = [
    resolve(ROOT, 'app/build/outputs/apk/release/app-release.apk'),
    resolve(ROOT, `dist/authenticator-${version}.apk`),
  ];
  const apk = candidates.find((p) => existsSync(p));
  if (!apk) throw new Error(`No release APK found (looked for ${candidates.join(', ')})`);
  const bytes = readFileSync(apk);
  const sha256 = createHash('sha256').update(bytes).digest('hex');
  const publish = readFileSync(resolve(ROOT, 'deploy/publish.sh'), 'utf8');
  const cert = publish.match(/EXPECTED_CERT=([0-9a-f]{64})/)?.[1];
  if (!cert) throw new Error('EXPECTED_CERT not found in deploy/publish.sh');
  return {
    APK_VERSION: version,
    APK_FILE: `authenticator-${version}.apk`,
    APK_SIZE: `${Math.round(statSync(apk).size / 1e6)} MB`,
    APK_SHA256: sha256,
    CERT_SHA256: cert.toUpperCase().match(/../g).join(':'),
    YEAR: String(new Date().getFullYear()),
  };
}

function injectDownloadMeta() {
  const meta = downloadMeta();
  return {
    name: 'authenticator-download-meta',
    transformIndexHtml(html) {
      return html.replace(/\{\{([A-Z0-9_]+)\}\}/g, (m, key) => {
        if (!(key in meta)) throw new Error(`Unknown template token ${m}`);
        return meta[key];
      });
    },
  };
}

export default defineConfig({
  root: import.meta.dirname,
  base: './',
  publicDir: 'public',
  plugins: [injectDownloadMeta()],
  build: {
    outDir: resolve(ROOT, 'site'),
    emptyOutDir: true,
    target: 'es2022',
    assetsDir: 'assets/app',
    modulePreload: { polyfill: false },
    sourcemap: false,
    chunkSizeWarningLimit: 900,
    rollupOptions: {
      // privacy.html, its stylesheet, fonts and images are copied verbatim from public/,
      // so the privacy page stays byte-for-byte what is live today.
      input: { index: resolve(import.meta.dirname, 'index.html') },
      output: {
        manualChunks(id) {
          if (id.includes('node_modules/three')) return 'three';
          if (id.includes('node_modules/gsap')) return 'gsap';
          return undefined;
        },
      },
    },
  },
  server: { port: 5173, strictPort: true },
});
