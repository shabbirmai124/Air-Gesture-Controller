import * as THREE from 'three';
import { RoomEnvironment } from 'three/addons/environments/RoomEnvironment.js';
import { RectAreaLightUniformsLib } from 'three/addons/lights/RectAreaLightUniformsLib.js';
import { CONFIG } from './config';
import type { TrackingTier } from './capabilityRouter';
import { createContactShadowTexture, createLightConeMaterial } from './shaders';
import {
  buildProceduralTurbine,
  tryLoadCustomModel,
  type TurbineAssembly,
  type VisualMode,
} from './proceduralTurbine';
import { SpatialCardsManager } from './spatialCards';
import type { TelemetryReading } from './telemetry';
import { createStudioSlateTextures, createTurntableDialTexture } from './textures';

export interface ScenePortalCallbacks {
  onContextLost?: () => void;
  onContextRestored?: () => void;
  onRevealComplete?: () => void;
}

function createMoteSpriteTexture(): THREE.CanvasTexture {
  const size = 64;
  const c = document.createElement('canvas');
  c.width = size;
  c.height = size;
  const ctx = c.getContext('2d');
  if (ctx) {
    const g = ctx.createRadialGradient(size / 2, size / 2, 1, size / 2, size / 2, size / 2);
    g.addColorStop(0, 'rgba(180, 250, 255, 0.95)');
    g.addColorStop(0.35, 'rgba(0, 240, 255, 0.45)');
    g.addColorStop(1, 'rgba(0, 240, 255, 0)');
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, size, size);
  }
  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.needsUpdate = true;
  return tex;
}

function createLightSpillTexture(): THREE.CanvasTexture {
  const size = 256;
  const c = document.createElement('canvas');
  c.width = size;
  c.height = size;
  const ctx = c.getContext('2d');
  if (ctx) {
    const g = ctx.createRadialGradient(size / 2, size / 2, size * 0.14, size / 2, size / 2, size * 0.49);
    g.addColorStop(0, 'rgba(0, 240, 255, 0.24)');
    g.addColorStop(0.52, 'rgba(0, 180, 220, 0.10)');
    g.addColorStop(0.85, 'rgba(0, 120, 180, 0.02)');
    g.addColorStop(1, 'rgba(0, 0, 0, 0)');
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, size, size);
  }
  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.needsUpdate = true;
  return tex;
}

/**
 * Studio-grade Three.js portal renderer with ACES Filmic tone mapping, RoomEnvironment IBL,
 * soft shadows + ShadowMaterial catcher, machined titanium projector pedestal, and ambient motes.
 */
export class ScenePortal {
  readonly renderer: THREE.WebGLRenderer;
  readonly scene: THREE.Scene;
  readonly camera: THREE.PerspectiveCamera;
  readonly portalRoot = new THREE.Group();
  readonly reticle = new THREE.Group();
  readonly studioDeskGroup = new THREE.Group();
  readonly cards: SpatialCardsManager;

  private readonly turbine: TurbineAssembly;
  private customModelGroup: THREE.Group | null = null;
  private readonly riserGroup = new THREE.Group();
  private readonly lightConeMat: THREE.ShaderMaterial;
  private readonly emitterGlowMat: THREE.MeshBasicMaterial;
  private readonly ledPipMat: THREE.MeshBasicMaterial;
  private readonly spillMat: THREE.MeshBasicMaterial;
  private readonly shadowCatcher: THREE.Mesh;
  private readonly motePoints: THREE.Points;
  private readonly motePositions: Float32Array;
  private readonly moteSpeeds: Float32Array;
  private readonly moteMat: THREE.PointsMaterial;
  private readonly keyLight: THREE.DirectionalLight;
  private readonly rimLight: THREE.DirectionalLight;
  private readonly pmremTarget: THREE.WebGLRenderTarget;
  private readonly disposableGeos: THREE.BufferGeometry[] = [];
  private readonly disposableMats: THREE.Material[] = [];
  private readonly disposableTexs: THREE.Texture[] = [];
  private readonly texCleanup: Array<() => void> = [];

  private reducedMotion: boolean;
  private readonly isSoftwareGl: boolean;
  private activeTier: TrackingTier = 'studio';
  private visualMode: VisualMode = 'hybrid';

