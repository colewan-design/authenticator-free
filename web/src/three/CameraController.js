// Places the camera from the choreography state and maps the composition onto the
// current "stage" box of the page with a view offset: the canvas covers the viewport,
// but the product is framed inside the stage element beside (or below) the text.
import * as THREE from 'three';

const DEG = Math.PI / 180;

/** Vertical field of view that fits the pose's subject box (cam.w x cam.h metres at the
 *  target) inside a stage of this aspect: "contain" framing for any screen shape. */
export function fitFov(cam, aspect, dx, dy, dz) {
  if (!cam.w || !cam.h) return cam.fov;
  const d = Math.hypot(dx, dy, dz);
  const t = Math.max(cam.h / 2 / d, cam.w / 2 / (d * aspect));
  return (2 * Math.atan(t)) / DEG;
}

export class CameraController {
  constructor(designAspect) {
    this.camera = new THREE.PerspectiveCamera(30, 1, 0.01, 8);
    this.designAspect = designAspect;
    this.target = new THREE.Vector3();
    this.pointer = { x: 0, y: 0, sx: 0, sy: 0 };
    this.parallax = false;
    this._onPointer = (e) => {
      this.pointer.x = (e.clientX / window.innerWidth) * 2 - 1;
      this.pointer.y = (e.clientY / window.innerHeight) * 2 - 1;
    };
  }

  enableParallax(on) {
    if (on === this.parallax) return;
    this.parallax = on;
    if (on) window.addEventListener('pointermove', this._onPointer, { passive: true });
    else {
      window.removeEventListener('pointermove', this._onPointer);
      this.pointer.x = this.pointer.y = 0;
    }
  }

  /** Returns true while the parallax is still easing (needs another frame). */
  apply(cam, rect, viewW, viewH) {
    const p = this.pointer;
    p.sx += (p.x - p.sx) * 0.06;
    p.sy += (p.y - p.sy) * 0.06;
    const moving = Math.abs(p.x - p.sx) > 1e-3 || Math.abs(p.y - p.sy) > 1e-3;

    const c = this.camera;
    this.target.set(cam.tx, cam.ty, cam.tz);
    c.position.set(cam.x, cam.y, cam.z);
    if (this.parallax) {
      // orbit a few degrees around the target with the pointer
      const off = c.position.clone().sub(this.target);
      off.applyAxisAngle(new THREE.Vector3(0, 1, 0), -p.sx * 2.2 * DEG);
      const right = new THREE.Vector3().crossVectors(new THREE.Vector3(0, 1, 0), off).normalize();
      off.applyAxisAngle(right, -p.sy * 1.4 * DEG);
      c.position.copy(this.target).add(off);
    }
    c.lookAt(this.target);

    const w = Math.max(rect.w, 1);
    const h = Math.max(rect.h, 1);
    const aspect = w / h;
    const fov = fitFov(cam, aspect, cam.x - cam.tx, cam.y - cam.ty, cam.z - cam.tz);
    c.fov = fov;
    c.aspect = aspect;
    c.setViewOffset(w, h, -rect.x, -rect.y, viewW, viewH);
    c.updateProjectionMatrix();
    return moving;
  }

  dispose() {
    this.enableParallax(false);
  }
}
