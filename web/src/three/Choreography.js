// Maps native scroll to the scene with one GSAP timeline scrubbed by ScrollTrigger.
// Timeline time is measured in scroll pixels, so tl.time() is a smoothed scroll position:
// the same value places the 3D composition inside the current stage box of the page and
// picks which real screenshots the phone shows. Scrolling back reverses everything.
import gsap from 'gsap';
import { ScrollTrigger } from 'gsap/ScrollTrigger';
import POSES from './poses.json';

gsap.registerPlugin(ScrollTrigger);

const KEYS = Object.keys(POSES.hidden);

function merge(base, over) {
  const out = {};
  for (const k of KEYS) out[k] = { ...base[k], ...(over?.[k] || {}) };
  return out;
}

export function snapshot(chapter, which) {
  const p = POSES.poses[chapter];
  if (which === 'poster') {
    const spec = p.poster;
    if (typeof spec === 'string') return merge(POSES.hidden, p[spec]);
    const base = merge(POSES.hidden, p[spec.from]);
    for (const k of Object.keys(spec)) if (k !== 'from') Object.assign(base[k], spec[k]);
    return base;
  }
  return merge(POSES.hidden, p[which]);
}

function same(a, b) {
  for (const k of Object.keys(a)) if (a[k] !== b[k]) return false;
  return true;
}

export class Choreography {
  constructor({ onRefresh } = {}) {
    this.chapters = POSES.chapters;
    this.designAspect = POSES.designAspect;
    this.screensOf = POSES.screens;
    this.finaleScreens = POSES.finaleScreens;
    this.state = snapshot('hero', 'enter');
    this.enter = Object.fromEntries(this.chapters.map((c) => [c, snapshot(c, 'enter')]));
    this.exit = Object.fromEntries(this.chapters.map((c) => [c, snapshot(c, 'exit')]));
    this.onRefresh = onRefresh;
    this.layout = [];
    this._refresh = () => this.build();
  }

  measure() {
    const sy = window.scrollY;
    this.layout = this.chapters.map((id) => {
      const sec = document.querySelector(`[data-chapter="${id}"]`);
      const pin = sec.querySelector('.chapter__pin');
      const stage = sec.querySelector('.stage');
      const sr = sec.getBoundingClientRect();
      const pr = pin.getBoundingClientRect();
      const st = stage.getBoundingClientRect();
      const sticky = getComputedStyle(pin).position === 'sticky';
      return {
        id,
        stage,
        top: sr.top + sy,
        height: sr.height,
        pinH: pr.height,
        sticky,
        // stage box relative to the pin's top-left
        sx: st.left,
        sy: st.top - pr.top,
        sw: st.width,
        sh: st.height,
      };
    });
    // A pin un-sticks exactly one pin height (100svh) before the next section reaches the
    // top; use that, not innerHeight, which grows when mobile browser bars hide.
    this.vh = this.layout[0]?.sticky ? this.layout[0].pinH : window.innerHeight;
  }

  build() {
    const progress = this.tl ? this.tl.time() : window.scrollY;
    this.st?.kill();
    this.tl?.kill();
    this.measure();
    const tl = gsap.timeline({ paused: true });
    const L = this.layout;
    const n = L.length;
    for (let i = 0; i < n; i++) {
      const c = this.chapters[i];
      const holdStart = L[i].top;
      const holdLen = Math.max(1, L[i].top + L[i].height - L[i].pinH - L[i].top);
      for (const k of KEYS) {
        if (same(this.enter[c][k], this.exit[c][k])) continue;
        tl.fromTo(this.state[k], { ...this.enter[c][k] },
          { ...this.exit[c][k], duration: holdLen, ease: 'sine.inOut', immediateRender: false }, holdStart);
      }
      if (i < n - 1) {
        const next = this.chapters[i + 1];
        const tStart = L[i + 1].top - this.vh;
        const tLen = Math.max(1, this.vh);
        for (const k of KEYS) {
          if (same(this.exit[c][k], this.enter[next][k])) continue;
          tl.fromTo(this.state[k], { ...this.exit[c][k] },
            { ...this.enter[next][k], duration: tLen, ease: 'power2.inOut', immediateRender: false }, tStart);
        }
      }
    }
    const maxScroll = Math.max(1, ScrollTrigger.maxScroll(window));
    tl.to({}, { duration: 0 }, maxScroll);
    this.tl = tl;
    this.maxScroll = maxScroll;
    this.st = ScrollTrigger.create({
      start: 0,
      end: maxScroll,
      scrub: 0.6,
      animation: tl,
    });
    tl.time(Math.min(progress, maxScroll), false);
    this.onRefresh?.();
  }

  start() {
    this.build();
    ScrollTrigger.addEventListener('refresh', this._refresh);
    // web fonts change section heights: measure again once they are in
    document.fonts?.ready.then(() => ScrollTrigger.refresh());
  }

  /** Smoothed scroll position (px). */
  get scroll() {
    return this.tl ? this.tl.time() : window.scrollY;
  }

  /** Which chapter we are in at scroll s, and how far into the transition to the next. */
  segment(s = this.scroll) {
    const L = this.layout;
    let i = 0;
    for (let k = 0; k < L.length; k++) if (s >= L[k].top - this.vh) i = k;
    // inside chapter k's own range, or in the transition from k-1
    const k = i;
    if (k > 0 && s < L[k].top) {
      const t = (s - (L[k].top - this.vh)) / this.vh;
      return { i: k - 1, t: Math.min(Math.max(t, 0), 1) };
    }
    return { i: k, t: 0 };
  }

  stageRect(idx, s) {
    const L = this.layout[idx];
    let top;
    if (L.sticky) {
      if (s < L.top) top = L.top - s;
      else if (s <= L.top + L.height - L.pinH) top = 0;
      else top = L.top + L.height - L.pinH - s;
    } else {
      top = L.top - s;
    }
    return { x: L.sx, y: top + L.sy, w: L.sw, h: L.sh };
  }

  /** Stage box the composition is framed into: between two stages while transitioning. */
  focal(seg, s = this.scroll) {
    const a = this.stageRect(seg.i, s);
    if (seg.t <= 0 || seg.i >= this.layout.length - 1) return a;
    const b = this.stageRect(seg.i + 1, s);
    const t = seg.t * seg.t * (3 - 2 * seg.t);
    return { x: a.x + (b.x - a.x) * t, y: a.y + (b.y - a.y) * t, w: a.w + (b.w - a.w) * t, h: a.h + (b.h - a.h) * t };
  }

  screens(seg) {
    const a = this.screensOf[this.chapters[seg.i]];
    const next = this.chapters[Math.min(seg.i + 1, this.chapters.length - 1)];
    const b = this.screensOf[next];
    // cross-fade in the middle third of the transition
    const mix = Math.min(Math.max((seg.t - 0.33) / 0.34, 0), 1);
    return { a, b, mix: a === b ? 0 : mix };
  }

  dispose() {
    ScrollTrigger.removeEventListener('refresh', this._refresh);
    this.st?.kill();
    this.tl?.kill();
  }
}
