import * as THREE from 'three';

export interface PBRTextureSet {
  map: THREE.CanvasTexture;
  roughnessMap: THREE.CanvasTexture;
  bumpMap: THREE.CanvasTexture;
  dispose: () => void;
}

function makeCanvas(w: number, h: number): [HTMLCanvasElement, CanvasRenderingContext2D] {
  const c = document.createElement('canvas');
  c.width = w;
  c.height = h;
  const ctx = c.getContext('2d')!;
  return [c, ctx];
}

function configTex(
  canvas: HTMLCanvasElement,
  isColor: boolean,
  repeatX = 1,
  repeatY = 1,
  maxAnisotropy = 4,
): THREE.CanvasTexture {
  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = isColor ? THREE.SRGBColorSpace : THREE.NoColorSpace;
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.repeat.set(repeatX, repeatY);
  tex.anisotropy = Math.max(1, maxAnisotropy);
  tex.needsUpdate = true;
  return tex;
}

/**
 * Deterministic fast hash for repeatable procedural grain (zero external images).
 */
function hash(n: number): number {
  const x = Math.sin(n * 127.1 + 311.7) * 43758.5453123;
  return x - Math.floor(x);
}

/**
 * Brushed CNC titanium / aerospace aluminum PBR texture set.
 */
export function createBrushedMetalTextures(
  baseHex: string,
  maxAnisotropy: number,
  repeatX = 2,
  repeatY = 2,
): PBRTextureSet {
  const w = 512;
  const h = 512;
  const [cMap, ctxMap] = makeCanvas(w, h);
  const [cRough, ctxRough] = makeCanvas(w, h);
  const [cBump, ctxBump] = makeCanvas(w, h);

  ctxMap.fillStyle = baseHex;
  ctxMap.fillRect(0, 0, w, h);
  ctxRough.fillStyle = '#5c5c5c';
  ctxRough.fillRect(0, 0, w, h);
  ctxBump.fillStyle = '#808080';
  ctxBump.fillRect(0, 0, w, h);

  // Fine horizontal machining streaks
  for (let y = 0; y < h; y++) {
    const r = hash(y * 1.37);
    const alpha = 0.03 + r * 0.075;
    const bright = r > 0.5 ? 255 : 0;
    ctxMap.fillStyle = `rgba(${bright},${bright},${bright},${alpha.toFixed(3)})`;
    ctxMap.fillRect(0, y, w, 1);

    const roughVal = Math.round(72 + r * 58);
    ctxRough.fillStyle = `rgb(${roughVal},${roughVal},${roughVal})`;
    ctxRough.fillRect(0, y, w, 1);

    const bumpVal = Math.round(108 + r * 40);
    ctxBump.fillStyle = `rgb(${bumpVal},${bumpVal},${bumpVal})`;
    ctxBump.fillRect(0, y, w, 1);
  }

  // Subtle circumferential lathe seams
  for (let i = 0; i < 6; i++) {
    const sy = Math.round(((i + 0.5) / 6) * h);
    ctxMap.fillStyle = 'rgba(0,0,0,0.12)';
    ctxMap.fillRect(0, sy, w, 1);
    ctxBump.fillStyle = 'rgb(60,60,60)';
    ctxBump.fillRect(0, sy, w, 2);
  }

  const map = configTex(cMap, true, repeatX, repeatY, maxAnisotropy);
  const roughnessMap = configTex(cRough, false, repeatX, repeatY, maxAnisotropy);
  const bumpMap = configTex(cBump, false, repeatX, repeatY, maxAnisotropy);

  return {
    map,
    roughnessMap,
    bumpMap,
    dispose() {
      map.dispose();
      roughnessMap.dispose();
      bumpMap.dispose();
    },
  };
}

/**
 * 2x2 twill woven carbon-fiber composite for the turbofan outer bypass cowl.
 */
