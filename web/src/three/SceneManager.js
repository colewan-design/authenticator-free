// One persistent WebGL canvas for the whole page. Owns the renderer, scene, camera,
// loaders and the single render loop (GSAP's ticker: no competing requestAnimationFrame
// loops). Three.js objects stay in plain fields here, never in the UI store.
import * as THREE from 'three';
import gsap from 'gsap';
import { TIERS, lowerTier } from '../ui/quality.js';
import { Actors } from './actors.js';
import { AnimationController } from './AnimationController.js';
import { CameraController } from './CameraController.js';
import { Choreography } from './Choreography.js';
import { ModelLoader } from './ModelLoader.js';
import { ResourceManager } from './ResourceManager.js';

const NEEDS = {
  hero: ['phone', 'logo'],
  twofa: ['phone', 'cards'],
  passwords: ['phone', 'vault', 'screen:passwords'],
  privacy: ['phone', 'enclosure'],
  security: ['phone', 'shield'],
  backup: ['phone', 'capsule', 'screen:backup'],
  download: ['phone', 'screen:passwords', 'screen:settings'],
};

export class SceneManager {
  constructor({ canvas, store, tier, onFallback }) {
    this.canvas = canvas;
    this.store = store;
    this.tier = tier;
    this.onFallback = onFallback;
    this.paused = false;
    this.dirty = true;
    this.lastScroll = -1;
    this.frames = [];
    this.lastFrame = 0;
    this.intro = { reveal: 0, logo: 0, brightness: 0.12 };
    this.loaded = new Set();
    this._tick = () => this.tick();
    this._onResize = () => this.resize();
    this._onLost = (e) => {
      e.preventDefault();
      this.fallback('WebGL context lost');
    };
    this._onVisibility = () => {
      this.dirty = true;
    };
  }

  async init() {
    const cfg = TIERS[this.tier];
    const r = new THREE.WebGLRenderer({
      canvas: this.canvas,
      antialias: cfg.aa,
      alpha: true,
      stencil: false,
      powerPreference: 'high-performance',
    });
    this.renderer = r;
    r.outputColorSpace = THREE.SRGBColorSpace;
    r.toneMapping = THREE.NeutralToneMapping;
    r.toneMappingExposure = 1.0;
    r.setClearColor(0x000000, 0);
    r.localClippingEnabled = true;
    if ('transmissionResolutionScale' in r) r.transmissionResolutionScale = 0.6;
    this.canvas.addEventListener('webglcontextlost', this._onLost);
    document.addEventListener('visibilitychange', this._onVisibility);

    this.resources = new ResourceManager();
    this.loader = new ModelLoader(r, this.resources);
    this.anim = new AnimationController();
    this.scene = new THREE.Scene();
    this.choreo = new Choreography({ onRefresh: () => (this.dirty = true) });
    this.cam = new CameraController(this.choreo.designAspect);
    this.cam.enableParallax(cfg.parallax);
    this.actors = new Actors({
      scene: this.scene,
      anim: this.anim,
      loader: this.loader,
      resources: this.resources,
      tier: this.tier,
    });
    this.resize();
    window.addEventListener('resize', this._onResize);

    // a little directional definition on top of the baked studio reflections
    const key = new THREE.DirectionalLight(0xffffff, 0.55);
    key.position.set(-0.5, 0.9, 0.7);
    this.scene.add(key);
    this.scene.add(new THREE.HemisphereLight(0xffffff, 0xdde3f5, 0.25));

    // hero first: environment, phone + pedestal + glass shield, logo, the 2FA screenshot
    const small = cfg.textures === 'small';
    const [env, phone, logo] = await Promise.all([
      this.loader.environment(),
      this.loader.model('phone'),
      this.loader.model('logo'),
      this.actors.loadScreen('twofa', small),
    ]);
    this.scene.environment = env;
    this.actors.addPhone(phone);
    this.actors.addLogo(logo);
    this.markLoaded('phone', 'logo', 'screen:twofa');

    this.choreo.start();
    if (window.scrollY > 40) this.skipIntro();
    await this.renderer.compileAsync(this.scene, this.cam.camera);
    gsap.ticker.add(this._tick);
    if (this.intro.reveal < 1) this.playIntro();
    this.loadRest(small);
  }

  playIntro() {
    this.introTl = gsap
      .timeline({ onComplete: () => (this.introTl = null) })
      .to(this.intro, { reveal: 1, duration: 2.0, ease: 'none' }, 0)
      .to(this.intro, { logo: 1, duration: 1.7, ease: 'none' }, 0.3)
      .to(this.intro, { brightness: 1, duration: 0.7, ease: 'power1.out' }, 1.4);
  }

  skipIntro() {
    this.introTl?.progress(1);
    Object.assign(this.intro, { reveal: 1, logo: 0, brightness: 1 });
  }

