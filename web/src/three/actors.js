// Turns the loaded GLBs into "actors" the choreography can move. Each animated node is
// wrapped in a rig group inside its own GLB scene, so the Blender clips keep animating the
// node locally while the scroll timeline moves the rig.
import * as THREE from 'three';
import { OtpFace, drawCategoryFace } from './faces.js';
import {
  cheapGlass,
  createArcMaterial,
  createBlobShadow,
  createGlowRing,
  createScreenMaterial,
  setScreens,
} from './materials.js';

const DEG = Math.PI / 180;
const PED_TOP = 0.026;

function wrap(node, name) {
  const rig = new THREE.Group();
  rig.name = name || `${node.name}_Rig`;
  node.parent.add(rig);
  rig.add(node);
  return rig;
}

function applyRig(rig, st) {
  if (!rig) return;
  const s = st.s ?? 1;
  rig.visible = s > 0.002;
  if (!rig.visible) return;
  rig.position.set(st.x ?? 0, st.y ?? 0, st.z ?? 0);
  rig.rotation.set((st.rx ?? 0) * DEG, (st.ry ?? 0) * DEG, (st.rz ?? 0) * DEG);
  rig.scale.setScalar(Math.max(s, 1e-4));
}

/** The mesh of a named glTF node. Quantisation moves the mesh of animated or parent
 *  nodes into an unnamed child node, so look below the node too. */
function meshOf(root, name) {
  const node = root.getObjectByName(name);
  if (!node || node.isMesh) return node;
  return node.children.find((c) => c.isMesh) || null;
}

/** Bounding box of a named node's mesh, in that node's local space. */
function localBox(root, name) {
  const node = root.getObjectByName(name);
  const mesh = meshOf(root, name);
  mesh.geometry.computeBoundingBox();
  const box = mesh.geometry.boundingBox.clone();
  if (mesh !== node) {
    mesh.updateMatrix();
    box.applyMatrix4(mesh.matrix);
  }
  return box;
}

function materialsOf(root) {
  const out = new Set();
  root.traverse((o) => {
    if (!o.material) return;
    for (const m of Array.isArray(o.material) ? o.material : [o.material]) out.add(m);
  });
  return [...out];
}

export class Actors {
  constructor({ scene, anim, loader, resources, tier }) {
    this.scene = scene;
    this.anim = anim;
    this.loader = loader;
    this.resources = resources;
    this.tier = tier;
    this.ready = new Set();
    this.screens = new Map();
    this.otpFaces = [];
    this.arcMats = [];
    this.revealPlanes = [new THREE.Plane(new THREE.Vector3(0, 1, 0), -PED_TOP + 0.0005)];
  }

  /** Lower tiers: glass without the transmission pass. */
  prepareMaterials(root) {
    if (this.tier === 'high') return;
    for (const m of materialsOf(root)) cheapGlass(m);
  }

  setTier(tier) {
    this.tier = tier;
    if (tier !== 'high') for (const m of materialsOf(this.scene)) cheapGlass(m);
  }

  addPhone(gltf) {
    const root = gltf.scene;
    this.prepareMaterials(root);
    this.scene.add(root);
    this.phoneEntry = this.anim.add(gltf);
    this.phoneNode = root.getObjectByName('Phone');
    this.phoneRig = wrap(this.phoneNode, 'PhoneRig');
    this.pedestalRig = wrap(root.getObjectByName('Pedestal'), 'PedestalRig');
    this.heroShieldRig = wrap(root.getObjectByName('HeroShield'), 'HeroShieldRig');

    // real screenshot on the screen plane
    const screen = meshOf(this.phoneNode, 'Phone_Screen');
    this.screenMat = this.resources.track(createScreenMaterial());
    screen.material = this.screenMat;

    // phone and glass shield rise out of the pedestal: clip them at its top while revealing
    this.revealMats = [...materialsOf(this.phoneNode), ...materialsOf(this.heroShieldRig)];
    this.setRevealClipping(true);

    // contact shadows and the rim glow
    this.phoneShadow = createBlobShadow(0.15, 0.05, 0.36);
    this.phoneShadow.position.y = 0.0006;
    this.phoneNode.add(this.phoneShadow);
    const pedShadow = createBlobShadow(0.3, 0.3, 0.3);
    pedShadow.position.y = 0.0004;
    this.pedestalRig.add(pedShadow);
    const glow = createGlowRing(0.118);
    glow.position.y = 0.0012;
    this.pedestalRig.add(glow);
    this.resources.trackObject(pedShadow);
    this.resources.trackObject(glow);
    this.resources.trackObject(this.phoneShadow);

    // finale: two more phones on the left and right slots (shared meshes, own screens)
    this.slots = {
      L: root.getObjectByName('FinalSlot_L'),
      R: root.getObjectByName('FinalSlot_R'),
    };
    this.clones = ['L', 'R'].map((k) => {
      const holder = new THREE.Group();
      const c = this.phoneNode.clone(true);
      c.position.set(0, 0, 0);
      c.rotation.set(0, 0, 0);
      c.scale.setScalar(1);
      const sm = meshOf(c, 'Phone_Screen');
      sm.material = this.resources.track(createScreenMaterial());
      holder.add(c);
      this.slots[k].add(holder);
      holder.visible = false;
      return { key: k, holder, mat: sm.material };
    });
    this.ready.add('phone');
  }