export function createCarbonFiberTextures(maxAnisotropy: number): PBRTextureSet {
  const size = 256;
  const [cMap, ctxMap] = makeCanvas(size, size);
  const [cRough, ctxRough] = makeCanvas(size, size);
  const [cBump, ctxBump] = makeCanvas(size, size);

  ctxMap.fillStyle = '#14181f';
  ctxMap.fillRect(0, 0, size, size);
  ctxRough.fillStyle = '#484848';
  ctxRough.fillRect(0, 0, size, size);
  ctxBump.fillStyle = '#707070';
  ctxBump.fillRect(0, 0, size, size);

  const cell = 16;
  for (let y = 0; y < size; y += cell) {
    for (let x = 0; x < size; x += cell) {
      const diag = ((x / cell + y / cell) % 4) < 2;
      if (diag) {
        const g = ctxMap.createLinearGradient(x, y, x + cell, y);
        g.addColorStop(0, '#10141a');
        g.addColorStop(0.5, '#2b323d');
        g.addColorStop(1, '#10141a');
        ctxMap.fillStyle = g;
        ctxMap.fillRect(x + 1, y + 1, cell - 2, cell - 2);

        ctxRough.fillStyle = '#383838';
        ctxRough.fillRect(x + 1, y + 1, cell - 2, cell - 2);

        ctxBump.fillStyle = '#b4b4b4';
        ctxBump.fillRect(x + 1, y + 1, cell - 2, cell - 2);
      } else {
        const g = ctxMap.createLinearGradient(x, y, x, y + cell);
        g.addColorStop(0, '#0e1217');
        g.addColorStop(0.5, '#232933');
        g.addColorStop(1, '#0e1217');
        ctxMap.fillStyle = g;
        ctxMap.fillRect(x + 1, y + 1, cell - 2, cell - 2);

        ctxRough.fillStyle = '#626262';
        ctxRough.fillRect(x + 1, y + 1, cell - 2, cell - 2);

        ctxBump.fillStyle = '#8d8d8d';
        ctxBump.fillRect(x + 1, y + 1, cell - 2, cell - 2);
      }
    }
  }

  const map = configTex(cMap, true, 6, 3, maxAnisotropy);
  const roughnessMap = configTex(cRough, false, 6, 3, maxAnisotropy);
  const bumpMap = configTex(cBump, false, 6, 3, maxAnisotropy);

  return {
    map,
    roughnessMap,
    bumpMap,
    dispose() {
      map.dispose();
      roughnessMap.dispose();
      bumpMap.dispose();
    },
  };
}

/**
 * Heat-oxidized Inconel / titanium rainbow-bronze texture for turbine & exhaust chevrons.
 */
export function createHeatTintedMetalTexture(maxAnisotropy: number): THREE.CanvasTexture {
  const [c, ctx] = makeCanvas(512, 256);
  const grad = ctx.createLinearGradient(0, 0, 0, 256);
  grad.addColorStop(0, '#8d7a64');
  grad.addColorStop(0.28, '#6e5846');
  grad.addColorStop(0.55, '#4c4654');
  grad.addColorStop(0.78, '#38465d');
  grad.addColorStop(1, '#2f343e');
  ctx.fillStyle = grad;
  ctx.fillRect(0, 0, 512, 256);

  // Subtle brushed streaks
  for (let x = 0; x < 512; x += 2) {
    const r = hash(x * 2.13);
    ctx.fillStyle = r > 0.5 ? `rgba(255,235,210,${(r * 0.06).toFixed(3)})` : `rgba(0,0,0,${(r * 0.1).toFixed(3)})`;
    ctx.fillRect(x, 0, 2, 256);
  }

  return configTex(c, true, 1, 1, maxAnisotropy);
}

/**
 * Classic painted aerospace spiral stripe for the turbofan intake nose spinner.
 */
