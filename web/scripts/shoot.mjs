// Look-development helper: screenshots of the page at scroll positions, on the real GPU.
//   node scripts/shoot.mjs <url> <outDir> <width>x<height> <scrollFractions comma list> [--reduced]
import { mkdir } from 'node:fs/promises';
import { resolve } from 'node:path';
import puppeteer from 'puppeteer-core';

const [url, outDir, size = '1440x900', fracs = '0', ...flags] = process.argv.slice(2);
const [w, h] = size.split('x').map(Number);
const CHROME = process.env.CHROME || 'C:/Program Files/Google/Chrome/Application/chrome.exe';
await mkdir(outDir, { recursive: true });
const browser = await puppeteer.launch({
  executablePath: CHROME,
  headless: true,
  args: ['--use-angle=d3d11', '--enable-gpu', '--ignore-gpu-blocklist', '--enable-unsafe-webgpu', '--hide-scrollbars'],
});
const page = await browser.newPage();
const mobile = w < 700;
await page.setViewport({ width: w, height: h, deviceScaleFactor: mobile ? 2 : 1, isMobile: mobile, hasTouch: mobile });
if (flags.includes('--reduced')) await page.emulateMediaFeatures([{ name: 'prefers-reduced-motion', value: 'reduce' }]);
const logs = [];
page.on('console', (m) => logs.push(`${m.type()}: ${m.text()}`));
page.on('pageerror', (e) => logs.push(`pageerror: ${e.message}`));
page.on('requestfailed', (r) => logs.push(`requestfailed: ${r.url()} ${r.failure()?.errorText}`));
await page.goto(url, { waitUntil: 'load' });
await new Promise((r) => setTimeout(r, 5000));
const info = await page.evaluate(() => {
  const gl = document.createElement('canvas').getContext('webgl2');
  const ext = gl?.getExtension('WEBGL_debug_renderer_info');
  return {
    renderer: ext ? gl.getParameter(ext.UNMASKED_RENDERER_WEBGL) : 'none',
    mode: document.documentElement.dataset.scene,
    classes: document.documentElement.className,
    maxScroll: document.documentElement.scrollHeight - innerHeight,
    overflowX: document.documentElement.scrollWidth > innerWidth,
  };
});
console.log(JSON.stringify(info));
// positions: a fraction of the page (0.5) or a chapter hold point (passwords@1 = end of hold)
for (const f of fracs.split(',')) {
  const y = await page.evaluate((spec, max) => {
    if (!spec.includes('@')) return Math.round(Number(spec) * max);
    const [id, t] = spec.split('@');
    const sec = document.querySelector(`[data-chapter="${id}"]`) || document.getElementById(id);
    const top = sec.getBoundingClientRect().top + scrollY;
    const hold = Math.max(0, sec.offsetHeight - innerHeight);
    return Math.round(top + Number(t) * hold);
  }, f, info.maxScroll);
  await page.evaluate((yy) => window.scrollTo(0, yy), y);
  await new Promise((r) => setTimeout(r, 1800));
  const file = resolve(outDir, `${w}x${h}-${f.replace(/[.@]/g, '_')}.png`);
  await page.screenshot({ path: file });
  console.log('shot', file);
}
console.log(logs.join('\n'));
await browser.close();
