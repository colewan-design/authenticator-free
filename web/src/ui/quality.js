// Decides whether to run the 3D scene, and at which quality tier.
//
// Not user-agent sniffing: it looks at what the device reports (WebGL 2, texture limits,
// software rendering, memory, cores, pointer, viewport, Save-Data) and the runtime later
// confirms the guess with a frame-time benchmark (SceneManager.benchmark) and keeps
// watching the frame rate, stepping down a tier or falling back to the posters.

export const TIERS = {
  high: { dpr: 1.75, maxPixels: 4.2e6, transmission: true, parallax: true, textures: 'full', aa: true },
  medium: { dpr: 1.5, maxPixels: 2.4e6, transmission: false, parallax: false, textures: 'full', aa: true },
  low: { dpr: 1, maxPixels: 1.3e6, transmission: false, parallax: false, textures: 'small', aa: false },
};

export function lowerTier(tier) {
  return tier === 'high' ? 'medium' : tier === 'medium' ? 'low' : null;
}

export function staticReason() {
  if (matchMedia('(max-height: 560px)').matches) return 'short viewport';
  if (navigator.connection?.saveData) return 'Save-Data is on';
  const canvas = document.createElement('canvas');
  let gl = null;
  try {
    gl = canvas.getContext('webgl2', { failIfMajorPerformanceCaveat: true });
  } catch {
    gl = null;
  }
  if (!gl) return 'WebGL 2 unavailable';
  const info = gl.getExtension('WEBGL_debug_renderer_info');
  const renderer = info ? String(gl.getParameter(info.UNMASKED_RENDERER_WEBGL)) : '';
  const maxTex = gl.getParameter(gl.MAX_TEXTURE_SIZE);
  gl.getExtension('WEBGL_lose_context')?.loseContext();
  if (/swiftshader|llvmpipe|software|basic render/i.test(renderer)) return 'software rendering';
  if (maxTex < 4096) return 'GPU texture limit';
  return null;
}

export function initialTier() {
  const mem = navigator.deviceMemory ?? 8;
  const cores = navigator.hardwareConcurrency ?? 8;
  const coarse = matchMedia('(pointer: coarse)').matches;
  const small = Math.min(screen.width, screen.height) < 820;
  if (mem <= 2 || cores <= 2) return 'low';
  if (coarse || small || mem <= 4 || cores <= 4) return 'medium';
  return 'high';
}
