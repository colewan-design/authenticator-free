// Loads the locally hosted GLB models (Meshopt-compressed), the baked studio environment
// and the real app screenshots. Everything comes from this origin; no CDN.
import * as THREE from 'three';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { HDRLoader } from 'three/addons/loaders/HDRLoader.js';
import { MeshoptDecoder } from 'three/addons/libs/meshopt_decoder.module.js';

const BASE = new URL('assets/', document.baseURI).href;

export class ModelLoader {
  constructor(renderer, resources) {
    this.renderer = renderer;
    this.resources = resources;
    this.manager = new THREE.LoadingManager();
    this.gltf = new GLTFLoader(this.manager);
    this.gltf.setMeshoptDecoder(MeshoptDecoder);
    this.hdr = new HDRLoader(this.manager);
    this.textures = new THREE.TextureLoader(this.manager);
    this.cache = new Map();
    this.maxAnisotropy = Math.min(8, renderer.capabilities.getMaxAnisotropy());
  }

  model(name) {
    if (!this.cache.has(name)) {
      const p = this.gltf.loadAsync(`${BASE}models/${name}.glb`).then((g) => {
        this.resources.trackObject(g.scene);
        return g;
      });
      this.cache.set(name, p);
    }
    return this.cache.get(name);
  }

  async environment() {
    const tex = await this.hdr.loadAsync(`${BASE}textures/studio.hdr`);
    tex.mapping = THREE.EquirectangularReflectionMapping;
    const pmrem = new THREE.PMREMGenerator(this.renderer);
    const env = pmrem.fromEquirectangular(tex).texture;
    tex.dispose();
    pmrem.dispose();
    return this.resources.track(env);
  }

  /** Real app screenshot for a phone screen (UVs follow glTF: no vertical flip). */
  screen(name, small = false) {
    const key = `screen:${name}:${small}`;
    if (!this.cache.has(key)) {
      const file = `${BASE}screens/${name}${small ? '-540' : ''}.webp`;
      const p = this.textures.loadAsync(file).then((t) => {
        t.flipY = false;
        t.colorSpace = THREE.SRGBColorSpace;
        t.anisotropy = this.maxAnisotropy;
        t.generateMipmaps = true;
        t.minFilter = THREE.LinearMipmapLinearFilter;
        return this.resources.track(t);
      });
      this.cache.set(key, p);
    }
    return this.cache.get(key);
  }
}