export function createSpinnerSpiralTexture(maxAnisotropy: number): THREE.CanvasTexture {
  const size = 512;
  const [c, ctx] = makeCanvas(size, size);
  ctx.fillStyle = '#141820';
  ctx.fillRect(0, 0, size, size);

  // Subtle painted metallic swirl band
  ctx.strokeStyle = '#dde5f0';
  ctx.lineWidth = 42;
  ctx.lineCap = 'round';
  ctx.beginPath();
  for (let i = 0; i <= 60; i++) {
    const t = i / 60;
    const x = t * size;
    const y = (t * size * 1.4) % size;
    if (i === 0 || (i > 0 && y < ((i - 1) / 60 * size * 1.4) % size)) {
      ctx.moveTo(x, y);
    } else {
      ctx.lineTo(x, y);
    }
  }
  ctx.stroke();

  return configTex(c, true, 1, 1, maxAnisotropy);
}

/**
 * Crisp engraved radial compass & degree scale for the machined projector turntable ring.
 */
export function createTurntableDialTexture(maxAnisotropy: number): THREE.CanvasTexture {
  const size = 1024;
  const cx = size / 2;
  const cy = size / 2;
  const [c, ctx] = makeCanvas(size, size);

  ctx.fillStyle = '#0c1118';
  ctx.fillRect(0, 0, size, size);

  // Subtle concentric CNC turning rings
  for (let r = 80; r < 490; r += 6) {
    const shade = 14 + Math.round(hash(r) * 10);
    ctx.strokeStyle = `rgb(${shade}, ${shade + 4}, ${shade + 10})`;
    ctx.lineWidth = 1.5;
    ctx.beginPath();
    ctx.arc(cx, cy, r, 0, Math.PI * 2);
    ctx.stroke();
  }

  // Outer calibrated degree ticks
  for (let deg = 0; deg < 360; deg += 2) {
    const rad = (deg * Math.PI) / 180;
    const isMajor = deg % 30 === 0;
    const isMid = deg % 10 === 0;
    const inner = isMajor ? 404 : isMid ? 420 : 432;
    const outer = 446;

    ctx.strokeStyle = isMajor
      ? 'rgba(0, 240, 255, 0.85)'
      : isMid
        ? 'rgba(210, 228, 245, 0.42)'
        : 'rgba(210, 228, 245, 0.16)';
    ctx.lineWidth = isMajor ? 2.5 : isMid ? 1.6 : 1;
    ctx.beginPath();
    ctx.moveTo(cx + Math.cos(rad) * inner, cy + Math.sin(rad) * inner);
    ctx.lineTo(cx + Math.cos(rad) * outer, cy + Math.sin(rad) * outer);
    ctx.stroke();

    if (isMajor && deg % 90 === 0) {
      ctx.save();
      ctx.translate(cx + Math.cos(rad) * 378, cy + Math.sin(rad) * 378);
      ctx.rotate(rad + Math.PI / 2);
      ctx.font = '700 22px ui-monospace, SFMono-Regular, Menlo, monospace';
      ctx.fillStyle = 'rgba(0, 240, 255, 0.78)';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText(`${String(deg).padStart(3, '0')}°`, 0, 0);
      ctx.restore();
    }
  }

  // Crisp inner hairline rings
  ctx.strokeStyle = 'rgba(0, 240, 255, 0.35)';
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.arc(cx, cy, 456, 0, Math.PI * 2);
  ctx.stroke();

  ctx.strokeStyle = 'rgba(255, 255, 255, 0.12)';
  ctx.lineWidth = 1.5;
  ctx.beginPath();
  ctx.arc(cx, cy, 344, 0, Math.PI * 2);
  ctx.stroke();

  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.anisotropy = Math.max(1, maxAnisotropy);
  tex.needsUpdate = true;
  return tex;
}

/**
 * Rich matte dark slate / architectural studio tabletop texture (zero cheesy wireframe grid!).
 */