  private revealMode: 'hidden' | 'revealing' | 'open' | 'retracting' = 'hidden';
  private revealElapsed = 0;
  private glitchAmount = 0;
  private targetPortalScale = 1;
  private currentPortalScale = 1;
  private userYaw = 0;
  private targetUserYaw = 0;
  private elapsedTime = 0;
  private trackingDim = 1;
  private targetTrackingDim = 1;
  private onRetractDone: (() => void) | null = null;

  constructor(
    container: HTMLElement,
    isSoftwareGl: boolean,
    reducedMotion: boolean,
    private readonly callbacks: ScenePortalCallbacks = {},
  ) {
    this.isSoftwareGl = isSoftwareGl;
    this.reducedMotion = reducedMotion;

    this.renderer = new THREE.WebGLRenderer({
      antialias: !isSoftwareGl,
      alpha: true,
      premultipliedAlpha: false,
      powerPreference: 'high-performance',
      preserveDrawingBuffer: false,
    });
    this.renderer.outputColorSpace = THREE.SRGBColorSpace;
    this.renderer.toneMapping = THREE.ACESFilmicToneMapping;
    this.renderer.toneMappingExposure = 1.1;
    this.renderer.setPixelRatio(isSoftwareGl ? 1 : Math.min(window.devicePixelRatio || 1, 1.75));
    this.renderer.setSize(container.clientWidth || window.innerWidth, container.clientHeight || window.innerHeight);
    this.renderer.xr.enabled = true;
    this.renderer.shadowMap.enabled = !isSoftwareGl;
    this.renderer.shadowMap.type = THREE.PCFSoftShadowMap;

    const canvas = this.renderer.domElement;
    canvas.className = 'webgl-canvas';
    canvas.style.touchAction = 'none';
    container.appendChild(canvas);

    canvas.addEventListener('webglcontextlost', this.handleContextLost, false);
    canvas.addEventListener('webglcontextrestored', this.handleContextRestored, false);

    this.scene = new THREE.Scene();

    const width = container.clientWidth || window.innerWidth;
    const height = Math.max(1, container.clientHeight || window.innerHeight);
    this.camera = new THREE.PerspectiveCamera(
      42,
      width / height,
      CONFIG.dimensions.cameraNear,
      CONFIG.dimensions.cameraFar,
    );
    // Dramatic 3/4 cutaway showcase framing
    this.camera.position.set(0.42, 0.25, 0.56);
    this.camera.lookAt(0, 0.125, 0);

    // Real studio IBL reflections (assigned to scene.environment ONLY so AR stays transparent)
    const pmrem = new THREE.PMREMGenerator(this.renderer);
    this.pmremTarget = pmrem.fromScene(new RoomEnvironment(), 0.04);
    this.scene.environment = this.pmremTarget.texture;
    pmrem.dispose();

    // Balanced studio lighting rig with soft shadows tight around the 0.35m portal
    const hemiLight = new THREE.HemisphereLight(0xd4e9ff, 0x151a22, 0.72);
    this.scene.add(hemiLight);

    this.keyLight = new THREE.DirectionalLight(0xfff4e4, 2.25);
    this.keyLight.position.set(0.65, 1.15, 0.85);
    this.keyLight.castShadow = !isSoftwareGl;
    this.keyLight.shadow.mapSize.set(1024, 1024);
    this.keyLight.shadow.camera.near = 0.2;
    this.keyLight.shadow.camera.far = 3.2;
    const sd = 0.35;
    this.keyLight.shadow.camera.left = -sd;
    this.keyLight.shadow.camera.right = sd;
    this.keyLight.shadow.camera.top = sd;
    this.keyLight.shadow.camera.bottom = -sd;
    this.keyLight.shadow.bias = -0.0004;
    this.keyLight.shadow.normalBias = 0.01;
    this.scene.add(this.keyLight);

    this.rimLight = new THREE.DirectionalLight(0x63dfff, 1.35);
    this.rimLight.position.set(-0.85, 0.55, -0.75);
    this.scene.add(this.rimLight);

    // Studio overhead & side softbox reflections (skipped on software WebGL for performance)
    if (!isSoftwareGl) {
      RectAreaLightUniformsLib.init();
      const topBox = new THREE.RectAreaLight(0xffffff, 2.6, 0.9, 0.35);
      topBox.position.set(0, 0.78, 0.15);
      topBox.lookAt(0, 0.14, 0);
      this.scene.add(topBox);

      const sideBox = new THREE.RectAreaLight(0xb8e6ff, 1.8, 0.65, 0.35);
      sideBox.position.set(-0.62, 0.32, 0.42);
      sideBox.lookAt(0, 0.14, 0);
      this.scene.add(sideBox);
    }

    const maxAniso = this.renderer.capabilities.getMaxAnisotropy();

    // --- Tier 3 Desktop Studio Architectural Slate Tabletop ---
    const slate = createStudioSlateTextures(maxAniso);
    this.texCleanup.push(() => slate.dispose());
    const deskGeo = new THREE.PlaneGeometry(3.2, 3.2);
    deskGeo.rotateX(-Math.PI / 2);
    const deskMat = new THREE.MeshStandardMaterial({
      map: slate.map,
      roughnessMap: slate.roughnessMap,
      roughness: 1.0,
      metalness: 0.18,
    });
    const deskMesh = new THREE.Mesh(deskGeo, deskMat);
    deskMesh.position.y = -0.002;
    deskMesh.receiveShadow = true;
    this.studioDeskGroup.add(deskMesh);
    this.disposableGeos.push(deskGeo);
    this.disposableMats.push(deskMat);
    this.scene.add(this.studioDeskGroup);

    // --- Portal Root (origin = exact desk hit point at Y = 0) ---
    this.portalRoot.name = 'DeskPortalRoot';
    this.scene.add(this.portalRoot);

    const outerRadius = CONFIG.dimensions.emitterDiameter / 2; // 0.14m

    // Real Shadow Catcher Plane for WebXR & Camera AR modes (hidden in Tier 3 where desk catches shadows)
    const catcherGeo = new THREE.PlaneGeometry(0.95, 0.95);
    catcherGeo.rotateX(-Math.PI / 2);
    const catcherMat = new THREE.ShadowMaterial({ opacity: 0.42 });
    this.shadowCatcher = new THREE.Mesh(catcherGeo, catcherMat);
    this.shadowCatcher.position.y = 0.0005;
    this.shadowCatcher.receiveShadow = true;
    this.portalRoot.add(this.shadowCatcher);
    this.disposableGeos.push(catcherGeo);
    this.disposableMats.push(catcherMat);

    // Soft dark AO contact halo grounding the machined pedestal on any real or virtual desk
    const contactShadowTex = createContactShadowTexture();
    this.disposableTexs.push(contactShadowTex);
    const aoGeo = new THREE.PlaneGeometry(outerRadius * 2.95, outerRadius * 2.95);
    aoGeo.rotateX(-Math.PI / 2);
    const aoMat = new THREE.MeshBasicMaterial({
      map: contactShadowTex,
      transparent: true,
      opacity: 0.92,
      depthWrite: false,
      polygonOffset: true,
      polygonOffsetFactor: -1,
    });
    const aoPlane = new THREE.Mesh(aoGeo, aoMat);
    aoPlane.position.y = 0.0008;
    aoPlane.renderOrder = 0;
    this.portalRoot.add(aoPlane);

    // Delicate additive tabletop light spill around emitter collar
    const spillTex = createLightSpillTexture();
    this.disposableTexs.push(spillTex);
    const spillGeo = new THREE.PlaneGeometry(outerRadius * 3.4, outerRadius * 3.4);
    spillGeo.rotateX(-Math.PI / 2);
    this.spillMat = new THREE.MeshBasicMaterial({
      map: spillTex,
      transparent: true,
      opacity: 0.45,
      blending: THREE.AdditiveBlending,
      depthWrite: false,
      polygonOffset: true,
      polygonOffsetFactor: -2,
    });
    const spillPlane = new THREE.Mesh(spillGeo, this.spillMat);
    spillPlane.position.y = 0.0012;
    spillPlane.renderOrder = 1;
    this.portalRoot.add(spillPlane);

    // --- Invisible OCCLUSION CLOAK beneath Y = 0 (depthWrite ONLY, colorWrite FALSE) ---
    const cloakMat = new THREE.MeshBasicMaterial({
      colorWrite: false,
      depthWrite: true,
      side: THREE.DoubleSide,
    });
    const cloakSkirtGeo = new THREE.CylinderGeometry(outerRadius * 1.04, outerRadius * 1.04, 0.42, 48, 1, true);
    const cloakSkirt = new THREE.Mesh(cloakSkirtGeo, cloakMat);
    cloakSkirt.position.y = -0.21;
    cloakSkirt.renderOrder = 0;
    this.portalRoot.add(cloakSkirt);

    const collarMaskGeo = new THREE.RingGeometry(outerRadius * 0.94, outerRadius * 1.65, 56);
    collarMaskGeo.rotateX(-Math.PI / 2);
    const collarMask = new THREE.Mesh(collarMaskGeo, cloakMat);
    collarMask.position.y = 0.0;
    collarMask.renderOrder = 0;
    this.portalRoot.add(collarMask);

    // --- High-Detail Machined Titanium / Aluminum Emitter Pedestal ---
    const machinedOuterMat = new THREE.MeshPhysicalMaterial({
      color: 0x2a333f,
      metalness: 0.88,
      roughness: 0.28,
      clearcoat: 0.4,
      clearcoatRoughness: 0.22,
    });
    const anodizedDarkMat = new THREE.MeshStandardMaterial({
      color: 0x0e131a,
      metalness: 0.72,
      roughness: 0.44,
    });
    const chromeBoltMat = new THREE.MeshStandardMaterial({
      color: 0xc8d4e2,
      metalness: 0.96,
      roughness: 0.18,
    });

    // Multi-stepped chamfered outer flange ring
    const baseProfile: THREE.Vector2[] = [
      new THREE.Vector2(outerRadius * 0.84, 0.0),
      new THREE.Vector2(outerRadius * 1.13, 0.0),
      new THREE.Vector2(outerRadius * 1.15, 0.005),
      new THREE.Vector2(outerRadius * 1.09, 0.017),
      new THREE.Vector2(outerRadius * 0.98, 0.021),
      new THREE.Vector2(outerRadius * 0.88, 0.019),
      new THREE.Vector2(outerRadius * 0.84, 0.003),
    ];
    const baseGeo = new THREE.LatheGeometry(baseProfile, 64);
    const baseMesh = new THREE.Mesh(baseGeo, machinedOuterMat);
    baseMesh.castShadow = true;
    baseMesh.receiveShadow = true;
    baseMesh.renderOrder = 1;
    this.portalRoot.add(baseMesh);

    // Recessed dark-anodized chamber dial floor (genuine engraved compass telemetry markings)
    const dialTex = createTurntableDialTexture(maxAniso);
    this.disposableTexs.push(dialTex);
    const dialGeo = new THREE.CircleGeometry(outerRadius * 0.87, 56);
    dialGeo.rotateX(-Math.PI / 2);
    const dialMat = new THREE.MeshStandardMaterial({
      map: dialTex,
      metalness: 0.6,
      roughness: 0.48,
    });
    const dialMesh = new THREE.Mesh(dialGeo, dialMat);
    dialMesh.position.y = 0.004;
    dialMesh.receiveShadow = true;
    dialMesh.renderOrder = 1;
    this.portalRoot.add(dialMesh);

    // Recessed dark interior wall sleeve
    const sleeveGeo = new THREE.CylinderGeometry(outerRadius * 0.85, outerRadius * 0.85, 0.018, 48, 1, true);
    const sleeveMesh = new THREE.Mesh(sleeveGeo, anodizedDarkMat);
    sleeveMesh.position.y = 0.011;
    sleeveMesh.renderOrder = 1;
    this.portalRoot.add(sleeveMesh);

    // Instanced chamfered hex bolts around outer flange (24 bolts, 1 draw call!)
    const boltGeo = new THREE.CylinderGeometry(0.0028, 0.0028, 0.0035, 6);
    const boltInst = new THREE.InstancedMesh(boltGeo, chromeBoltMat, 24);
    boltInst.renderOrder = 1;
    const dummy = new THREE.Object3D();
    for (let i = 0; i < 24; i++) {
      const a = (i / 24) * Math.PI * 2;
      dummy.position.set(Math.cos(a) * (outerRadius * 1.035), 0.0205, Math.sin(a) * (outerRadius * 1.035));
      dummy.rotation.set(0, -a, 0);
      dummy.updateMatrix();
      boltInst.setMatrixAt(i, dummy.matrix);
    }
    boltInst.instanceMatrix.needsUpdate = true;
    boltInst.computeBoundingSphere();
    this.portalRoot.add(boltInst);

    // Instanced radial cooling vents around perimeter skirt (24 vents, 1 draw call!)
    const ventGeo = new THREE.BoxGeometry(0.004, 0.007, 0.012);
    const ventInst = new THREE.InstancedMesh(ventGeo, anodizedDarkMat, 24);
    ventInst.renderOrder = 1;
    for (let i = 0; i < 24; i++) {
      const a = ((i + 0.5) / 24) * Math.PI * 2;
      dummy.position.set(Math.cos(a) * (outerRadius * 1.12), 0.009, Math.sin(a) * (outerRadius * 1.12));
      dummy.rotation.set(0, -a + Math.PI / 2, 0);
      dummy.updateMatrix();
      ventInst.setMatrixAt(i, dummy.matrix);
    }
    ventInst.instanceMatrix.needsUpdate = true;
    ventInst.computeBoundingSphere();
    this.portalRoot.add(ventInst);

    // Instanced recessed micro-LED status pips (12 pips)
    const pipGeo = new THREE.SphereGeometry(0.0018, 8, 8);
    this.ledPipMat = new THREE.MeshBasicMaterial({
      color: CONFIG.theme.cyan,
      transparent: true,
      opacity: 0.9,
    });
    const pipInst = new THREE.InstancedMesh(pipGeo, this.ledPipMat, 12);
    pipInst.renderOrder = 2;
    for (let i = 0; i < 12; i++) {
      const a = (i / 12) * Math.PI * 2;
      dummy.position.set(Math.cos(a) * (outerRadius * 0.91), 0.0202, Math.sin(a) * (outerRadius * 0.91));
      dummy.rotation.set(0, 0, 0);
      dummy.updateMatrix();
      pipInst.setMatrixAt(i, dummy.matrix);
    }
    pipInst.instanceMatrix.needsUpdate = true;
    pipInst.computeBoundingSphere();
    this.portalRoot.add(pipInst);

    // Razor-thin recessed glowing sapphire optical emitter ring
    const glowRingGeo = new THREE.TorusGeometry(outerRadius * 0.865, 0.0018, 8, 64);
    glowRingGeo.rotateX(Math.PI / 2);
    this.emitterGlowMat = new THREE.MeshBasicMaterial({
      color: CONFIG.theme.cyan,
      transparent: true,
      opacity: 0,
      depthWrite: false,
    });
    const glowRing = new THREE.Mesh(glowRingGeo, this.emitterGlowMat);
    glowRing.position.y = 0.0195;
    glowRing.renderOrder = 2;
    this.portalRoot.add(glowRing);

    // Subtle atmospheric volumetric light cone rising from emitter aperture
    const coneGeo = new THREE.CylinderGeometry(outerRadius * 1.05, outerRadius * 0.86, 0.31, 36, 1, true);
    this.lightConeMat = createLightConeMaterial(CONFIG.theme.cyan);
    const lightCone = new THREE.Mesh(coneGeo, this.lightConeMat);
    lightCone.position.y = 0.175;
    lightCone.renderOrder = 2;
    this.portalRoot.add(lightCone);

    // Soft drifting low-opacity optical light motes (radial gradient sprites, never squares)
    const moteCount = 34;
    this.motePositions = new Float32Array(moteCount * 3);
    this.moteSpeeds = new Float32Array(moteCount);
    for (let i = 0; i < moteCount; i++) {
      const ang = (i / moteCount) * Math.PI * 2 + (i % 5) * 0.4;
      const rad = 0.03 + ((i * 19) % 100) / 100 * 0.095;
      this.motePositions[i * 3] = Math.cos(ang) * rad;
      this.motePositions[i * 3 + 1] = 0.03 + ((i * 37) % 100) / 100 * 0.25;
      this.motePositions[i * 3 + 2] = Math.sin(ang) * rad;
      this.moteSpeeds[i] = 0.012 + ((i * 13) % 10) * 0.0025;
    }
    const moteGeo = new THREE.BufferGeometry();
    moteGeo.setAttribute('position', new THREE.BufferAttribute(this.motePositions, 3));
    const moteTex = createMoteSpriteTexture();
    this.disposableTexs.push(moteTex);
    this.moteMat = new THREE.PointsMaterial({
      map: moteTex,
      size: 0.008,
      transparent: true,
      opacity: 0.35,
      depthWrite: false,
      blending: THREE.AdditiveBlending,
    });
    this.motePoints = new THREE.Points(moteGeo, this.moteMat);
    this.motePoints.renderOrder = 3;
    this.portalRoot.add(this.motePoints);

    this.disposableGeos.push(
      aoGeo,
      spillGeo,
      cloakSkirtGeo,
      collarMaskGeo,
      baseGeo,
      dialGeo,
      sleeveGeo,
      boltGeo,
      ventGeo,
      pipGeo,
      glowRingGeo,
      coneGeo,
      moteGeo,
    );
    this.disposableMats.push(
      aoMat,
      this.spillMat,
      cloakMat,
      machinedOuterMat,
      anodizedDarkMat,
      chromeBoltMat,
      dialMat,
      this.ledPipMat,
      this.emitterGlowMat,
      this.lightConeMat,
      this.moteMat,
    );

    // --- Rising Hero Asset (Cutaway Turbofan Core) ---
    this.riserGroup.name = 'TurbofanRiser';
    this.riserGroup.position.y = -0.32;
    this.portalRoot.add(this.riserGroup);

    this.turbine = buildProceduralTurbine(maxAniso, reducedMotion);
    this.riserGroup.add(this.turbine.root);

    // --- Optical Glass Floating Telemetry Cards ---
    this.cards = new SpatialCardsManager(maxAniso, reducedMotion);
    this.portalRoot.add(this.cards.group);

    // --- WebXR Hit-Test Reticle ---
    const retOuterGeo = new THREE.RingGeometry(outerRadius * 0.88, outerRadius, 48);
    retOuterGeo.rotateX(-Math.PI / 2);
    const retInnerGeo = new THREE.RingGeometry(0.012, 0.018, 24);
    retInnerGeo.rotateX(-Math.PI / 2);
    const retMat = new THREE.MeshBasicMaterial({
      color: CONFIG.theme.cyan,
      transparent: true,
      opacity: 0.9,
      depthWrite: false,
      side: THREE.DoubleSide,
    });
    this.reticle.add(new THREE.Mesh(retOuterGeo, retMat), new THREE.Mesh(retInnerGeo, retMat));
    this.reticle.visible = false;
    this.reticle.matrixAutoUpdate = false;
    this.scene.add(this.reticle);
    this.disposableGeos.push(retOuterGeo, retInnerGeo);
    this.disposableMats.push(retMat);

    // Optional drop-in custom GLB model hook
    void tryLoadCustomModel(this.renderer, reducedMotion).then((loaded) => {
      if (!loaded) return;
      this.customModelGroup = loaded;
      this.turbine.root.visible = false;
      this.riserGroup.add(loaded);
    });

    if (!isSoftwareGl) {
      this.renderer.compile(this.scene, this.camera);
    }

    this.setTier('studio');
  }

