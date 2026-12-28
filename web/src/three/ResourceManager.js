// Tracks every GPU resource the scene creates so it can all be released at once
// (on fallback, context loss or page hide). Nothing here is reactive.

export class ResourceManager {
  constructor() {
    this.items = new Set();
  }

  track(resource) {
    if (resource && typeof resource.dispose === 'function') this.items.add(resource);
    return resource;
  }

  /** Track geometries, materials and textures used below an Object3D. */
  trackObject(root) {
    root.traverse((obj) => {
      if (obj.geometry) this.track(obj.geometry);
      const mats = Array.isArray(obj.material) ? obj.material : obj.material ? [obj.material] : [];
      for (const m of mats) {
        this.track(m);
        for (const key of Object.keys(m)) {
          const v = m[key];
          if (v && v.isTexture) this.track(v);
        }
        if (m.uniforms) {
          for (const u of Object.values(m.uniforms)) if (u.value && u.value.isTexture) this.track(u.value);
        }
      }
    });
    return root;
  }

  disposeAll() {
    for (const r of this.items) {
      try {
        r.dispose();
      } catch {
        /* already gone with the context */
      }
    }
    this.items.clear();
  }
}
