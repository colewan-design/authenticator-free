// Drives the Blender animation clips (PhoneReveal, CardSpread, VaultOpen, EnclosureForm,
// ShieldAssemble, FingerprintPulse, BackupSeal, FinalReveal) by progress, not by time:
// scroll position sets each clip's time directly, so scrolling back plays them in reverse.
import * as THREE from 'three';

export class AnimationController {
  constructor() {
    this.entries = []; // { mixer, actions: Map(name -> {action, duration}) }
    this.last = new Map();
  }

  /** Register a loaded GLB; returns a setter for its clips. */
  add(gltf) {
    const mixer = new THREE.AnimationMixer(gltf.scene);
    const actions = new Map();
    for (const clip of gltf.animations) {
      const action = mixer.clipAction(clip);
      action.setLoop(THREE.LoopOnce, 1);
      action.clampWhenFinished = true;
      action.play();
      action.paused = true;
      actions.set(clip.name, { action, duration: clip.duration, key: `${gltf.scene.uuid}:${clip.name}` });
    }
    mixer.update(0);
    const entry = { mixer, actions };
    this.entries.push(entry);
    return entry;
  }

  /** Set clip `name` of `entry` to progress p (0..1). Cheap when unchanged. */
  set(entry, name, p) {
    const a = entry?.actions.get(name);
    if (!a) return false;
    const t = Math.min(Math.max(p, 0), 1) * a.duration;
    if (this.last.get(a.key) === t) return false;
    this.last.set(a.key, t);
    a.action.time = Math.min(t, a.duration - 1e-4);
    entry.mixer.update(0);
    return true;
  }

  dispose() {
    for (const { mixer } of this.entries) mixer.stopAllAction();
    this.entries = [];
    this.last.clear();
  }
}
