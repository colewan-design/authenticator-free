// Entry point. The page is complete HTML without this script: every chapter has its text
// and a poster, the APK link and the privacy page are plain links. This script adds the
// menu, then (only on capable devices, after the page has loaded) the 3D scene.
import './styles/main.css';
import { fail, store } from './state/store.js';
import { initMotionToggle } from './ui/motion.js';
import { initNav } from './ui/nav.js';
import { initialTier, staticReason } from './ui/quality.js';

const html = document.documentElement;
html.classList.remove('no-js');
initNav(store);

const reduced = matchMedia('(prefers-reduced-motion: reduce)');
const canvas = document.getElementById('scene');
const loaderEl = document.querySelector('.scene-loader');
let scene = null;
let starting = null;

const motion = initMotionToggle({
  startPaused: reduced.matches,
  onPause: pause,
  onPlay: play,
});

function setMode(mode) {
  store.set({ mode });
  html.dataset.scene = mode;
}

/** Posters in place, without changing the layout (used after a runtime failure). */
function toPosters(reason) {
  if (reason) fail(reason);
  html.classList.add('is-paused');
  html.classList.remove('is-live');
  loaderEl.hidden = true;
  scene = null;
  setMode('failed');
  motion.hide();
}

async function start() {
  if (scene || starting) return starting;
  const reason = staticReason();
  if (reason) {
    // compact static layout, posters only
    html.classList.add('is-static');
    html.classList.remove('force-motion');
    setMode('static');
    fail(reason);
    motion.hide();
    return null;
  }
  // ?tier=medium|low forces a lower starting tier (testing); the runtime may still step down
  const forced = new URLSearchParams(location.search).get('tier');
  const tier = store.get().quality || (['high', 'medium', 'low'].includes(forced) ? forced : initialTier());
  store.set({ quality: tier });
  setMode('loading');
  loaderEl.hidden = false;
  starting = (async () => {
    try {
      const { SceneManager } = await import('./three/SceneManager.js');
      scene = new SceneManager({ canvas, store, tier, onFallback: toPosters });
      await scene.init();
      // test hook for scripts/check-site.mjs (renderer stats), only with ?debug
      if (new URLSearchParams(location.search).has('debug')) window.__authScene = scene;
      html.classList.remove('is-paused');
      setMode('live');
      motion.show();
    } catch (err) {
      console.warn('3D scene unavailable:', err);
      scene?.dispose();
      toPosters(String(err?.message || err));
    } finally {
      loaderEl.hidden = true;
      starting = null;
    }
    return scene;
  })();
  return starting;
}

function pause() {
  html.classList.add('is-paused');
  scene?.pause();
  setMode('paused');
}

async function play() {
  if (reduced.matches) html.classList.add('force-motion');
  html.classList.remove('is-paused');
  if (scene) {
    scene.resume();
    setMode('live');
  } else {
    await start();
  }
}

reduced.addEventListener('change', () => {
  if (reduced.matches && scene) {
    motion.set(true);
    pause();
  }
});

window.addEventListener('pagehide', (e) => {
  // a page restored from the back/forward cache keeps its scene
  if (!e.persisted) scene?.dispose();
});

function boot() {
  if (reduced.matches) {
    // respect the preference: static posters until the visitor presses "Play 3D"
    html.classList.add('is-paused');
    setMode('paused');
    if (!staticReason()) motion.show();
    return;
  }
  const go = () => start();
  if ('requestIdleCallback' in window) requestIdleCallback(go, { timeout: 1500 });
  else setTimeout(go, 300);
}

if (document.readyState === 'complete') boot();
else window.addEventListener('load', boot, { once: true });
