// A small observable store for UI state (the plan's Pinia stores, without a framework):
// scroll progress, active chapter, load progress, failures, quality tier, motion.
// Three.js objects never live here: SceneManager keeps them in plain, non-reactive fields.

export function createStore(initial) {
  let state = { ...initial };
  const listeners = new Set();
  return {
    get: () => state,
    set(patch) {
      const next = { ...state, ...patch };
      const changed = Object.keys(patch).some((k) => next[k] !== state[k]);
      state = next;
      if (changed) for (const fn of listeners) fn(state);
    },
    subscribe(fn) {
      listeners.add(fn);
      return () => listeners.delete(fn);
    },
  };
}

export const store = createStore({
  // 'pending' | 'static' | 'loading' | 'live' | 'paused' | 'failed'
  mode: 'pending',
  quality: null, // 'high' | 'medium' | 'low'
  reducedMotion: false,
  activeChapter: 'hero',
  progress: 0, // 0..1 over the scroll journey
  loaded: {}, // asset name -> true
  failures: [], // human-readable reasons, newest last
});

export function fail(reason) {
  const { failures } = store.get();
  store.set({ failures: [...failures, reason] });
}
