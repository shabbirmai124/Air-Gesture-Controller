import * as THREE from 'three';

export interface HologramShaderOptions {
  color: number;
  secondaryColor?: number;
  baseOpacity?: number;
  fresnelPower?: number;
  scanDensity?: number;
  reducedMotion?: boolean;
}

/**
 * Razor-sharp aerospace CAD Fresnel hologram shader (used in X-Ray and Blueprint Holo modes).
 * Minimal cloudy fill so internal turbine stages remain clearly legible instead of washing out.
 */
export function createHologramMaterial(opts: HologramShaderOptions): THREE.ShaderMaterial {
  const baseColor = new THREE.Color(opts.color);
  const secondary = new THREE.Color(opts.secondaryColor ?? opts.color);

  return new THREE.ShaderMaterial({
    uniforms: {
      uTime: { value: 0 },
      uColor: { value: baseColor },
      uSecondary: { value: secondary },
      uBaseOpacity: { value: opts.baseOpacity ?? 0.08 },
      uFresnelPower: { value: opts.fresnelPower ?? 2.85 },
      uScanDensity: { value: opts.scanDensity ?? 170.0 },
      uGlitch: { value: 0 },
      uFade: { value: 1 },
      uLightBoost: { value: 1 },
      uReducedMotion: { value: opts.reducedMotion ? 1.0 : 0.0 },
    },
    vertexShader: /* glsl */ `
      uniform float uTime;
      uniform float uGlitch;
      uniform float uReducedMotion;

      varying vec3 vWorldPos;
      varying vec3 vWorldNormal;
      varying float vLocalY;

      void main() {
        vec3 pos = position;
        vLocalY = position.y;

        if (uReducedMotion < 0.5 && uGlitch > 0.001) {
          float wave = sin(position.y * 95.0 + uTime * 38.0);
          float band = step(0.72, fract(position.y * 16.0 - uTime * 5.0));
          pos.x += wave * band * 0.005 * uGlitch;
        }

        vec4 worldPos = modelMatrix * vec4(pos, 1.0);
        vWorldPos = worldPos.xyz;
        vWorldNormal = normalize(mat3(modelMatrix) * normal);

        gl_Position = projectionMatrix * viewMatrix * worldPos;
      }
    `,
    fragmentShader: /* glsl */ `
      uniform float uTime;
      uniform vec3 uColor;
      uniform vec3 uSecondary;
      uniform float uBaseOpacity;
      uniform float uFresnelPower;
      uniform float uScanDensity;
      uniform float uGlitch;
      uniform float uFade;
      uniform float uLightBoost;
      uniform float uReducedMotion;

      varying vec3 vWorldPos;
      varying vec3 vWorldNormal;
      varying float vLocalY;

      void main() {
        vec3 n = normalize(vWorldNormal);
        vec3 v = normalize(cameraPosition - vWorldPos);

        float ndotv = abs(dot(n, v));
        float fresnel = pow(clamp(1.0 - ndotv, 0.0, 1.0), uFresnelPower);

        float animTime = uReducedMotion > 0.5 ? 0.0 : uTime;
        float scan = 0.86 + 0.14 * sin(vWorldPos.y * uScanDensity - animTime * 3.4);
        float fineScan = smoothstep(0.92, 0.995, sin(vWorldPos.y * 340.0 + animTime * 6.0));

        float gradT = clamp(vLocalY * 3.5 + 0.35, 0.0, 1.0);
        vec3 tint = mix(uColor, uSecondary, gradT * 0.35);

        vec3 col = tint * (0.45 + fresnel * 1.45 + fineScan * 0.25) * uLightBoost;
        col += vec3(0.95, 0.99, 1.0) * pow(fresnel, 2.2) * 0.45 * uLightBoost;

        if (uGlitch > 0.001 && uReducedMotion < 0.5) {
          col += tint * uGlitch * 0.3;
        }

        float alpha = clamp((uBaseOpacity + fresnel * 0.78 + fineScan * 0.08) * scan * uFade, 0.0, 0.88);
        gl_FragColor = vec4(col, alpha);
      }
    `,
    transparent: true,
    depthWrite: false,
    side: THREE.FrontSide,
    blending: THREE.NormalBlending,
  });
}

/**
 * Ultra-subtle atmospheric projector light cone rising around the emitter bezel.
 */
export function createLightConeMaterial(color: number): THREE.ShaderMaterial {
  return new THREE.ShaderMaterial({
    uniforms: {
      uTime: { value: 0 },
      uColor: { value: new THREE.Color(color) },
      uOpacity: { value: 0 },
      uReducedMotion: { value: 0 },
    },
    vertexShader: /* glsl */ `
      varying vec2 vUv;
      varying vec3 vNormal;
      varying vec3 vViewPos;

      void main() {
        vUv = uv;
        vNormal = normalize(normalMatrix * normal);
        vec4 mvPos = modelViewMatrix * vec4(position, 1.0);
        vViewPos = -mvPos.xyz;
        gl_Position = projectionMatrix * mvPos;
      }
    `,
    fragmentShader: /* glsl */ `
      uniform float uTime;
      uniform vec3 uColor;
      uniform float uOpacity;
      uniform float uReducedMotion;

      varying vec2 vUv;
      varying vec3 vNormal;
      varying vec3 vViewPos;

      void main() {
        float t = uReducedMotion > 0.5 ? 0.0 : uTime;
        float verticalFade = pow(clamp(1.0 - vUv.y, 0.0, 1.0), 2.1);
        float bottomBoost = smoothstep(0.0, 0.12, vUv.y);
        float rays = 0.8 + 0.2 * sin(vUv.x * 50.265 + t * 0.45);
        float edge = clamp(abs(dot(normalize(vNormal), normalize(vViewPos))), 0.0, 1.0);
        float alpha = verticalFade * bottomBoost * rays * edge * uOpacity * 0.14;
        gl_FragColor = vec4(uColor, alpha);
      }
    `,
    transparent: true,
    depthWrite: false,
    side: THREE.DoubleSide,
    blending: THREE.AdditiveBlending,
  });
}

/**
 * Generates a realistic soft ambient-occlusion contact shadow beneath the pedestal.
 */
export function createContactShadowTexture(): THREE.CanvasTexture {
  const size = 256;
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d');
  if (ctx) {
    const grad = ctx.createRadialGradient(
      size / 2,
      size / 2,
      size * 0.18,
      size / 2,
      size / 2,
      size * 0.5,
    );
    grad.addColorStop(0, 'rgba(0, 0, 0, 0.92)');
    grad.addColorStop(0.6, 'rgba(0, 0, 0, 0.55)');
    grad.addColorStop(0.84, 'rgba(0, 0, 0, 0.18)');
    grad.addColorStop(1, 'rgba(0, 0, 0, 0)');
    ctx.fillStyle = grad;
    ctx.fillRect(0, 0, size, size);
  }
  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.needsUpdate = true;
  return tex;
}
