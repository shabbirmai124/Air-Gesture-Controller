import * as THREE from 'three';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { DRACOLoader } from 'three/addons/loaders/DRACOLoader.js';
import { KTX2Loader } from 'three/addons/loaders/KTX2Loader.js';
import { CONFIG } from './config';
import { createHologramMaterial } from './shaders';
import {
  createBrushedMetalTextures,
  createCarbonFiberTextures,
  createCombustorGlowTexture,
  createHeatTintedMetalTexture,
  createSpinnerSpiralTexture,
} from './textures';

export type VisualMode = 'hybrid' | 'holo';

export interface TurbineAssembly {
  root: THREE.Group;
  coreLight: THREE.PointLight;
  update: (time: number, dt: number, reducedMotion: boolean) => void;
  setVisualMode: (mode: VisualMode) => void;
  setGlitch: (amount: number) => void;
  setFade: (fade: number) => void;
  setLightBoost: (boost: number) => void;
  dispose: () => void;
}

interface MaterialSwapEntry {
  mesh: THREE.Mesh | THREE.InstancedMesh;
  physical: THREE.Material;
  holo: THREE.Material;
}

/**
 * Museum-grade Cutaway High-Bypass Turbofan Engine (Rolls-Royce Trent / GE9X inspired).
 * Pivots cleanly at bottom-center (0, 0, 0) resting flush on the machined emitter bezel.
 * Uses InstancedMesh for fan blades, compressor stages, turbine stages, guide vanes, and hex bolts.
 */