  private handleContextLost = (e: Event): void => {
    e.preventDefault();
    this.callbacks.onContextLost?.();
  };

  private handleContextRestored = (): void => {
    this.callbacks.onContextRestored?.();
  };

  setTier(tier: TrackingTier): void {
    this.activeTier = tier;
    if (tier === 'studio') {
      this.scene.background = new THREE.Color(0x06090f);
      this.scene.fog = new THREE.FogExp2(0x06090f, 0.42);
      this.studioDeskGroup.visible = true;
      this.shadowCatcher.visible = false;
      this.portalRoot.position.set(0, 0, 0);
      this.portalRoot.quaternion.identity();
      this.reticle.visible = false;
    } else {
      // Transparent background for live WebXR & iOS camera passthrough
      this.scene.background = null;
      this.scene.fog = null;
      this.renderer.setClearColor(0x000000, 0);
      this.studioDeskGroup.visible = false;
      this.shadowCatcher.visible = true;
    }
  }

  setVisualMode(mode: VisualMode): void {
    this.visualMode = mode;
    this.turbine.setVisualMode(mode);
    this.spillMat.opacity = mode === 'holo' ? 0.65 : 0.42;
    this.moteMat.opacity = mode === 'holo' ? 0.52 : 0.3;
    this.triggerGlitch(0.45);
  }

