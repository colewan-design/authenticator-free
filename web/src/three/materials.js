// Runtime materials that complement the Blender ones.
import * as THREE from 'three';

/** Phone screen: two real screenshots cross-faded, a brightness ramp ("screen
 *  illuminates") and a faint view-dependent sheen standing in for the cover glass. */
export function createScreenMaterial() {
  const uniforms = {
    map2: { value: null },
    mixAB: { value: 0 },
    brightness: { value: 1 },
    sheen: { value: 0.07 },
  };
  const m = new THREE.MeshBasicMaterial({ color: 0xffffff, toneMapped: false });
  m.userData.uniforms = uniforms;
  m.onBeforeCompile = (shader) => {
    Object.assign(shader.uniforms, uniforms);
    shader.vertexShader = shader.vertexShader
      .replace('#include <common>', '#include <common>\nvarying vec3 vViewPos;\nvarying vec3 vViewNormal;')
      .replace(
        '#include <project_vertex>',
        '#include <project_vertex>\nvViewPos = mvPosition.xyz;\nvViewNormal = normalize(normalMatrix * normal);',
      );
    shader.fragmentShader = shader.fragmentShader
      .replace(
        '#include <common>',
        '#include <common>\nuniform sampler2D map2;\nuniform float mixAB;\nuniform float brightness;\nuniform float sheen;\nvarying vec3 vViewPos;\nvarying vec3 vViewNormal;',
      )
      .replace(
        '#include <map_fragment>',
        `#include <map_fragment>
        #ifdef USE_MAP
          vec4 texB = texture2D( map2, vMapUv );
          diffuseColor.rgb = mix( diffuseColor.rgb, texB.rgb, mixAB );
        #endif
        diffuseColor.rgb *= brightness;`,
      )
      .replace(
        '#include <opaque_fragment>',
        `float fres = pow( 1.0 - abs( dot( normalize( -vViewPos ), normalize( vViewNormal ) ) ), 3.0 );
        outgoingLight += vec3( sheen + 0.45 * fres );
        #include <opaque_fragment>`,
      );
  };
  m.customProgramCacheKey = () => 'auth-screen-v1';
  return m;
}

export function setScreens(material, a, b, mix) {
  if (material.map !== a) {
    material.map = a;
    material.needsUpdate = true;
  }
  material.userData.uniforms.map2.value = b || a;
  material.userData.uniforms.mixAB.value = b ? mix : 0;
}

/** Countdown arc: reveals the torus up to `progress` along its UV.x (12 o'clock, clockwise). */
export function createArcMaterial(source) {
  const m = new THREE.MeshStandardMaterial({
    color: source?.color?.clone() ?? new THREE.Color(0x155eef),
    roughness: source?.roughness ?? 0.3,
    metalness: 0,
    emissive: source?.emissive?.clone() ?? new THREE.Color(0x3d8bff),
    emissiveIntensity: source?.emissiveIntensity ?? 0.8,
  });
  const uniforms = { progress: { value: 1 } };
  m.userData.uniforms = uniforms;
  m.onBeforeCompile = (shader) => {
    shader.uniforms.progress = uniforms.progress;
    shader.vertexShader = shader.vertexShader
      .replace('#include <common>', '#include <common>\nvarying vec2 vArcUv;')
      .replace('#include <uv_vertex>', '#include <uv_vertex>\nvArcUv = uv;');
    shader.fragmentShader = shader.fragmentShader
      .replace('#include <common>', '#include <common>\nuniform float progress;\nvarying vec2 vArcUv;')
      .replace('void main() {', 'void main() {\n  if ( vArcUv.x > progress ) discard;');
  };
  m.customProgramCacheKey = () => 'auth-arc-v1';
  return m;
}

/** Without the transmission pass: thin glass as a transparent, reflective surface. */
export function cheapGlass(m) {
  if (!m.transmission) return m;
  m.transmission = 0;
  m.transparent = true;
  m.opacity = 0.42;
  m.depthWrite = false;
  m.roughness = Math.min(m.roughness, 0.25);
  m.color.lerp(new THREE.Color(0xffffff), 0.25);
  if ('clearcoat' in m) m.clearcoat = Math.max(m.clearcoat ?? 0, 0.6);
  m.needsUpdate = true;
  return m;
}

let blobTexture = null;
function getBlobTexture() {
  if (blobTexture) return blobTexture;
  const c = document.createElement('canvas');
  c.width = c.height = 128;
  const g = c.getContext('2d');
  const grad = g.createRadialGradient(64, 64, 0, 64, 64, 64);
  grad.addColorStop(0, 'rgba(255,255,255,1)');
  grad.addColorStop(0.45, 'rgba(255,255,255,0.55)');
  grad.addColorStop(1, 'rgba(255,255,255,0)');
  g.fillStyle = grad;
  g.fillRect(0, 0, 128, 128);
  blobTexture = new THREE.CanvasTexture(c);
  return blobTexture;
}

/** Soft contact shadow (cheaper than shadow maps, and steady on every tier). */
export function createBlobShadow(width, depth, opacity = 0.32, color = 0x23407e) {
  const mat = new THREE.MeshBasicMaterial({
    map: getBlobTexture(),
    color,
    transparent: true,
    opacity,
    depthWrite: false,
    toneMapped: false,
  });
  const mesh = new THREE.Mesh(new THREE.PlaneGeometry(width, depth), mat);
  mesh.rotation.x = -Math.PI / 2;
  mesh.renderOrder = -1;
  mesh.userData.baseOpacity = opacity;
  return mesh;
}

/** Additive halo around the pedestal's glowing rim (in place of a bloom pass). */
export function createGlowRing(radius) {
  const c = document.createElement('canvas');
  c.width = c.height = 256;
  const g = c.getContext('2d');
  const grad = g.createRadialGradient(128, 128, 70, 128, 128, 128);
  grad.addColorStop(0, 'rgba(61,139,255,0)');
  grad.addColorStop(0.66, 'rgba(61,139,255,0.34)');
  grad.addColorStop(0.76, 'rgba(120,179,255,0.2)');
  grad.addColorStop(1, 'rgba(120,179,255,0)');
  g.fillStyle = grad;
  g.fillRect(0, 0, 256, 256);
  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  const mat = new THREE.MeshBasicMaterial({
    map: tex,
    transparent: true,
    depthWrite: false,
    blending: THREE.AdditiveBlending,
    toneMapped: false,
  });
  const mesh = new THREE.Mesh(new THREE.PlaneGeometry(radius * 2, radius * 2), mat);
  mesh.rotation.x = -Math.PI / 2;
  return mesh;
}