export function createStudioSlateTextures(maxAnisotropy: number): {
  map: THREE.CanvasTexture;
  roughnessMap: THREE.CanvasTexture;
  dispose: () => void;
} {
  const size = 1024;
  const cx = size / 2;
  const cy = size / 2;
  const [cMap, ctxMap] = makeCanvas(size, size);
  const [cRough, ctxRough] = makeCanvas(size, size);

  // Deep matte slate radial spotlight falloff into seamless obsidian void
  const grad = ctxMap.createRadialGradient(cx, cy, 40, cx, cy, 500);
  grad.addColorStop(0, '#1d2430');
  grad.addColorStop(0.28, '#121720');
  grad.addColorStop(0.62, '#090d14');
  grad.addColorStop(1, '#06090f');
  ctxMap.fillStyle = grad;
  ctxMap.fillRect(0, 0, size, size);

  // Subtle architectural brushed stone grain
  for (let i = 0; i < 6500; i++) {
    const x = hash(i * 3.17) * size;
    const y = hash(i * 7.41) * size;
    const v = hash(i * 11.23);
    const len = 6 + v * 28;
    const alpha = 0.015 + v * 0.03;
    ctxMap.fillStyle = v > 0.5 ? `rgba(255,255,255,${alpha.toFixed(3)})` : `rgba(0,0,0,${alpha.toFixed(3)})`;
    ctxMap.fillRect(x, y, len, 1.5);
  }

  // Ultra-subtle architectural measurement rings (like a product photography turntable)
  for (const r of [145, 225, 315]) {
    ctxMap.strokeStyle = 'rgba(200, 225, 245, 0.055)';
    ctxMap.lineWidth = 1;
    ctxMap.beginPath();
    ctxMap.arc(cx, cy, r, 0, Math.PI * 2);
    ctxMap.stroke();
  }

  // Subtle matte roughness variation (slightly glossier directly under pedestal)
  const rGrad = ctxRough.createRadialGradient(cx, cy, 30, cx, cy, 480);
  rGrad.addColorStop(0, '#6e6e6e');
  rGrad.addColorStop(0.4, '#9a9a9a');
  rGrad.addColorStop(1, '#d8d8d8');
  ctxRough.fillStyle = rGrad;
  ctxRough.fillRect(0, 0, size, size);

  const map = new THREE.CanvasTexture(cMap);
  map.colorSpace = THREE.SRGBColorSpace;
  map.anisotropy = Math.max(1, maxAnisotropy);
  map.needsUpdate = true;

  const roughnessMap = new THREE.CanvasTexture(cRough);
  roughnessMap.colorSpace = THREE.NoColorSpace;
  roughnessMap.anisotropy = Math.max(1, maxAnisotropy);
  roughnessMap.needsUpdate = true;

  return {
    map,
    roughnessMap,
    dispose() {
      map.dispose();
      roughnessMap.dispose();
    },
  };
}

/**
 * Molten amber-orange annular flame texture for the exposed combustor core.
 */
export function createCombustorGlowTexture(): THREE.CanvasTexture {
  const [c, ctx] = makeCanvas(512, 128);
  const grad = ctx.createLinearGradient(0, 0, 0, 128);
  grad.addColorStop(0, '#3a1400');
  grad.addColorStop(0.25, '#c44b00');
  grad.addColorStop(0.5, '#ffaa2b');
  grad.addColorStop(0.75, '#e85a08');
  grad.addColorStop(1, '#3a1400');
  ctx.fillStyle = grad;
  ctx.fillRect(0, 0, 512, 128);

  // 12 bright fuel-injector flame plumes around circumference
  for (let i = 0; i < 12; i++) {
    const x = ((i + 0.5) / 12) * 512;
    const rg = ctx.createRadialGradient(x, 64, 3, x, 64, 28);
    rg.addColorStop(0, 'rgba(255, 248, 210, 0.95)');
    rg.addColorStop(0.45, 'rgba(255, 168, 40, 0.65)');
    rg.addColorStop(1, 'rgba(255, 90, 0, 0)');
    ctx.fillStyle = rg;
    ctx.fillRect(x - 30, 0, 60, 128);
  }

  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.wrapS = THREE.RepeatWrapping;
  tex.needsUpdate = true;
  return tex;
}