  getVisualMode(): VisualMode {
    return this.visualMode;
  }

  setReducedMotion(rm: boolean): void {
    this.reducedMotion = rm;
    this.lightConeMat.uniforms.uReducedMotion.value = rm ? 1.0 : 0.0;
    this.cards.setReducedMotion(rm);
  }

  setLightEstimationBoost(intensity: number, dirX?: number, dirY?: number, dirZ?: number): void {
    const clamped = Math.max(0.85, Math.min(1.5, intensity));
    this.turbine.setLightBoost(clamped);
    this.keyLight.intensity = 2.25 * clamped;
    if (dirX !== undefined && dirY !== undefined && dirZ !== undefined) {
      const len = Math.hypot(dirX, dirY, dirZ);
      if (len > 0.01) {
        this.keyLight.position.set((dirX / len) * 1.4, Math.max(0.45, (dirY / len) * 1.4), (dirZ / len) * 1.4);
      }
    }
  }

  setTrackingLost(lost: boolean): void {
    this.targetTrackingDim = lost ? 0.32 : 1.0;
  }

  triggerGlitch(intensity = 1.0): void {
    if (this.reducedMotion) return;
    this.glitchAmount = Math.max(this.glitchAmount, intensity);
  }

  rotateBy(deltaYaw: number): void {
    this.targetUserYaw += deltaYaw;
  }