export function buildProceduralTurbine(
  maxAnisotropy: number,
  reducedMotion: boolean,
): TurbineAssembly {
  const root = new THREE.Group();
  root.name = 'TurbofanAssemblyRoot';

  const coreGroup = new THREE.Group();
  coreGroup.name = 'TurbofanCoreGroup';
  // Centerline elevation so nacelle clears the pedestal cradle cleanly
  coreGroup.position.set(0, 0.148, 0);
  // Subtle dramatic aerospace nose-up pitch
  coreGroup.rotation.set(-0.04, 0, 0);
  root.add(coreGroup);

  const geometries: THREE.BufferGeometry[] = [];
  const materials: THREE.Material[] = [];
  const holoMaterials: THREE.ShaderMaterial[] = [];
  const swapList: MaterialSwapEntry[] = [];
  const texDisposers: Array<() => void> = [];

  const trackGeo = <T extends THREE.BufferGeometry>(g: T): T => {
    geometries.push(g);
    return g;
  };
  const trackMat = <T extends THREE.Material>(m: T): T => {
    materials.push(m);
    return m;
  };

  // --- Procedural PBR Texture Sets ---
  const titaniumTex = createBrushedMetalTextures('#b4bec9', maxAnisotropy, 3, 2);
  const darkMetalTex = createBrushedMetalTextures('#2c3440', maxAnisotropy, 2, 2);
  const carbonTex = createCarbonFiberTextures(maxAnisotropy);
  const heatMetalTex = createHeatTintedMetalTexture(maxAnisotropy);
  const spinnerTex = createSpinnerSpiralTexture(maxAnisotropy);
  const combustorTex = createCombustorGlowTexture();
  texDisposers.push(
    () => titaniumTex.dispose(),
    () => darkMetalTex.dispose(),
    () => carbonTex.dispose(),
    () => heatMetalTex.dispose(),
    () => spinnerTex.dispose(),
    () => combustorTex.dispose(),
  );

  // --- Physical Aerospace Materials ---
  const titaniumMat = trackMat(
    new THREE.MeshPhysicalMaterial({
      color: 0xffffff,
      map: titaniumTex.map,
      roughnessMap: titaniumTex.roughnessMap,
      bumpMap: titaniumTex.bumpMap,
      bumpScale: 0.0012,
      metalness: 0.92,
      roughness: 0.28,
      clearcoat: 0.25,
      clearcoatRoughness: 0.22,
    }),
  );

  const chromeLipMat = trackMat(
    new THREE.MeshPhysicalMaterial({
      color: 0xe6edf5,
      metalness: 0.98,
      roughness: 0.14,
      clearcoat: 0.65,
      clearcoatRoughness: 0.08,
    }),
  );

  const darkAlloyMat = trackMat(
    new THREE.MeshStandardMaterial({
      color: 0xffffff,
      map: darkMetalTex.map,
      roughnessMap: darkMetalTex.roughnessMap,
      bumpMap: darkMetalTex.bumpMap,
      bumpScale: 0.0015,
      metalness: 0.85,
      roughness: 0.36,
    }),
  );

  const carbonCowlMat = trackMat(
    new THREE.MeshPhysicalMaterial({
      color: 0xffffff,
      map: carbonTex.map,
      roughnessMap: carbonTex.roughnessMap,
      bumpMap: carbonTex.bumpMap,
      bumpScale: 0.0018,
      metalness: 0.32,
      roughness: 0.34,
      clearcoat: 0.82,
      clearcoatRoughness: 0.16,
      side: THREE.DoubleSide,
    }),
  );

  const acousticLinerMat = trackMat(
    new THREE.MeshStandardMaterial({
      color: 0x35404f,
      metalness: 0.72,
      roughness: 0.56,
      side: THREE.DoubleSide,
    }),
  );

  const cutFaceMat = trackMat(
    new THREE.MeshStandardMaterial({
      color: 0xc24924, // Classic cutaway museum painted edge
      metalness: 0.25,
      roughness: 0.45,
      side: THREE.DoubleSide,
    }),
  );

  const heatInconelMat = trackMat(
    new THREE.MeshPhysicalMaterial({
      color: 0xffffff,
      map: heatMetalTex,
      metalness: 0.9,
      roughness: 0.32,
      clearcoat: 0.2,
    }),
  );

  const bronzePipeMat = trackMat(
    new THREE.MeshStandardMaterial({
      color: 0xb58a54,
      metalness: 0.92,
      roughness: 0.26,
    }),
  );

  const spinnerMat = trackMat(
    new THREE.MeshPhysicalMaterial({
      color: 0xffffff,
      map: spinnerTex,
      metalness: 0.65,
      roughness: 0.28,
      clearcoat: 0.55,
      clearcoatRoughness: 0.14,
    }),
  );

  const combustorGlowMat = trackMat(
    new THREE.MeshStandardMaterial({
      color: 0xff9b26,
      map: combustorTex,
      emissive: 0xff6e14,
      emissiveMap: combustorTex,
      emissiveIntensity: 2.3,
      roughness: 0.3,
      metalness: 0.1,
      side: THREE.DoubleSide,
    }),
  );

  // --- Refined Optical Hologram Materials (X-Ray / Blueprint mode & subtle shell) ---
  const holoCyan = createHologramMaterial({
    color: CONFIG.theme.cyan,
    secondaryColor: 0x5df7ff,
    baseOpacity: 0.08,
    fresnelPower: 2.6,
    scanDensity: 175,
    reducedMotion,
  });
  const holoBright = createHologramMaterial({
    color: 0x9efbff,
    secondaryColor: CONFIG.theme.cyan,
    baseOpacity: 0.12,
    fresnelPower: 2.0,
    scanDensity: 210,
    reducedMotion,
  });
  const holoAmber = createHologramMaterial({
    color: CONFIG.theme.amber,
    secondaryColor: 0xff621a,
    baseOpacity: 0.16,
    fresnelPower: 1.9,
    scanDensity: 185,
    reducedMotion,
  });
  const holoShellMat = createHologramMaterial({
    color: CONFIG.theme.cyan,
    secondaryColor: 0x00a8cc,
    baseOpacity: 0.025,
    fresnelPower: 3.6,
    scanDensity: 230,
    reducedMotion,
  });
  holoMaterials.push(holoCyan, holoBright, holoAmber, holoShellMat);
  materials.push(...holoMaterials);

  const registerMesh = <T extends THREE.Mesh | THREE.InstancedMesh>(
    mesh: T,
    physical: THREE.Material,
    holo: THREE.Material,
    cast = true,
  ): T => {
    mesh.material = physical;
    mesh.castShadow = cast;
    mesh.receiveShadow = cast;
    mesh.renderOrder = 2;
    swapList.push({ mesh, physical, holo });
    return mesh;
  };

  // --- 1. Outer Carbon-Fiber Cutaway Bypass Nacelle (235° arc exposing inner engine on +X/+Z side!) ---
  const nacelleStart = Math.PI * 0.56;
  const nacelleSweep = Math.PI * 1.32;

  const outerCowlProfile: THREE.Vector2[] = [
    new THREE.Vector2(0.066, -0.092),
    new THREE.Vector2(0.084, -0.068),
    new THREE.Vector2(0.098, -0.015),
    new THREE.Vector2(0.102, 0.045),
    new THREE.Vector2(0.095, 0.095),
    new THREE.Vector2(0.085, 0.112),
  ];
  const outerCowlGeo = trackGeo(new THREE.LatheGeometry(outerCowlProfile, 44, nacelleStart, nacelleSweep));
  outerCowlGeo.rotateX(Math.PI / 2);
  const outerCowl = registerMesh(
    new THREE.Mesh(outerCowlGeo, carbonCowlMat),
    carbonCowlMat,
    holoCyan,
  );
  outerCowl.name = 'NacelleOuterCarbon';
  coreGroup.add(outerCowl);

  // Inner acoustic barrel liner inside the cutaway nacelle
  const innerLinerProfile: THREE.Vector2[] = [
    new THREE.Vector2(0.084, 0.11),
    new THREE.Vector2(0.078, 0.088),
    new THREE.Vector2(0.082, 0.03),
    new THREE.Vector2(0.078, -0.04),
    new THREE.Vector2(0.061, -0.092),
  ];
  const innerLinerGeo = trackGeo(new THREE.LatheGeometry(innerLinerProfile, 40, nacelleStart, nacelleSweep));
  innerLinerGeo.rotateX(Math.PI / 2);
  const innerLiner = registerMesh(
    new THREE.Mesh(innerLinerGeo, acousticLinerMat),
    acousticLinerMat,
    holoCyan,
  );
  coreGroup.add(innerLiner);

  // Polished titanium intake leading-edge lip ring (full 360° for unmistakable jet silhouette!)
  const lipGeo = trackGeo(new THREE.TorusGeometry(0.0835, 0.0068, 16, 56));
  const intakeLip = registerMesh(new THREE.Mesh(lipGeo, chromeLipMat), chromeLipMat, holoBright);
  intakeLip.position.z = 0.108;
  intakeLip.name = 'IntakeChromeLip';
  coreGroup.add(intakeLip);

  // Build crisp cutaway flange edge trim bars following exact nacelle angles
  const trimBarCurve = new THREE.CatmullRomCurve3([
    new THREE.Vector3(0.085, 0, 0.111),
    new THREE.Vector3(0.098, 0, 0.045),
    new THREE.Vector3(0.096, 0, -0.015),
    new THREE.Vector3(0.082, 0, -0.068),
    new THREE.Vector3(0.064, 0, -0.092),
  ]);
  const trimGeo = trackGeo(new THREE.TubeGeometry(trimBarCurve, 24, 0.0032, 8, false));
  for (const ang of [nacelleStart - Math.PI / 2, nacelleStart + nacelleSweep - Math.PI / 2]) {
    const trim = registerMesh(new THREE.Mesh(trimGeo, cutFaceMat), cutFaceMat, holoAmber, false);
    trim.rotation.z = ang;
    coreGroup.add(trim);
  }

  // --- 2. Central Concentric Titanium Drive Shaft ---
  const shaftGeo = trackGeo(new THREE.CylinderGeometry(0.011, 0.011, 0.25, 20));
  shaftGeo.rotateX(Math.PI / 2);
  const driveShaft = registerMesh(new THREE.Mesh(shaftGeo, titaniumMat), titaniumMat, holoBright);
  driveShaft.position.z = -0.012;
  driveShaft.name = 'MainDriveShaft';
  coreGroup.add(driveShaft);

  // --- 3. Wide-Chord Swept Turbofan Rotor (20 real twisted airfoil blades!) ---
  const fanRotor = new THREE.Group();
  fanRotor.name = 'IntakeFanRotor';
  fanRotor.position.z = 0.072;
  coreGroup.add(fanRotor);

  const spinnerGeo = trackGeo(new THREE.ConeGeometry(0.025, 0.056, 32));
  spinnerGeo.rotateX(Math.PI / 2);
  const spinner = registerMesh(new THREE.Mesh(spinnerGeo, spinnerMat), spinnerMat, holoBright);
  spinner.position.z = 0.028;
  fanRotor.add(spinner);

  const spinnerHubGeo = trackGeo(new THREE.CylinderGeometry(0.025, 0.029, 0.022, 28));
  spinnerHubGeo.rotateX(Math.PI / 2);
  fanRotor.add(registerMesh(new THREE.Mesh(spinnerHubGeo, darkAlloyMat), darkAlloyMat, holoCyan));

  // Swept curved wide-chord fan blade profile
  const fanBladeShape = new THREE.Shape();
  fanBladeShape.moveTo(0.0, -0.0085);
  fanBladeShape.quadraticCurveTo(0.028, -0.014, 0.054, -0.008);
  fanBladeShape.lineTo(0.055, 0.009);
  fanBladeShape.quadraticCurveTo(0.025, 0.013, 0.0, 0.008);
  fanBladeShape.closePath();
  const fanBladeGeo = trackGeo(
    new THREE.ExtrudeGeometry(fanBladeShape, {
      depth: 0.0022,
      bevelEnabled: true,
      bevelThickness: 0.0005,
      bevelSize: 0.0005,
      bevelSegments: 2,
    }),
  );
  fanBladeGeo.translate(0.023, 0, -0.0011);

  const fanBladeCount = 20;
  const fanBlades = registerMesh(
    new THREE.InstancedMesh(fanBladeGeo, titaniumMat, fanBladeCount),
    titaniumMat,
    holoBright,
  );
  const dummy = new THREE.Object3D();
  for (let i = 0; i < fanBladeCount; i++) {
    const angle = (i / fanBladeCount) * Math.PI * 2;
    dummy.position.set(0, 0, 0);
    dummy.rotation.set(0.46, 0.14, angle);
    dummy.updateMatrix();
    fanBlades.setMatrixAt(i, dummy.matrix);
  }
  fanBlades.instanceMatrix.needsUpdate = true;
  fanBlades.computeBoundingSphere();
  fanRotor.add(fanBlades);

  // --- 4. Outlet Guide Vanes (24 fixed stators spanning bypass duct) ---
  const ogvGeo = trackGeo(new THREE.BoxGeometry(0.04, 0.0028, 0.018));
  const ogvMesh = registerMesh(new THREE.InstancedMesh(ogvGeo, darkAlloyMat, 24), darkAlloyMat, holoCyan);
  for (let i = 0; i < 24; i++) {
    const angle = (i / 24) * Math.PI * 2;
    dummy.position.set(Math.cos(angle) * 0.056, Math.sin(angle) * 0.056, 0.042);
    dummy.rotation.set(0.18, 0, angle);
    dummy.updateMatrix();
    ogvMesh.setMatrixAt(i, dummy.matrix);
  }
  ogvMesh.instanceMatrix.needsUpdate = true;
  ogvMesh.computeBoundingSphere();
  coreGroup.add(ogvMesh);

  // --- 5. Multi-Stage Axial Compressor (4 converging rotor discs with Instanced blades) ---
  const compressorGroup = new THREE.Group();
  compressorGroup.name = 'AxialCompressor';
  coreGroup.add(compressorGroup);

  const compStages = [
    { z: 0.032, radius: 0.044, blades: 22, h: 0.022 },
    { z: 0.017, radius: 0.041, blades: 26, h: 0.019 },
    { z: 0.003, radius: 0.038, blades: 28, h: 0.016 },
    { z: -0.01, radius: 0.036, blades: 30, h: 0.014 },
  ];
  const compBladeGeo = trackGeo(new THREE.BoxGeometry(0.018, 0.0018, 0.007));

  for (let s = 0; s < compStages.length; s++) {
    const st = compStages[s];
    const discGeo = trackGeo(new THREE.CylinderGeometry(st.radius - st.h * 0.55, st.radius - st.h * 0.55, 0.008, 28));
    discGeo.rotateX(Math.PI / 2);
    const disc = registerMesh(new THREE.Mesh(discGeo, darkAlloyMat), darkAlloyMat, holoCyan);
    disc.position.z = st.z;
    compressorGroup.add(disc);

    const bladeInst = registerMesh(
      new THREE.InstancedMesh(compBladeGeo, s % 2 === 0 ? titaniumMat : darkAlloyMat, st.blades),
      s % 2 === 0 ? titaniumMat : darkAlloyMat,
      holoBright,
    );
    for (let i = 0; i < st.blades; i++) {
      const a = (i / st.blades) * Math.PI * 2;
      dummy.position.set(Math.cos(a) * (st.radius - 0.006), Math.sin(a) * (st.radius - 0.006), st.z);
      dummy.rotation.set(0.55, 0.12, a);
      dummy.scale.set(st.h / 0.018, 1, 1);
      dummy.updateMatrix();
      bladeInst.setMatrixAt(i, dummy.matrix);
    }
    dummy.scale.set(1, 1, 1);
    bladeInst.instanceMatrix.needsUpdate = true;
    bladeInst.computeBoundingSphere();
    compressorGroup.add(bladeInst);
  }

  // Partial cutaway core casing wrapping back half of compressor
  const coreCasingGeo = trackGeo(new THREE.CylinderGeometry(0.049, 0.045, 0.068, 32, 1, true, Math.PI * 0.65, Math.PI * 1.25));
  coreCasingGeo.rotateX(Math.PI / 2);
  const coreCasing = registerMesh(
    new THREE.Mesh(coreCasingGeo, titaniumMat),
    titaniumMat,
    holoCyan,
  );
  coreCasing.position.z = 0.01;
  coreGroup.add(coreCasing);

  // --- 6. Bolted Structural Titanium Flange Rings + Instanced Hex Bolts ---
  const flangeZPositions = [0.048, -0.016, -0.066];
  const flangeGeo = trackGeo(new THREE.TorusGeometry(0.052, 0.0038, 10, 40));
  const boltGeo = trackGeo(new THREE.CylinderGeometry(0.0018, 0.0018, 0.005, 6));
  boltGeo.rotateX(Math.PI / 2);

  for (const fz of flangeZPositions) {
    const flange = registerMesh(new THREE.Mesh(flangeGeo, titaniumMat), titaniumMat, holoBright);
    flange.position.z = fz;
    coreGroup.add(flange);

    const bolts = registerMesh(new THREE.InstancedMesh(boltGeo, chromeLipMat, 16), chromeLipMat, holoBright, false);
    for (let i = 0; i < 16; i++) {
      const a = (i / 16) * Math.PI * 2;
      dummy.position.set(Math.cos(a) * 0.052, Math.sin(a) * 0.052, fz + 0.0032);
      dummy.rotation.set(0, 0, a);
      dummy.updateMatrix();
      bolts.setMatrixAt(i, dummy.matrix);
    }
    bolts.instanceMatrix.needsUpdate = true;
    bolts.computeBoundingSphere();
    coreGroup.add(bolts);
  }

  // --- 7. Exposed Annular Combustion Chamber (Glowing molten amber-orange core!) ---
  const combustorGeo = trackGeo(new THREE.TorusGeometry(0.036, 0.011, 16, 40));
  const combustor = registerMesh(
    new THREE.Mesh(combustorGeo, combustorGlowMat),
    combustorGlowMat,
    holoAmber,
    false,
  );
  combustor.position.z = -0.038;
  combustor.name = 'CombustorChamber';
  coreGroup.add(combustor);

  // Combustor inner perforated ceramic flame shield
  const flameShieldGeo = trackGeo(new THREE.CylinderGeometry(0.048, 0.046, 0.036, 28, 1, true, Math.PI * 0.85, Math.PI * 1.1));
  flameShieldGeo.rotateX(Math.PI / 2);
  const flameShield = registerMesh(new THREE.Mesh(flameShieldGeo, heatInconelMat), heatInconelMat, holoAmber);
  flameShield.position.z = -0.038;
  coreGroup.add(flameShield);

  // Warm local point light inside the combustor chamber so real metal blades catch fire reflections!
  const coreLight = new THREE.PointLight(0xff8c2a, 1.4, 0.42, 2);
  coreLight.position.set(0.025, 0.145, -0.038);
  root.add(coreLight);

  // --- 8. Curved Braided Fuel & Bleed-Air Manifold Conduits (TubeGeometry) ---
  for (let side = 0; side < 2; side++) {
    const sign = side === 0 ? 1 : -1;
    const pipeCurve = new THREE.CatmullRomCurve3([
      new THREE.Vector3(sign * 0.048, 0.025, 0.04),
      new THREE.Vector3(sign * 0.062, 0.028, 0.012),
      new THREE.Vector3(sign * 0.061, 0.012, -0.022),
      new THREE.Vector3(sign * 0.052, -0.008, -0.052),
      new THREE.Vector3(sign * 0.046, -0.022, -0.072),
    ]);
    const pipeGeo = trackGeo(new THREE.TubeGeometry(pipeCurve, 24, 0.0028, 8, false));
    const pipe = registerMesh(new THREE.Mesh(pipeGeo, bronzePipeMat), bronzePipeMat, holoAmber);
    coreGroup.add(pipe);
  }

  // --- 9. High & Low-Pressure Turbine Stages (Heat-tinted Inconel bronze, counter-rotating!) ---
  const turbineRotor = new THREE.Group();
  turbineRotor.name = 'ExhaustTurbineRotor';
  coreGroup.add(turbineRotor);

  const turbStages = [
    { z: -0.068, radius: 0.04, blades: 24 },
    { z: -0.082, radius: 0.045, blades: 26 },
    { z: -0.096, radius: 0.049, blades: 28 },
  ];
  const turbBladeGeo = trackGeo(new THREE.BoxGeometry(0.019, 0.002, 0.008));

  for (let s = 0; s < turbStages.length; s++) {
    const st = turbStages[s];
    const discGeo = trackGeo(new THREE.CylinderGeometry(st.radius - 0.008, st.radius - 0.008, 0.008, 28));
    discGeo.rotateX(Math.PI / 2);
    const disc = registerMesh(new THREE.Mesh(discGeo, heatInconelMat), heatInconelMat, holoAmber);
    disc.position.z = st.z;
    turbineRotor.add(disc);

    const inst = registerMesh(new THREE.InstancedMesh(turbBladeGeo, heatInconelMat, st.blades), heatInconelMat, holoAmber);
    for (let i = 0; i < st.blades; i++) {
      const a = (i / st.blades) * Math.PI * 2;
      dummy.position.set(Math.cos(a) * (st.radius - 0.005), Math.sin(a) * (st.radius - 0.005), st.z);
      dummy.rotation.set(-0.5, 0.14, a);
      dummy.updateMatrix();
      inst.setMatrixAt(i, dummy.matrix);
    }
    inst.instanceMatrix.needsUpdate = true;
    inst.computeBoundingSphere();
    turbineRotor.add(inst);
  }

  // --- 10. Iconic Serrated Chevron Exhaust Nozzle (GE9X / 787 style!) ---
  const petalCount = 14;
  const petalShape = new THREE.Shape();
  petalShape.moveTo(-0.011, 0);
  petalShape.lineTo(0.011, 0);
  petalShape.lineTo(0.0, 0.036);
  petalShape.closePath();
  const petalGeo = trackGeo(
    new THREE.ExtrudeGeometry(petalShape, { depth: 0.0018, bevelEnabled: false }),
  );
  const chevrons = registerMesh(
    new THREE.InstancedMesh(petalGeo, heatInconelMat, petalCount),
    heatInconelMat,
    holoAmber,
  );
  for (let i = 0; i < petalCount; i++) {
    const a = (i / petalCount) * Math.PI * 2;
    const r = 0.056;
    dummy.position.set(Math.cos(a) * r, Math.sin(a) * r, -0.095);
    dummy.rotation.set(0, 0, a - Math.PI / 2);
    dummy.rotateX(-Math.PI * 0.44);
    dummy.updateMatrix();
    chevrons.setMatrixAt(i, dummy.matrix);
  }
  chevrons.instanceMatrix.needsUpdate = true;
  chevrons.computeBoundingSphere();
  coreGroup.add(chevrons);

  // Heat-blued exhaust center plug cone
  const plugGeo = trackGeo(new THREE.ConeGeometry(0.029, 0.068, 28));
  plugGeo.rotateX(-Math.PI / 2);
  const exhaustPlug = registerMesh(new THREE.Mesh(plugGeo, heatInconelMat), heatInconelMat, holoAmber);
  exhaustPlug.position.z = -0.128;
  coreGroup.add(exhaustPlug);

  // --- 11. Subtle Machined Dual A-Frame Cradle Struts anchoring engine to pedestal ---
  const strutGroup = new THREE.Group();
  strutGroup.name = 'DisplayCradleStruts';
  const strutGeo = trackGeo(new THREE.BoxGeometry(0.0085, 0.095, 0.016));
  const leftStrut = registerMesh(new THREE.Mesh(strutGeo, darkAlloyMat), darkAlloyMat, holoCyan);
  leftStrut.position.set(-0.044, 0.045, 0.01);
  leftStrut.rotation.z = -0.26;
  const rightStrut = registerMesh(new THREE.Mesh(strutGeo, darkAlloyMat), darkAlloyMat, holoCyan);
  rightStrut.position.set(0.044, 0.045, 0.01);
  rightStrut.rotation.z = 0.26;

  // Rear stabilizer arm
  const rearStrutGeo = trackGeo(new THREE.BoxGeometry(0.011, 0.098, 0.012));
  const rearStrut = registerMesh(new THREE.Mesh(rearStrutGeo, darkAlloyMat), darkAlloyMat, holoCyan);
  rearStrut.position.set(0, 0.046, -0.056);
  rearStrut.rotation.x = 0.22;
  strutGroup.add(leftStrut, rightStrut, rearStrut);
  root.add(strutGroup);

  // --- 12. Subtle Optical Hologram Field Envelope (delicate Fresnel rim!) ---
  const fieldGeo = trackGeo(new THREE.CylinderGeometry(0.118, 0.118, 0.245, 36, 1, true));
  fieldGeo.rotateX(Math.PI / 2);
  const holoFieldShell = new THREE.Mesh(fieldGeo, holoShellMat);
  holoFieldShell.renderOrder = 3;
  coreGroup.add(holoFieldShell);

  // Thin crisp telemetry scan ring sweeping softly around engine
  const scanRingGeo = trackGeo(new THREE.TorusGeometry(0.118, 0.0011, 6, 64));
  const scanRingMat = trackMat(
    new THREE.MeshBasicMaterial({
      color: CONFIG.theme.cyan,
      transparent: true,
      opacity: 0.48,
      depthWrite: false,
    }),
  );
  const scanRing = new THREE.Mesh(scanRingGeo, scanRingMat);
  scanRing.renderOrder = 3;
  coreGroup.add(scanRing);

  let activeMode: VisualMode = 'hybrid';

  const setVisualMode = (mode: VisualMode): void => {
    activeMode = mode;
    for (const entry of swapList) {
      entry.mesh.material = mode === 'holo' ? entry.holo : entry.physical;
      entry.mesh.castShadow = mode === 'hybrid';
    }
    holoFieldShell.visible = true;
    scanRingMat.opacity = mode === 'holo' ? 0.72 : 0.34;
    coreLight.intensity = mode === 'holo' ? 0.45 : 1.4;
  };

  setVisualMode('hybrid');

  return {
    root,
    coreLight,
    update(time: number, dt: number, rm: boolean) {
      const mVal = rm ? 1.0 : 0.0;
      for (let i = 0; i < holoMaterials.length; i++) {
        holoMaterials[i].uniforms.uTime.value = time;
        holoMaterials[i].uniforms.uReducedMotion.value = mVal;
      }
      if (!rm) {
        fanRotor.rotation.z += dt * 4.4;
        compressorGroup.rotation.z += dt * 1.1; // subtle visible spool cue
        turbineRotor.rotation.z -= dt * 5.8;
        combustorTex.offset.x = (time * 0.08) % 1;
        combustorGlowMat.emissiveIntensity = 2.0 + Math.sin(time * 5.2) * 0.25;
        scanRing.position.z = Math.sin(time * 0.9) * 0.095;
        if (activeMode === 'hybrid') {
          coreLight.intensity = 1.25 + Math.sin(time * 5.2) * 0.18;
        }
      }
    },
    setVisualMode,
    setGlitch(amount: number) {
      for (let i = 0; i < holoMaterials.length; i++) {
        holoMaterials[i].uniforms.uGlitch.value = amount;
      }
    },
    setFade(fade: number) {
      for (let i = 0; i < holoMaterials.length; i++) {
        holoMaterials[i].uniforms.uFade.value = fade;
      }
      scanRingMat.opacity = (activeMode === 'holo' ? 0.72 : 0.34) * fade;
    },
    setLightBoost(boost: number) {
      for (let i = 0; i < holoMaterials.length; i++) {
        holoMaterials[i].uniforms.uLightBoost.value = boost;
      }
    },
    dispose() {
      for (const g of geometries) g.dispose();
      for (const m of materials) m.dispose();
      for (const d of texDisposers) d();
    },
  };
}

