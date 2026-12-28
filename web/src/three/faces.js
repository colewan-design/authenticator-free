// Card faces drawn at runtime (crisp at any size, no text baked into the GLBs).
// The OTP cards repeat the fictional demo accounts of the real 2FA screenshot; the codes
// are fictional too and change every 30 seconds. Category cards show the app's real item
// types. blender/tools/make_faces.py draws the same faces for the poster renders.
import * as THREE from 'three';

export const OTP_ACCOUNTS = [
  { name: 'Northwind Bank', letter: 'N', color: '#2E7D32' },
  { name: 'Acme Mail', letter: 'A', color: '#D84315' },
  { name: 'Contoso Cloud', letter: 'C', color: '#5D4037' },
];
export const CATEGORIES = [
  { label: 'Login', count: '04', icon: 'person', color: '#1268FF' },
  { label: 'Credit Card', count: '00', icon: 'card', color: '#FF8A3D' },
  { label: 'Notes', count: '01', icon: 'note', color: '#8B5CF6' },
  { label: 'Identities', count: '01', icon: 'id', color: '#14B8A6' },
];
const NAVY = '#0B1F4D';
const MUTED = '#7C8AA5';
const BLUE = '#1268FF';

/** Fictional six-digit code for an account and 30-second period (not a real TOTP). */
export function demoCode(index, period) {
  let x = (period * 2654435761 + (index + 1) * 40503) >>> 0;
  x ^= x << 13;
  x >>>= 0;
  x ^= x >>> 17;
  x ^= x << 5;
  x >>>= 0;
  return String(x % 1000000).padStart(6, '0');
}

function rr(g, x, y, w, h, r) {
  g.beginPath();
  g.roundRect(x, y, w, h, r);
}

function drawIcon(g, kind, cx, cy, s, color) {
  g.save();
  g.translate(cx, cy);
  g.scale(s / 24, s / 24);
  g.translate(-12, -12);
  g.strokeStyle = color;
  g.lineWidth = 2;
  g.lineCap = 'round';
  g.lineJoin = 'round';
  const p = new Path2D(
    {
      person: 'M12 12.5a3.6 3.6 0 1 0 0-7.2 3.6 3.6 0 0 0 0 7.2zM5.5 19.5a6.5 6.5 0 0 1 13 0z',
      card: 'M3.5 6.5h17v11h-17zM3.5 10h17M6.5 14.5h4',
      note: 'M6 3.5h8l4 4v13H6zM14 3.5v4h4M9 12h6M9 15.5h6',
      id: 'M3.5 6.5h17v12h-17zM8.5 13a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM5.8 16.5a2.8 2.8 0 0 1 5.4 0M13.5 10.5h4.5M13.5 14h4.5M10 4.5h4',
    }[kind],
  );
  g.stroke(p);
  g.restore();
}

function faceCanvas(w, h) {
  const c = document.createElement('canvas');
  c.width = w;
  c.height = h;
  return c;
}

export class OtpFace {
  constructor(index) {
    this.index = index;
    this.account = OTP_ACCOUNTS[index];
    this.canvas = faceCanvas(1024, 266);
    this.texture = new THREE.CanvasTexture(this.canvas);
    this.texture.colorSpace = THREE.SRGBColorSpace;
    this.texture.flipY = false; // glTF UV convention
    this.texture.anisotropy = 4;
    this.key = '';
  }

  update(period, copied) {
    const key = `${period}:${copied}`;
    if (key === this.key) return false;
    this.key = key;
    const g = this.canvas.getContext('2d');
    const W = this.canvas.width;
    const H = this.canvas.height;
    g.clearRect(0, 0, W, H);
    // face panel
    const grad = g.createLinearGradient(0, 0, 0, H);
    grad.addColorStop(0, 'rgba(255,255,255,0.97)');
    grad.addColorStop(1, 'rgba(241,247,255,0.95)');
    rr(g, 0, 0, W, H, 56);
    g.fillStyle = grad;
    g.fill();
    // letter avatar, as in the app
    const a = this.account;
    g.fillStyle = a.color;
    g.beginPath();
    g.arc(118, H / 2, 74, 0, Math.PI * 2);
    g.fill();
    g.fillStyle = '#fff';
    g.font = '600 76px Poppins, sans-serif';
    g.textAlign = 'center';
    g.textBaseline = 'middle';
    g.fillText(a.letter, 118, H / 2 + 4);
    // name (or the copy confirmation) and the code
    g.textAlign = 'left';
    g.textBaseline = 'alphabetic';
    g.font = '600 48px Poppins, sans-serif';
    g.fillStyle = NAVY;
    g.fillText(a.name, 232, 102);
    if (copied) {
      const tx = 232 + g.measureText(a.name).width + 24;
      rr(g, tx, 56, 214, 62, 31);
      g.fillStyle = BLUE;
      g.fill();
      g.strokeStyle = '#fff';
      g.lineWidth = 7;
      g.lineCap = 'round';
      g.beginPath();
      g.moveTo(tx + 30, 88);
      g.lineTo(tx + 44, 101);
      g.lineTo(tx + 66, 76);
      g.stroke();
      g.fillStyle = '#fff';
      g.font = '600 36px Poppins, sans-serif';
      g.fillText('Copied', tx + 78, 100);
    }
    const code = demoCode(this.index, period);
    g.font = '700 98px Poppins, sans-serif';
    g.fillStyle = copied ? BLUE : NAVY;
    if ('letterSpacing' in g) g.letterSpacing = '6px';
    g.fillText(`${code.slice(0, 3)} ${code.slice(3)}`, 228, 216);
    if ('letterSpacing' in g) g.letterSpacing = '0px';
    this.texture.needsUpdate = true;
    return true;
  }
}

export function drawCategoryFace(index) {
  // face mesh is 62 x 15.5 mm (4:1)
  const c = faceCanvas(1024, 256);
  const g = c.getContext('2d');
  const W = c.width;
  const H = c.height;
  const cat = CATEGORIES[index];
  rr(g, 0, 0, W, H, 62);
  g.fillStyle = 'rgba(255,255,255,0.96)';
  g.fill();
  rr(g, 40, 40, 176, 176, 44);
  g.fillStyle = `${cat.color}1f`;
  g.fill();
  drawIcon(g, cat.icon, 128, 128, 108, cat.color);
  g.fillStyle = NAVY;
  g.font = '600 70px Poppins, sans-serif';
  g.textBaseline = 'alphabetic';
  g.fillText(cat.label, 262, 118);
  g.fillStyle = MUTED;
  g.font = '500 52px Poppins, sans-serif';
  g.fillText(`(${cat.count})`, 262, 192);
  // chevron, as in the app's Category screen
  g.fillStyle = 'rgba(18,104,255,0.10)';
  g.beginPath();
  g.arc(W - 100, H / 2, 50, 0, Math.PI * 2);
  g.fill();
  g.strokeStyle = BLUE;
  g.lineWidth = 11;
  g.lineCap = 'round';
  g.lineJoin = 'round';
  g.beginPath();
  g.moveTo(W - 110, H / 2 - 21);
  g.lineTo(W - 88, H / 2);
  g.lineTo(W - 110, H / 2 + 21);
  g.stroke();
  const t = new THREE.CanvasTexture(c);
  t.colorSpace = THREE.SRGBColorSpace;
  t.flipY = false; // glTF UV convention
  t.anisotropy = 4;
  return t;
}