  scaleBy(factor: number): void {
    this.targetPortalScale = Math.min(
      CONFIG.dimensions.maxScale,
      Math.max(CONFIG.dimensions.minScale, this.targetPortalScale * factor),
    );
  }

  resetTransform(): void {
    this.targetUserYaw = 0;
    this.targetPortalScale = 1;
  }

  showPortalImmediate(): void {
    this.portalRoot.visible = true;
    this.revealMode = 'open';
    this.revealElapsed = CONFIG.dimensions.revealDurationSec;
    this.emitterGlowMat.opacity = 1;
    this.lightConeMat.uniforms.uOpacity.value = 1;
    this.riserGroup.position.y = 0.016;
    this.cards.setRevealProgress(1);
    this.turbine.setFade(1);
  }

  startReveal(): void {
    this.portalRoot.visible = true;
    this.revealMode = 'revealing';
    this.revealElapsed = 0;
    this.glitchAmount = this.reducedMotion ? 0 : 0.75;
    this.emitterGlowMat.opacity = 0;
    this.lightConeMat.uniforms.uOpacity.value = 0;
    this.riserGroup.position.y = -0.32;
    this.cards.setRevealProgress(0);
    this.turbine.setFade(0.15);
  }

  hidePortal(): void {
    this.revealMode = 'hidden';
    this.portalRoot.visible = false;
    this.cards.setRevealProgress(0);
  }