/**
 * Optional drop-in custom GLB loader supporting Draco and KTX2 compression.
 */
export async function tryLoadCustomModel(
  renderer: THREE.WebGLRenderer,
  reducedMotion: boolean,
): Promise<THREE.Group | null> {
  if (!CONFIG.customModelUrl) return null;

  let draco: DRACOLoader | null = null;
  let ktx2: KTX2Loader | null = null;
  try {
    const loader = new GLTFLoader();
    if (CONFIG.dracoDecoderPath) {
      draco = new DRACOLoader();
      draco.setDecoderPath(CONFIG.dracoDecoderPath);
      loader.setDRACOLoader(draco);
    }
    if (CONFIG.ktx2TranscoderPath) {
      ktx2 = new KTX2Loader();
      ktx2.setTranscoderPath(CONFIG.ktx2TranscoderPath);
      ktx2.detectSupport(renderer);
      loader.setKTX2Loader(ktx2);
    }

    const gltf = await loader.loadAsync(CONFIG.customModelUrl);
    const model = gltf.scene;
    const box = new THREE.Box3().setFromObject(model);
    const size = box.getSize(new THREE.Vector3());
    const center = box.getCenter(new THREE.Vector3());
    const maxDim = Math.max(size.x, size.y, size.z, 1e-4);
    const targetScale = (CONFIG.dimensions.hologramBoundRadius * 2) / maxDim;

    model.scale.setScalar(targetScale);
    model.position.set(
      -center.x * targetScale,
      -box.min.y * targetScale + 0.02,
      -center.z * targetScale,
    );

    const holoMat = createHologramMaterial({
      color: CONFIG.theme.cyan,
      reducedMotion,
    });

    model.traverse((obj) => {
      if ((obj as THREE.Mesh).isMesh) {
        const mesh = obj as THREE.Mesh;
        mesh.material = holoMat;
        mesh.renderOrder = 2;
      }
    });

    return model;
  } catch {
    return null;
  } finally {
    draco?.dispose();
    ktx2?.dispose();
  }
}