  setRevealClipping(on) {
    if (this.revealClipping === on) return;
    this.revealClipping = on;
    for (const m of this.revealMats) {
      m.clippingPlanes = on ? this.revealPlanes : null;
      m.needsUpdate = true;
    }
  }

  addLogo(gltf) {
    this.logo = gltf.scene;
    this.prepareMaterials(this.logo);
    // the brand moment: the logo hovers in front of the dark screen, then sinks into it
    this.logo.position.set(0, 0.0813, 0.03);
    this.logo.visible = false;
    this.phoneNode.add(this.logo);
    this.ready.add('logo');
  }

  addCards(gltf) {
    const root = gltf.scene;
    this.prepareMaterials(root);
    this.cardsRoot = root;
    this.phoneNode.add(root);
    this.cardsEntry = this.anim.add(gltf);
    for (let i = 0; i < 3; i++) {
      const face = new OtpFace(i);
      this.resources.track(face.texture);
      const mesh = meshOf(root, `OTPCard_${i + 1}_Face`);
      mesh.material = this.resources.track(
        new THREE.MeshBasicMaterial({ map: face.texture, transparent: true, toneMapped: false }),
      );
      this.otpFaces.push(face);
      const arc = meshOf(root, `OTPCard_${i + 1}_Arc`);
      const am = this.resources.track(createArcMaterial(arc.material));
      arc.material = am;
      this.arcMats.push(am);
    }
    root.visible = false;
    this.ready.add('cards');
  }

  addVault(vault, cats) {
    this.vaultRig = new THREE.Group();
    this.vaultRig.name = 'VaultRig';
    this.scene.add(this.vaultRig);
    this.prepareMaterials(vault.scene);
    this.vaultRig.add(vault.scene);
    this.vaultEntry = this.anim.add(vault);
    if (cats) {
      this.prepareMaterials(cats.scene);
      this.vaultRig.add(cats.scene);
      this.catsEntry = this.anim.add(cats);
      for (let i = 0; i < 4; i++) {
        const mesh = meshOf(cats.scene, `CatCard_${i + 1}_Face`);
        const tex = this.resources.track(drawCategoryFace(i));
        mesh.material = this.resources.track(
          new THREE.MeshBasicMaterial({ map: tex, transparent: true, toneMapped: false }),
        );
      }
    }
    const sh = createBlobShadow(0.3, 0.12, 0.3);
    sh.position.y = -0.0955;
    this.vaultRig.add(sh);
    this.resources.trackObject(sh);
    this.vaultRig.visible = false;
    this.ready.add('vault');
  }

  addEnclosure(gltf) {
    this.enclosureRig = new THREE.Group();
    this.scene.add(this.enclosureRig);
    this.prepareMaterials(gltf.scene);
    this.enclosureRig.add(gltf.scene);
    this.enclosureEntry = this.anim.add(gltf);
    const sh = createBlobShadow(0.24, 0.16, 0.3);
    sh.position.y = 0.0004;
    this.enclosureRig.add(sh);
    this.resources.trackObject(sh);
    this.enclosureRig.visible = false;
    this.ready.add('enclosure');
  }

  addShield(shield, fingerprint) {
    this.shieldRig = new THREE.Group();
    this.scene.add(this.shieldRig);
    this.prepareMaterials(shield.scene);
    this.shieldRig.add(shield.scene);
    this.shieldEntry = this.anim.add(shield);
    if (fingerprint) {
      const core = shield.scene.getObjectByName('Shield_Core');
      const bb = localBox(shield.scene, 'Shield_Core');
      fingerprint.scene.position.set(0, (bb.min.y + bb.max.y) / 2 + 0.006, bb.max.z + 0.0006);
      core.add(fingerprint.scene);
      this.fpEntry = this.anim.add(fingerprint);
      const ridges = meshOf(fingerprint.scene, 'Fingerprint_Ridges');
      this.fpRidgeMat = ridges?.material;
      const pulse = meshOf(fingerprint.scene, 'Fingerprint_Pulse');
      if (pulse) {
        pulse.material = pulse.material.clone();
        pulse.material.transparent = true;
        pulse.material.depthWrite = false;
        this.resources.track(pulse.material);
        this.fpPulseMat = pulse.material;
      }
    }
    this.shieldRig.visible = false;
    this.ready.add('shield');
  }