  startRetract(onDone: () => void): void {
    if (this.revealMode === 'hidden') {
      onDone();
      return;
    }
    this.onRetractDone = onDone;
    this.revealMode = 'retracting';
    this.revealElapsed = 0;
    this.glitchAmount = this.reducedMotion ? 0 : 0.55;
  }

  get isPortalVisible(): boolean {
    return this.portalRoot.visible && this.revealMode !== 'hidden';
  }

  get isSoftwareRenderer(): boolean {
    return this.isSoftwareGl;
  }

  getSelectableObjects(): THREE.Object3D[] {
    return this.cards.hitboxes;
  }

  updateTelemetry(readings: Map<string, TelemetryReading>): void {
    this.cards.updateTelemetry(readings);
  }

  resize(width: number, height: number): void {
    const safeW = Math.max(1, width);
    const safeH = Math.max(1, height);
    this.camera.aspect = safeW / safeH;
    this.camera.updateProjectionMatrix();
    this.renderer.setSize(safeW, safeH);
  }

  step(dtRaw: number): void {
    const dt = Math.min(0.05, Math.max(0.001, dtRaw));
    this.elapsedTime += dt;

    this.userYaw = THREE.MathUtils.damp(this.userYaw, this.targetUserYaw, 10, dt);
    this.currentPortalScale = THREE.MathUtils.damp(this.currentPortalScale, this.targetPortalScale, 10, dt);
    this.riserGroup.rotation.y = this.userYaw;
    this.portalRoot.scale.setScalar(this.currentPortalScale);

    this.trackingDim = THREE.MathUtils.damp(this.trackingDim, this.targetTrackingDim, 6, dt);

    if (this.glitchAmount > 0.001) {
      this.glitchAmount = Math.max(0, this.glitchAmount - dt * 2.5);
    }
    this.turbine.setGlitch(this.glitchAmount);

    if (this.revealMode === 'revealing') {
      this.revealElapsed += dt;
      const t = this.revealElapsed;

      const ringT = Math.min(1, Math.max(0, t / 0.4));
      this.emitterGlowMat.opacity = ringT * this.trackingDim;

      const coneT = Math.min(1, Math.max(0, (t - 0.35) / 0.38));
      this.lightConeMat.uniforms.uOpacity.value = coneT * this.trackingDim;

      const riseT = Math.min(1, Math.max(0, (t - 0.65) / 0.68));
      const inv = 1 - riseT;
      const easedRise = 1 - inv * inv * inv;
      this.riserGroup.position.y = THREE.MathUtils.lerp(-0.32, 0.016, easedRise);
      this.turbine.setFade(Math.max(0.18, riseT) * this.trackingDim);

      const cardsT = Math.min(1, Math.max(0, (t - 1.25) / 0.55));
      this.cards.setRevealProgress(cardsT);

      if (t >= CONFIG.dimensions.revealDurationSec) {
        this.revealMode = 'open';
        this.cards.setRevealProgress(1);
        this.callbacks.onRevealComplete?.();
      }
    } else if (this.revealMode === 'open') {
      this.emitterGlowMat.opacity = 0.9 * this.trackingDim;
      this.lightConeMat.uniforms.uOpacity.value = (this.visualMode === 'holo' ? 1.15 : 0.72) * this.trackingDim;
      this.riserGroup.position.y = 0.016;
      this.turbine.setFade(this.trackingDim);
      this.cards.setRevealProgress(1);
    } else if (this.revealMode === 'retracting') {
      this.revealElapsed += dt;
      const p = Math.min(1, this.revealElapsed / 0.45);
      this.cards.setRevealProgress(1 - p);
      this.riserGroup.position.y = THREE.MathUtils.lerp(0.016, -0.32, p * p);
      this.lightConeMat.uniforms.uOpacity.value = 1 - p;
      this.emitterGlowMat.opacity = 1 - p;
      this.turbine.setFade(1 - p);
      if (p >= 1) {
        this.revealMode = 'hidden';
        this.portalRoot.visible = false;
        const cb = this.onRetractDone;
        this.onRetractDone = null;
        cb?.();
      }
    }

    // Gentle upward drift on optical light motes
    if (!this.reducedMotion && this.isPortalVisible) {
      const posAttr = this.motePoints.geometry.getAttribute('position') as THREE.BufferAttribute;
      const arr = this.motePositions;
      for (let i = 0; i < this.moteSpeeds.length; i++) {
        let y = arr[i * 3 + 1] + this.moteSpeeds[i] * dt;
        if (y > 0.3) y = 0.025;
        arr[i * 3 + 1] = y;
      }
      posAttr.needsUpdate = true;
    }

    this.lightConeMat.uniforms.uTime.value = this.elapsedTime;
    this.turbine.update(this.elapsedTime, dt, this.reducedMotion);
    if (this.customModelGroup && !this.reducedMotion) {
      this.customModelGroup.rotation.y += dt * 0.2;
    }

    this.portalRoot.updateMatrixWorld(true);
    this.cards.updateYawOnly(this.camera, dt);
  }

