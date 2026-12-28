// Acceptance checks for the built website (default ../site), in Chrome on the real GPU.
//   npm run build && npm test            (or: node scripts/check-site.mjs <dir>)
// Serves the folder with the same security headers as deploy/nginx/authenticator.conf,
// then checks: live / reduced-motion / no-WebGL / no-JavaScript modes, context loss,
// pause control, layout at desktop and phone sizes (no horizontal overflow, text never
// under the 3D stage), CSP violations, external requests, cookies and storage, reversible
// scrolling, keyboard order, links, download metadata against the APK, frame timing and
// asset weights. Writes web/.cache/check/report.json and screenshots.
import { createHash } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { createServer } from 'node:http';
import { existsSync, mkdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { extname, join, resolve } from 'node:path';
import { gzipSync } from 'node:zlib';
import puppeteer from 'puppeteer-core';

const ROOT = resolve(import.meta.dirname, '..', '..');
const DIR = resolve(process.argv[2] || resolve(ROOT, 'site'));
const OUT = resolve(import.meta.dirname, '..', '.cache', 'check');
mkdirSync(OUT, { recursive: true });
const CHROME = process.env.CHROME || 'C:/Program Files/Google/Chrome/Application/chrome.exe';
const GPU_ARGS = ['--use-angle=d3d11', '--enable-gpu', '--ignore-gpu-blocklist', '--hide-scrollbars'];

// the CSP nginx sends (deploy/nginx/authenticator.conf); the page repeats it in a meta tag
const nginx = readFileSync(resolve(ROOT, 'deploy/nginx/authenticator.conf'), 'utf8');
const CSP = nginx.match(/Content-Security-Policy "([^"]+)"/)[1];
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml',
  '.ttf': 'font/ttf', '.webp': 'image/webp', '.glb': 'model/gltf-binary', '.hdr': 'application/octet-stream', '.png': 'image/png' };
const server = createServer((req, res) => {
  let p = decodeURIComponent(new URL(req.url, 'http://x').pathname);
  if (p.endsWith('/')) p += 'index.html';
  const file = join(DIR, p);
  if (!file.startsWith(DIR) || !existsSync(file) || statSync(file).isDirectory()) {
    res.writeHead(404, { 'Content-Security-Policy': CSP });
    return res.end('not found');
  }
  res.writeHead(200, {
    'Content-Type': TYPES[extname(file)] || 'application/octet-stream',
    'Content-Security-Policy': CSP,
    'X-Content-Type-Options': 'nosniff',
    'Referrer-Policy': 'no-referrer',
    'Cache-Control': 'no-cache',
  });
  res.end(readFileSync(file));
});
await new Promise((r) => server.listen(4321, r));
const BASE = 'http://localhost:4321/';