  addCapsule(gltf) {
    this.capsuleRig = new THREE.Group();
    this.scene.add(this.capsuleRig);
    this.prepareMaterials(gltf.scene);
    this.capsuleRig.add(gltf.scene);
    this.capsuleEntry = this.anim.add(gltf);
    const sh = createBlobShadow(0.17, 0.17, 0.32);
    sh.position.y = 0.0004;
    this.capsuleRig.add(sh);
    this.resources.trackObject(sh);
    this.capsuleRig.visible = false;
    this.ready.add('capsule');
  }

  async loadScreen(name, small) {
    if (this.screens.has(name)) return this.screens.get(name);
    const t = await this.loader.screen(name, small);
    this.screens.set(name, t);
    return t;
  }

  /**
   * Apply one frame of the choreography. `st` is the GSAP-driven state, `ctx` holds the
   * discrete values (screens) and the clock. Returns true when something keeps moving on
   * its own (countdown rings, fingerprint pulse), so the loop keeps rendering.
   */
  apply(st, ctx) {
    let continuous = false;
    const A = this.anim;

    applyRig(this.phoneRig, st.phone);
    applyRig(this.pedestalRig, st.pedestal);
    applyRig(this.heroShieldRig, st.heroShield);
    A.set(this.phoneEntry, 'PhoneReveal', ctx.reveal);
    this.setRevealClipping(ctx.reveal < 0.999);

    // screen: real screenshots, cross-faded between chapters
    const sa = this.screens.get(ctx.screenA) || this.screens.get('twofa');
    const sb = this.screens.get(ctx.screenB) || sa;
    if (sa) setScreens(this.screenMat, sa, sb, ctx.screenMix);
    this.screenMat.userData.uniforms.brightness.value = ctx.brightness;

    // logo moment (intro only)
    if (this.logo) {
      this.logo.visible = ctx.logo > 0.001 && ctx.logo < 0.999;
      if (this.logo.visible) {
        const s = Math.sin(Math.min(ctx.logo, 1) * Math.PI);
        this.logo.scale.setScalar(0.2 + 0.8 * s);
        this.logo.position.z = 0.006 + 0.026 * s;
        this.logo.rotation.y = (1 - ctx.logo) * Math.PI * 1.5;
      }
    }

    // 2FA cards
    if (this.cardsRoot) {
      const on = st.cards.s > 0.02;
      this.cardsRoot.visible = on;
      if (on) {
        A.set(this.cardsEntry, 'CardSpread', st.cards.p);
        const period = Math.floor(ctx.now / 30000);
        const left = 1 - (ctx.now % 30000) / 30000;
        this.otpFaces.forEach((f, i) => f.update(period, i === 0 && st.cards.copied > 0.5));
        for (const m of this.arcMats) m.userData.uniforms.progress.value = left;
        continuous = true;
      }
    }

    if (this.vaultRig) {
      applyRig(this.vaultRig, st.vault);
      if (this.vaultRig.visible) {
        A.set(this.vaultEntry, 'VaultOpen', st.vault.open);
        if (this.catsEntry) A.set(this.catsEntry, 'VaultOpen', st.vault.open);
      }
    }
    if (this.enclosureRig) {
      applyRig(this.enclosureRig, st.enclosure);
      if (this.enclosureRig.visible) A.set(this.enclosureEntry, 'EnclosureForm', st.enclosure.form);
    }
    if (this.shieldRig) {
      applyRig(this.shieldRig, st.shield);
      if (this.shieldRig.visible) {
        A.set(this.shieldEntry, 'ShieldAssemble', st.shield.assemble);
        if (this.fpEntry) {
          // the fingerprint activates once the shield is assembled
          const active = Math.max(0, (st.shield.assemble - 0.7) / 0.3);
          const phase = ctx.motion ? (ctx.now % 1600) / 1600 : 0.2;
          A.set(this.fpEntry, 'FingerprintPulse', phase);
          if (this.fpPulseMat) this.fpPulseMat.opacity = active * (1 - phase) * 0.9;
          if (this.fpRidgeMat) this.fpRidgeMat.emissiveIntensity = 1 + active * (1.6 + 2.2 * (1 - phase) ** 2);
          continuous = continuous || (active > 0 && ctx.motion);
        }
      }
    }
    if (this.capsuleRig) {
      applyRig(this.capsuleRig, st.capsule);
      if (this.capsuleRig.visible) A.set(this.capsuleEntry, 'BackupSeal', st.capsule.seal);
    }

    // finale
    if (this.clones) {
      const on = st.finale.s > 0.002;
      for (const c of this.clones) {
        c.holder.visible = on;
        if (!on) continue;
        c.holder.scale.setScalar(Math.max(st.finale.s, 1e-4));
        const t = this.screens.get(ctx.finaleScreens[c.key]) || sa;
        if (t) setScreens(c.mat, t, null, 0);
      }
      if (on) A.set(this.phoneEntry, 'FinalReveal', st.finale.reveal);
    }
    return continuous;
  }
}