  render(): void {
    this.renderer.render(this.scene, this.camera);
  }

  captureSnapshot(videoEl?: HTMLVideoElement | null): string | null {
    try {
      this.renderer.render(this.scene, this.camera);
      const glCanvas = this.renderer.domElement;
      const out = document.createElement('canvas');
      out.width = glCanvas.width;
      out.height = glCanvas.height;
      const ctx = out.getContext('2d');
      if (!ctx) return null;

      if (this.activeTier === 'studio') {
        ctx.fillStyle = '#06090f';
        ctx.fillRect(0, 0, out.width, out.height);
      } else if (videoEl && videoEl.readyState >= 2 && videoEl.videoWidth > 0) {
        const vRatio = videoEl.videoWidth / videoEl.videoHeight;
        const cRatio = out.width / out.height;
        let dw = out.width;
        let dh = out.height;
        let dx = 0;
        let dy = 0;
        if (vRatio > cRatio) {
          dw = out.height * vRatio;
          dx = (out.width - dw) / 2;
        } else {
          dh = out.width / vRatio;
          dy = (out.height - dh) / 2;
        }
        ctx.drawImage(videoEl, dx, dy, dw, dh);
      }

      ctx.drawImage(glCanvas, 0, 0, out.width, out.height);
      return out.toDataURL('image/png');
    } catch {
      return null;
    }
  }

  dispose(): void {
    const canvas = this.renderer.domElement;
    canvas.removeEventListener('webglcontextlost', this.handleContextLost);
    canvas.removeEventListener('webglcontextrestored', this.handleContextRestored);

    this.turbine.dispose();
    this.cards.dispose();
    for (const g of this.disposableGeos) g.dispose();
    for (const m of this.disposableMats) m.dispose();
    for (const t of this.disposableTexs) t.dispose();
    for (const d of this.texCleanup) d();
    this.pmremTarget.dispose();
    this.renderer.dispose();
    if (canvas.parentNode) {
      canvas.parentNode.removeChild(canvas);
    }
  }
}