const results = [];
const report = { csp: CSP, results, metrics: {} };
function check(name, ok, detail = '') {
  results.push({ name, ok: !!ok, detail });
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? `  (${detail})` : ''}`);
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function open(browser, { width, height, mobile = false, reduced = false, js = true, query = '' }) {
  const page = await browser.newPage();
  await page.setViewport({ width, height, deviceScaleFactor: mobile ? 2 : 1, isMobile: mobile, hasTouch: mobile });
  if (reduced) await page.emulateMediaFeatures([{ name: 'prefers-reduced-motion', value: 'reduce' }]);
  await page.setJavaScriptEnabled(js);
  const log = { errors: [], csp: [], requests: [] };
  page.on('console', (m) => m.type() === 'error' && log.errors.push(m.text()));
  page.on('pageerror', (e) => log.errors.push(e.message));
  page.on('request', (r) => log.requests.push(r.url()));
  await page.evaluateOnNewDocument(() => {
    window.__csp = [];
    document.addEventListener('securitypolicyviolation', (e) => window.__csp.push(`${e.violatedDirective} ${e.blockedURI}`));
    window.__lcp = 0;
    new PerformanceObserver((l) => {
      for (const e of l.getEntries()) window.__lcp = e.startTime;
    }).observe({ type: 'largest-contentful-paint', buffered: true });
  });
  await page.goto(BASE + query, { waitUntil: 'load' });
  return { page, log };
}

async function waitMode(page, modes, timeout = 20000) {
  const t0 = Date.now();
  while (Date.now() - t0 < timeout) {
    const m = await page.evaluate(() => document.documentElement.dataset.scene);
    if (modes.includes(m)) return m;
    await sleep(100);
  }
  return page.evaluate(() => document.documentElement.dataset.scene);
}

async function scrollToChapter(page, id, t) {
  await page.evaluate((id, t) => {
    const sec = document.querySelector(`[data-chapter="${id}"]`) || document.getElementById(id);
    const top = sec.getBoundingClientRect().top + scrollY;
    window.scrollTo(0, Math.round(top + t * Math.max(0, sec.offsetHeight - innerHeight)));
  }, id, t);
  await sleep(1400);
}

/** Text column and 3D stage of the pinned chapter must not overlap, and must be on screen. */
async function layoutProblems(page) {
  return page.evaluate(() => {
    const out = [];
    const H = innerHeight;
    for (const sec of document.querySelectorAll('[data-chapter]')) {
      const r = sec.getBoundingClientRect();
      if (r.top > 1 || r.bottom < H) continue; // only the chapter pinned right now
      const text = sec.querySelector('.chapter__text').getBoundingClientRect();
      const stage = sec.querySelector('.stage').getBoundingClientRect();
      const overlap = !(text.right <= stage.left + 1 || stage.right <= text.left + 1 || text.bottom <= stage.top + 1 || stage.bottom <= text.top + 1);
      if (overlap) out.push(`${sec.dataset.chapter}: text overlaps stage`);
      if (text.bottom > H + 1) out.push(`${sec.dataset.chapter}: text runs below the screen`);
      if (stage.height < 140) out.push(`${sec.dataset.chapter}: stage only ${Math.round(stage.height)} px tall`);
    }
    if (document.documentElement.scrollWidth > innerWidth) out.push('horizontal overflow');
    return out;
  });
}

const CHAPTERS = ['hero', 'twofa', 'passwords', 'privacy', 'security', 'backup', 'download'];
const browser = await puppeteer.launch({ executablePath: CHROME, headless: true, args: GPU_ARGS });

// ---------------------------------------------------------------- desktop, live 3D
{
  // headless Chrome reports an 800x600 screen, which would start on the medium tier: test high
  const { page, log } = await open(browser, { width: 1440, height: 900, query: '?debug&tier=high' });
  const fcp = await page.evaluate(() => performance.getEntriesByName('first-contentful-paint')[0]?.startTime || 0);
  const ctaVisible = await page.evaluate(() => {
    const a = document.querySelector('.hero-text .btn--primary');
    const r = a.getBoundingClientRect();
    return r.width > 0 && r.top >= 0 && r.bottom <= innerHeight && a.getAttribute('href');
  });
  check('hero CTA in the HTML and on screen before the 3D scene loads', ctaVisible === '#download', `href ${ctaVisible}`);
  const t0 = Date.now();
  const mode = await waitMode(page, ['live', 'failed', 'static']);
  check('desktop: 3D scene goes live on a GPU', mode === 'live', `mode ${mode} after ${Date.now() - t0} ms`);
  const gpu = await page.evaluate(() => {
    const gl = document.createElement('canvas').getContext('webgl2');
    const e = gl.getExtension('WEBGL_debug_renderer_info');
    return e ? gl.getParameter(e.UNMASKED_RENDERER_WEBGL) : '?';
  });
  report.metrics.gpu = gpu;
  report.metrics.fcpMs = Math.round(fcp);
  report.metrics.lcpMs = Math.round(await page.evaluate(() => window.__lcp));
  check('LCP under 2.5 s (local, desktop)', report.metrics.lcpMs < 2500, `${report.metrics.lcpMs} ms, FCP ${report.metrics.fcpMs} ms`);

  await sleep(4000); // background loading of the remaining chapters
  const initialAssets = log.requests.filter((u) => /\/assets\/(models|textures|screens)\//.test(u));

  // layout + screenshots at every chapter
  const problems = [];
  for (const id of CHAPTERS) {
    await scrollToChapter(page, id, 0.6);
    problems.push(...(await layoutProblems(page)));
    const info = await page.evaluate(() => {
      const r = window.__authScene?.renderer?.info?.render;
      return { calls: r?.calls, triangles: r?.triangles, live: document.documentElement.classList.contains('is-live') };
    });
    report.metrics[`render_${id}`] = info;
    await page.screenshot({ path: join(OUT, `desktop-${id}.png`) });
  }
  check('desktop: text and 3D stage never overlap, no horizontal overflow', problems.length === 0, problems.join('; '));
  const notLive = CHAPTERS.filter((id) => !report.metrics[`render_${id}`].live);
  check('desktop: every chapter shows the live scene (all assets loaded)', notLive.length === 0, notLive.join(', '));
  const maxCalls = Math.max(...CHAPTERS.map((id) => report.metrics[`render_${id}`].calls || 0));
  const maxTris = Math.max(...CHAPTERS.map((id) => report.metrics[`render_${id}`].triangles || 0));
  report.metrics.maxDrawCalls = maxCalls;
  report.metrics.maxTriangles = maxTris;

  // reversible: the same scroll position gives the same scene going down and coming back up
  const stateAt = async () => {
    await sleep(1600);
    return page.evaluate(() => JSON.stringify(window.__authScene.choreo.state, (k, v) => (k === '_gsap' ? undefined : v)));
  };
  await scrollToChapter(page, 'passwords', 0.5);
  const down = await stateAt();
  await scrollToChapter(page, 'backup', 0.5);
  await scrollToChapter(page, 'passwords', 0.5);
  const up = await stateAt();
  const diff = (() => {
    const a = JSON.parse(down);
    const b = JSON.parse(up);
    let m = 0;
    for (const k of Object.keys(a)) for (const f of Object.keys(a[k])) m = Math.max(m, Math.abs(a[k][f] - b[k][f]));
    return m;
  })();
  check('scroll journey is reversible (same state down and back up)', diff < 1e-3, `max difference ${diff.toExponential(2)}`);

  // frame timing while scrolling the whole journey (~8 s)
  await page.evaluate(() => window.scrollTo(0, 0));
  await sleep(1500);
  const frames = await page.evaluate(
    () =>
      new Promise((done) => {
        const max = document.documentElement.scrollHeight - innerHeight;
        const dur = 8000;
        const t0 = performance.now();
        const deltas = [];
        let last = t0;
        function step(t) {
          deltas.push(t - last);
          last = t;
          const p = Math.min((t - t0) / dur, 1);
          window.scrollTo(0, p * max);
          if (p < 1) requestAnimationFrame(step);
          else done(deltas.slice(2));
        }
        requestAnimationFrame(step);
      }),
  );
  frames.sort((a, b) => a - b);
  const med = frames[frames.length >> 1];
  const p95 = frames[Math.floor(frames.length * 0.95)];
  report.metrics.scrollFrameMs = { median: +med.toFixed(1), p95: +p95.toFixed(1), fps: +(1000 / med).toFixed(1), frames: frames.length };
  report.metrics.quality = await page.evaluate(() => window.__authScene?.tier);
  check('desktop: high tier holds ~60 fps while scrolling the journey (median frame <= 20 ms)', med <= 20 && report.metrics.quality === 'high',
    `median ${med.toFixed(1)} ms, p95 ${p95.toFixed(1)} ms, tier ${report.metrics.quality}`);

  // privacy: no external requests, cookies or storage; CSP clean
  // blob: URLs are same-origin textures GLTFLoader unpacks from the GLB files
  const external = log.requests.filter((u) => !u.startsWith(BASE) && !u.startsWith(`blob:${BASE}`));
  check('no requests to other origins', external.length === 0, external.slice(0, 3).join(', '));
  const cookies = await page.cookies();
  const storage = await page.evaluate(() => localStorage.length + sessionStorage.length);
  check('no cookies, localStorage or sessionStorage', cookies.length === 0 && storage === 0, `${cookies.length} cookies, ${storage} storage keys`);
  const csp = await page.evaluate(() => window.__csp);
  check('no Content-Security-Policy violations', csp.length === 0, csp.slice(0, 3).join('; '));
  check('no console errors', log.errors.length === 0, log.errors.slice(0, 3).join('; '));

  // asset weights (uncompressed bytes from disk; JS/CSS/HTML also gzipped, as nginx sends them)
  const size = (u) => {
    const p = join(DIR, decodeURIComponent(new URL(u).pathname));
    return existsSync(p) ? statSync(p).size : 0;
  };
  const uniq = [...new Set(log.requests)];
  const threeD = uniq.filter((u) => /\/assets\/(models|textures)\//.test(u));
  report.metrics.models3dBytes = threeD.reduce((s, u) => s + size(u), 0);
  report.metrics.initial3dBytes = [...new Set(initialAssets)].filter((u) => /phone|logo|studio/.test(u)).reduce((s, u) => s + size(u), 0);
  report.metrics.screensBytes = uniq.filter((u) => /\/assets\/screens\//.test(u)).reduce((s, u) => s + size(u), 0);
  const gz = (u) => {
    const p = join(DIR, decodeURIComponent(new URL(u).pathname));
    return existsSync(p) ? gzipSync(readFileSync(p), { level: 6 }).length : 0;
  };
  report.metrics.jsGzipBytes = uniq.filter((u) => u.endsWith('.js')).reduce((s, u) => s + gz(u), 0);
  check('initial 3D assets under 3 MB, all 3D assets under 10 MB',
    report.metrics.initial3dBytes < 3e6 && report.metrics.models3dBytes < 10e6,
    `hero ${Math.round(report.metrics.initial3dBytes / 1024)} KB, all models+environment ${Math.round(report.metrics.models3dBytes / 1024)} KB`);

  // pause control, keyboard
  await page.evaluate(() => window.scrollTo(0, 0));
  await sleep(500);
  await page.focus('.motion-toggle');
  await page.keyboard.press('Enter');
  await sleep(300);
  const paused = await page.evaluate(() => [document.documentElement.classList.contains('is-paused'),
    document.querySelector('.motion-toggle').getAttribute('aria-pressed')]);
  await page.keyboard.press('Enter');
  await sleep(300);
  const resumed = await page.evaluate(() => !document.documentElement.classList.contains('is-paused'));
  check('pause / play control works from the keyboard', paused[0] && paused[1] === 'true' && resumed);

  // context loss falls back to the posters
  await page.evaluate(() => window.__authScene.renderer.getContext().getExtension('WEBGL_lose_context').loseContext());
  await sleep(800);
  const lost = await page.evaluate(() => ({
    mode: document.documentElement.dataset.scene,
    poster: getComputedStyle(document.querySelector('.stage .stage__poster')).opacity,
    canvas: getComputedStyle(document.getElementById('scene')).opacity,
  }));
  check('WebGL context loss: posters shown, no blocked content', lost.mode === 'failed' && lost.poster === '1' && lost.canvas === '0', JSON.stringify(lost));
  await page.close();
}

// ---------------------------------------------------------------- keyboard order
{
  const { page } = await open(browser, { width: 1440, height: 900 });
  const order = [];
  for (let i = 0; i < 12; i++) {
    await page.keyboard.press('Tab');
    order.push(await page.evaluate(() => {
      const el = document.activeElement;
      return (el.getAttribute('aria-label') || el.textContent || el.tagName).trim().replace(/\s+/g, ' ').slice(0, 28);
    }));
  }
  report.metrics.tabOrder = order;
  const expected = ['Skip to content', 'Authenticator', 'Features', 'Backup', 'Security', 'Privacy policy', 'Get the app', 'Download for Android', 'Privacy policy'];
  check('keyboard focus order follows the page', expected.every((t, i) => order[i] === t), order.slice(0, 10).join(' > '));
  const outline = await page.evaluate(() => getComputedStyle(document.activeElement).outlineStyle);
  check('focused element shows a focus ring', outline && outline !== 'none', outline);
  await page.close();
}

// ---------------------------------------------------------------- phones
for (const [w, h] of [[390, 844], [360, 640]]) {
  const { page, log } = await open(browser, { width: w, height: h, mobile: true, query: '?debug' });
  const mode = await waitMode(page, ['live', 'failed', 'static']);
  await sleep(3000);
  const problems = [];
  for (const id of CHAPTERS) {
    await scrollToChapter(page, id, 0.6);
    problems.push(...(await layoutProblems(page)));
    await page.screenshot({ path: join(OUT, `phone${w}-${id}.png`) });
  }
  check(`${w}x${h}: scene ${mode}; no overflow, text clear of the 3D stage`, problems.length === 0 && mode === 'live', problems.join('; ') || mode);
  await page.evaluate(() => window.scrollTo(0, 0));
  await sleep(400);
  await page.tap('.nav-toggle');
  const menu = await page.evaluate(() => [document.querySelector('.nav-toggle').getAttribute('aria-expanded'),
    getComputedStyle(document.getElementById('nav-links')).display]);
  check(`${w}x${h}: menu opens`, menu[0] === 'true' && menu[1] !== 'none', menu.join(' '));
  check(`${w}x${h}: no console errors`, log.errors.length === 0, log.errors.slice(0, 2).join('; '));
  await page.close();
}

// ---------------------------------------------------------------- phone tier, throttled CPU
// Indicative only: the GPU is still this machine's. Real phones must be measured on device.
{
  const { page } = await open(browser, { width: 390, height: 844, mobile: true, query: '?debug&tier=medium' });
  await page.emulateCPUThrottling(4);
  const mode = await waitMode(page, ['live', 'failed', 'static'], 40000);
  await sleep(5000);
  const frames = await page.evaluate(
    () =>
      new Promise((done) => {
        const max = document.documentElement.scrollHeight - innerHeight;
        const dur = 8000;
        const t0 = performance.now();
        const deltas = [];
        let last = t0;
        function step(t) {
          deltas.push(t - last);
          last = t;
          const p = Math.min((t - t0) / dur, 1);
          window.scrollTo(0, p * max);
          if (p < 1) requestAnimationFrame(step);
          else done(deltas.slice(2));
        }
        requestAnimationFrame(step);
      }),
  );
  frames.sort((a, b) => a - b);
  const med = frames[frames.length >> 1];
  const p95 = frames[Math.floor(frames.length * 0.95)];
  const tier = await page.evaluate(() => window.__authScene?.tier || document.documentElement.dataset.scene);
  report.metrics.phoneMediumThrottled = { median: +med.toFixed(1), p95: +p95.toFixed(1), fps: +(1000 / med).toFixed(1), tier, mode };
  check('phone viewport, medium tier, 4x CPU throttle: 30 fps or better while scrolling', mode === 'live' && med <= 34,
    `median ${med.toFixed(1)} ms, p95 ${p95.toFixed(1)} ms, tier ${tier}`);
  await page.close();
}

// ---------------------------------------------------------------- reduced motion
{
  const { page, log } = await open(browser, { width: 1440, height: 900, reduced: true });
  await sleep(1500);
  const st = await page.evaluate(() => ({
    mode: document.documentElement.dataset.scene,
    pinned: getComputedStyle(document.querySelector('.chapter__pin')).position,
    toggle: document.querySelector('.motion-toggle').hidden ? 'hidden' : document.querySelector('.motion-toggle').textContent.trim(),
  }));
  const three = log.requests.some((u) => /three-.*\.js|\.glb/.test(u));
  check('reduced motion: static posters, no 3D downloaded, compact layout', st.mode === 'paused' && !three && st.pinned !== 'sticky', JSON.stringify(st));
  check('reduced motion: explicit "Play 3D" offered', st.toggle === 'Play 3D');
  await page.screenshot({ path: join(OUT, 'reduced-motion.png'), fullPage: false });
  await page.close();
}

// ---------------------------------------------------------------- no WebGL
{
  const b2 = await puppeteer.launch({ executablePath: CHROME, headless: true, args: [...GPU_ARGS, '--disable-3d-apis', '--disable-webgl'] });
  const { page, log } = await open(b2, { width: 1440, height: 900 });
  await sleep(2500);
  const st = await page.evaluate(() => ({
    mode: document.documentElement.dataset.scene,
    posterLoaded: [...document.querySelectorAll('.stage__poster')].slice(0, 1).every((i) => i.complete && i.naturalWidth > 0),
    apk: document.querySelector('a[download]')?.getAttribute('href'),
  }));
  check('no WebGL: static posters, download link intact', st.mode === 'static' && st.posterLoaded && /downloads\/authenticator-.*\.apk/.test(st.apk), JSON.stringify(st));
  check('no WebGL: no console errors', log.errors.length === 0, log.errors.slice(0, 2).join('; '));
  await page.close();
  await b2.close();
}

// ---------------------------------------------------------------- no JavaScript
{
  const { page } = await open(browser, { width: 390, height: 844, mobile: true, js: false });
  await sleep(800);
  const st = await page.evaluate(() => ({
    links: [...document.querySelectorAll('.nav-links a')].filter((a) => a.getBoundingClientRect().width > 0).length,
    posters: [...document.querySelectorAll('.stage__poster')].length,
    apk: document.querySelector('a[download]')?.getAttribute('href'),
    privacy: !!document.querySelector('a[href="privacy.html"]'),
  }));
  check('no JavaScript: nav links reachable, posters, APK and privacy links present', st.links >= 4 && st.posters === 7 && st.apk && st.privacy, JSON.stringify(st));
  await page.screenshot({ path: join(OUT, 'no-js-phone.png') });
  await page.close();
}

// ---------------------------------------------------------------- links, metadata, privacy page
{
  const html = readFileSync(join(DIR, 'index.html'), 'utf8');
  const ids = new Set([...html.matchAll(/\sid="([^"]+)"/g)].map((m) => m[1]));
  const anchors = [...html.matchAll(/href="#([^"]+)"/g)].map((m) => m[1]).filter((a) => !a.startsWith('i-'));
  const missing = anchors.filter((a) => !ids.has(a));
  const privacyHtml = readFileSync(join(DIR, 'privacy.html'), 'utf8');
  const privacyAnchors = [...privacyHtml.matchAll(/href="\.\/#([^"]+)"/g)].map((m) => m[1]).filter((a) => !ids.has(a));
  check('every in-page link and every privacy-page link has a target', missing.length === 0 && privacyAnchors.length === 0, [...missing, ...privacyAnchors].join(', '));
  for (const f of ['privacy.html', 'assets/site.css', 'assets/img/logo.svg', 'assets/fonts/poppins-bold.ttf']) {
    const r = await fetch(BASE + f);
    check(`serves ${f}`, r.status === 200, String(r.status));
  }
  let original = '';
  try {
    original = execFileSync('git', ['-C', ROOT, 'show', 'main:site/privacy.html'], { encoding: 'utf8' });
  } catch {
    original = '';
  }
  check('privacy page unchanged from the live version (git main)', original && original === privacyHtml, original ? '' : 'main branch not found');

  const gradle = readFileSync(join(ROOT, 'app/build.gradle.kts'), 'utf8');
  const version = gradle.match(/versionName\s*=\s*"([^"]+)"/)[1];
  const apk = [join(ROOT, 'app/build/outputs/apk/release/app-release.apk'), join(ROOT, `dist/authenticator-${version}.apk`)].find(existsSync);
  const sha = createHash('sha256').update(readFileSync(apk)).digest('hex');
  check('page names the release APK file, version and SHA-256 (as publish.sh requires)',
    html.includes(`authenticator-${version}.apk`) && html.includes(sha) && html.includes(`Version ${version}`), `${version} ${sha.slice(0, 12)}…`);
}

await browser.close();
server.close();
writeFileSync(join(OUT, 'report.json'), JSON.stringify(report, null, 2));
const failed = results.filter((r) => !r.ok);
console.log(`\n${results.length - failed.length}/${results.length} checks passed. Metrics: ${JSON.stringify(report.metrics.scrollFrameMs)}; report: ${join(OUT, 'report.json')}`);
process.exitCode = failed.length ? 1 : 0;