  async loadRest(small) {
    const A = this.actors;
    const L = this.loader;
    const steps = [
      async () => A.addCards(await L.model('otp-cards')),
      async () => {
        const [v, c] = await Promise.all([L.model('vault'), L.model('category-cards'), A.loadScreen('passwords', small)]);
        A.addVault(v, c);
        this.markLoaded('screen:passwords');
      },
      async () => A.addEnclosure(await L.model('enclosure')),
      async () => {
        const [s, f] = await Promise.all([L.model('shield'), L.model('fingerprint')]);
        A.addShield(s, f);
      },
      async () => {
        const [c] = await Promise.all([L.model('backup-capsule'), A.loadScreen('backup', small)]);
        A.addCapsule(c);
        this.markLoaded('screen:backup');
      },
      async () => {
        await Promise.all([A.loadScreen('category', small), A.loadScreen('settings', small)]);
        this.markLoaded('screen:category', 'screen:settings');
      },
    ];
    for (const step of steps) {
      if (this.disposed) return;
      try {
        await step();
        for (const a of A.ready) this.markLoaded(a);
        await this.renderer.compileAsync(this.scene, this.cam.camera);
      } catch (err) {
        // a missing model only costs its chapter: that stage keeps its poster
        this.store.set({ failures: [...this.store.get().failures, String(err?.message || err)] });
      }
      this.dirty = true;
    }
  }

  markLoaded(...names) {
    for (const n of names) this.loaded.add(n);
    const loaded = { ...this.store.get().loaded };
    for (const n of names) loaded[n] = true;
    this.store.set({ loaded });
    for (const L of this.choreo.layout) {
      L.stage.classList.toggle('is-live', this.chapterReady(L.id));
    }
  }

  chapterReady(id) {
    return NEEDS[id].every((n) => this.loaded.has(n));
  }

  resize() {
    const cfg = TIERS[this.tier];
    const w = window.innerWidth;
    const h = window.innerHeight;
    const budget = Math.sqrt(cfg.maxPixels / (w * h));
    const dpr = Math.max(0.75, Math.min(window.devicePixelRatio || 1, cfg.dpr, budget));
    this.renderer.setPixelRatio(dpr);
    this.renderer.setSize(w, h, false);
    this.viewW = w;
    this.viewH = h;
    this.dirty = true;
  }

  tick() {
    if (this.paused || this.disposed || document.hidden) return;
    const s = this.choreo.scroll;
    const seg = this.choreo.segment(s);
    const rect = this.choreo.focal(seg, s);
    const scr = this.choreo.screens(seg);
    const ctx = {
      now: Date.now(),
      reveal: this.intro.reveal,
      logo: this.intro.logo,
      brightness: this.intro.brightness,
      screenA: scr.a,
      screenB: scr.b,
      screenMix: scr.mix,
      finaleScreens: this.choreo.finaleScreens,
      motion: true,
    };
    const continuous = this.actors.apply(this.choreo.state, ctx);
    const moving = this.cam.apply(this.choreo.state.cam, rect, this.viewW, this.viewH);

    // show the canvas only where every asset of the visible chapter(s) is ready;
    // elsewhere the stage keeps its poster
    const ready =
      this.chapterReady(this.choreo.chapters[seg.i]) &&
      (seg.t === 0 || this.chapterReady(this.choreo.chapters[Math.min(seg.i + 1, 6)]));
    document.documentElement.classList.toggle('is-live', ready);

    const scrolling = Math.abs(s - this.lastScroll) > 0.05;
    this.lastScroll = s;
    if (!(this.dirty || scrolling || continuous || moving || this.introTl)) {
      this.lastFrame = 0;
      return;
    }
    this.dirty = false;
    this.renderer.render(this.scene, this.cam.camera);
    this.store.set({ progress: s / (this.choreo.maxScroll || 1) });
    this.watchFrameRate();
  }

  /** Steps down a tier (or to the posters) if frames stay slow. */
  watchFrameRate() {
    const now = performance.now();
    if (this.lastFrame) this.frames.push(now - this.lastFrame);
    this.lastFrame = now;
    if (this.frames.length < 45) return;
    const sorted = [...this.frames].sort((a, b) => a - b);
    const median = sorted[sorted.length >> 1];
    this.frames.length = 0;
    if (median <= 42) return; // ~24 fps or better
    const next = lowerTier(this.tier);
    if (!next) {
      this.fallback('frame rate too low');
      return;
    }
    this.tier = next;
    this.store.set({ quality: next });
    this.actors.setTier(next);
    this.cam.enableParallax(TIERS[next].parallax);
    this.resize();
  }

  pause() {
    this.paused = true;
    this.introTl?.progress(1);
    this.cam.enableParallax(false);
  }

  resume() {
    this.paused = false;
    this.cam.enableParallax(TIERS[this.tier].parallax);
    this.dirty = true;
    this.frames.length = 0;
    this.lastFrame = 0;
  }

  fallback(reason) {
    if (this.disposed) return;
    this.dispose();
    this.onFallback?.(reason);
  }

  dispose() {
    if (this.disposed) return;
    this.disposed = true;
    gsap.ticker.remove(this._tick);
    this.introTl?.kill();
    window.removeEventListener('resize', this._onResize);
    document.removeEventListener('visibilitychange', this._onVisibility);
    this.canvas.removeEventListener('webglcontextlost', this._onLost);
    this.choreo?.dispose();
    this.cam?.dispose();
    this.anim?.dispose();
    this.resources?.disposeAll();
    this.scene?.clear();
    this.renderer?.renderLists.dispose();
    this.renderer?.dispose();
    document.documentElement.classList.remove('is-live');
    for (const el of document.querySelectorAll('.stage.is-live')) el.classList.remove('is-live');
  }
}
