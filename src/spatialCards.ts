import * as THREE from 'three';
import { CONFIG, type TelemetryCardConfig } from './config';
import type { TelemetryReading } from './telemetry';

interface CardNode {
  config: TelemetryCardConfig;
  group: THREE.Group;
  plane: THREE.Mesh;
  hitbox: THREE.Mesh;
  canvas: HTMLCanvasElement;
  ctx: CanvasRenderingContext2D;
  texture: THREE.CanvasTexture;
  material: THREE.MeshBasicMaterial;
  leaderLine: THREE.Line;
  leaderMaterial: THREE.LineBasicMaterial;
  anchorDot: THREE.Mesh;
  anchorRing: THREE.Mesh;
  anchorMat: THREE.MeshBasicMaterial;
  lastDisplayKey: string;
  baseScale: number;
  targetPos: THREE.Vector3;
  startPos: THREE.Vector3;
  bobPhase: number;
}

// 1024x512 crisp optical HUD resolution per spec
const CARD_WIDTH_PX = 1024;
const CARD_HEIGHT_PX = 512;
const CARD_WIDTH_M = 0.132;
const CARD_HEIGHT_M = 0.066;

const _camWorldPos = new THREE.Vector3();
const _cardWorldPos = new THREE.Vector3();

function getStatusGlyph(level: TelemetryCardConfig['statusLevel']): string {
  switch (level) {
    case 'optimal':
      return '★';
    case 'nominal':
      return '✓';
    case 'stable':
      return '◆';
    case 'active':
      return '▸';
    case 'warning':
      return '▲';
  }
}

function drawSparklineOnCanvas(
  ctx: CanvasRenderingContext2D,
  history: number[],
  minVal: number,
  maxVal: number,
  x: number,
  y: number,
  w: number,
  h: number,
  strokeHex: string,
  fillRgba: string,
): void {
  if (history.length < 2) return;
  const span = Math.max(1e-4, maxVal - minVal);

  ctx.save();
  ctx.beginPath();
  for (let i = 0; i < history.length; i++) {
    const px = x + (i / (history.length - 1)) * w;
    const norm = Math.max(0, Math.min(1, (history[i] - minVal) / span));
    const py = y + h - norm * h;
    if (i === 0) ctx.moveTo(px, py);
    else ctx.lineTo(px, py);
  }
  ctx.strokeStyle = strokeHex;
  ctx.lineWidth = 4.5;
  ctx.lineJoin = 'round';
  ctx.lineCap = 'round';
  ctx.stroke();

  // Subtle area fill underneath curve
  ctx.lineTo(x + w, y + h);
  ctx.lineTo(x, y + h);
  ctx.closePath();
  ctx.fillStyle = fillRgba;
  ctx.fill();
  ctx.restore();
}

function renderCardCanvas(
  ctx: CanvasRenderingContext2D,
  config: TelemetryCardConfig,
  reading: TelemetryReading | undefined,
  selected: boolean,
): void {
  const accentHex = config.accent === 'amber' ? CONFIG.theme.amberHex : CONFIG.theme.cyanHex;
  const accentFill =
    config.accent === 'amber' ? 'rgba(255, 176, 32, 0.14)' : 'rgba(0, 240, 255, 0.14)';
  const accentSoft =
    config.accent === 'amber' ? 'rgba(255, 176, 32, 0.22)' : 'rgba(0, 240, 255, 0.20)';

  ctx.clearRect(0, 0, CARD_WIDTH_PX, CARD_HEIGHT_PX);

  // Deep obsidian frosted optical glass panel with subtle vertical luminance sheen
  const bgGrad = ctx.createLinearGradient(0, 0, 0, CARD_HEIGHT_PX);
  bgGrad.addColorStop(0, selected ? 'rgba(18, 28, 44, 0.94)' : 'rgba(12, 19, 30, 0.86)');
  bgGrad.addColorStop(1, selected ? 'rgba(8, 13, 22, 0.96)' : 'rgba(7, 11, 18, 0.88)');

  const pad = 14;
  ctx.fillStyle = bgGrad;
  ctx.fillRect(pad, pad, CARD_WIDTH_PX - pad * 2, CARD_HEIGHT_PX - pad * 2);

  // Crisp 1px outer specular hairline
  ctx.strokeStyle = selected ? accentHex : 'rgba(220, 238, 255, 0.22)';
  ctx.lineWidth = selected ? 3.5 : 2;
  ctx.strokeRect(pad, pad, CARD_WIDTH_PX - pad * 2, CARD_HEIGHT_PX - pad * 2);

  // Subtle corner L-bracket accents (industrial visionOS / aerospace CAD aesthetic)
  const bLen = 40;
  const bThick = 5;
  ctx.fillStyle = accentHex;
  // Top-left
  ctx.fillRect(pad, pad, bLen, bThick);
  ctx.fillRect(pad, pad, bThick, bLen);
  // Top-right
  ctx.fillRect(CARD_WIDTH_PX - pad - bLen, pad, bLen, bThick);
  ctx.fillRect(CARD_WIDTH_PX - pad - bThick, pad, bThick, bLen);
  // Bottom-left
  ctx.fillRect(pad, CARD_HEIGHT_PX - pad - bThick, bLen, bThick);
  ctx.fillRect(pad, CARD_HEIGHT_PX - pad - bLen, bThick, bLen);
  // Bottom-right
  ctx.fillRect(CARD_WIDTH_PX - pad - bLen, CARD_HEIGHT_PX - pad - bThick, bLen, bThick);
  ctx.fillRect(CARD_WIDTH_PX - pad - bThick, CARD_HEIGHT_PX - pad - bLen, bThick, bLen);

  // Subtle horizontal divider rule
  ctx.fillStyle = 'rgba(255, 255, 255, 0.09)';
  ctx.fillRect(58, 128, CARD_WIDTH_PX - 116, 2);

  // Row 1: Spaced uppercase category eyebrow
  ctx.font = '700 32px ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace';
  ctx.fillStyle = accentHex;
  ctx.textAlign = 'left';
  ctx.textBaseline = 'middle';
  ctx.fillText(config.eyebrow, 58, 76);

  // Non-color-only status pill (icon + text)
  const statusLabel = reading?.stale
    ? '▲ STALE'
    : `${getStatusGlyph(config.statusLevel)} ${config.statusText.toUpperCase()}`;
  ctx.font = '700 28px ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace';
  const tw = ctx.measureText(statusLabel).width;
  const pillW = tw + 44;
  const pillH = 54;
  const pillX = CARD_WIDTH_PX - 58 - pillW;
  const pillY = 49;
  ctx.fillStyle = accentSoft;
  ctx.fillRect(pillX, pillY, pillW, pillH);
  ctx.strokeStyle = accentHex;
  ctx.lineWidth = 2;
  ctx.strokeRect(pillX, pillY, pillW, pillH);
  ctx.fillStyle = '#f2f7ff';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(statusLabel, pillX + pillW / 2, pillY + pillH / 2 + 1);

  // Row 2: Crisp bold tabular hero metric readout
  const valueText = reading?.formattedValue ?? String(config.baseValue);
  ctx.font = '700 112px ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace';
  ctx.fillStyle = '#ffffff';
  ctx.textAlign = 'left';
  ctx.textBaseline = 'middle';
  ctx.fillText(valueText, 58, 250);

  // Live animated mini-sparkline curve (right column)
  if (reading && reading.history.length > 1) {
    drawSparklineOnCanvas(
      ctx,
      reading.history,
      config.minRange,
      config.maxRange,
      620,
      188,
      344,
      122,
      accentHex,
      accentFill,
    );
  }

  // Row 3: Label & calibrated bar gauge
  ctx.font = '600 36px system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif';
  ctx.fillStyle = 'rgba(220, 234, 252, 0.80)';
  ctx.textAlign = 'left';
  ctx.textBaseline = 'middle';
  ctx.fillText(config.label, 58, 376);

  // Slim precision bar track
  const barX = 58;
  const barY = 432;
  const barW = CARD_WIDTH_PX - 116;
  const barH = 12;
  ctx.fillStyle = 'rgba(255, 255, 255, 0.12)';
  ctx.fillRect(barX, barY, barW, barH);
  const ratio = Math.max(0.06, Math.min(1, reading?.progress ?? 0.65));
  ctx.fillStyle = accentHex;
  ctx.fillRect(barX, barY, barW * ratio, barH);
}

export class SpatialCardsManager {
  readonly group = new THREE.Group();
  readonly hitboxes: THREE.Mesh[] = [];
  private nodes: CardNode[] = [];
  private selectedId: string | null = null;
  private visibleFlag = true;
  private cardGeo: THREE.PlaneGeometry;
  private hitboxGeo: THREE.PlaneGeometry;
  private dotGeo: THREE.SphereGeometry;
  private ringGeo: THREE.RingGeometry;
  private revealProgress = 0;
  private elapsedTime = 0;

  constructor(
    private readonly maxAnisotropy: number,
    private reducedMotion = false,
    cards: readonly TelemetryCardConfig[] = CONFIG.cards,
  ) {
    this.group.name = 'SpatialCardsGroup';
    this.cardGeo = new THREE.PlaneGeometry(CARD_WIDTH_M, CARD_HEIGHT_M);
    this.hitboxGeo = new THREE.PlaneGeometry(CARD_WIDTH_M * 1.15, CARD_HEIGHT_M * 1.25);
    this.dotGeo = new THREE.SphereGeometry(0.0036, 10, 10);
    this.ringGeo = new THREE.RingGeometry(0.0062, 0.0082, 20);

    for (let i = 0; i < cards.length; i++) {
      const cfg = cards[i];
      const canvas = document.createElement('canvas');
      canvas.width = CARD_WIDTH_PX;
      canvas.height = CARD_HEIGHT_PX;
      const ctx = canvas.getContext('2d');
      if (!ctx) continue;

      const texture = new THREE.CanvasTexture(canvas);
      texture.colorSpace = THREE.SRGBColorSpace;
      texture.anisotropy = Math.max(1, this.maxAnisotropy);
      texture.minFilter = THREE.LinearMipmapLinearFilter;
      texture.magFilter = THREE.LinearFilter;

      const material = new THREE.MeshBasicMaterial({
        map: texture,
        transparent: true,
        opacity: 0,
        depthWrite: false,
        side: THREE.DoubleSide,
      });

      const cardGroup = new THREE.Group();
      cardGroup.name = `OpticalCard_${cfg.id}`;

      const plane = new THREE.Mesh(this.cardGeo, material);
      plane.renderOrder = 5;
      cardGroup.add(plane);

      const hitboxMat = new THREE.MeshBasicMaterial({
        transparent: true,
        opacity: 0,
        depthWrite: false,
        side: THREE.DoubleSide,
      });
      const hitbox = new THREE.Mesh(this.hitboxGeo, hitboxMat);
      hitbox.userData.cardId = cfg.id;
      hitbox.layers.set(1);
      cardGroup.add(hitbox);
      this.hitboxes.push(hitbox);

      const targetPos = new THREE.Vector3(cfg.cardOffset[0], cfg.cardOffset[1], cfg.cardOffset[2]);
      const startPos = new THREE.Vector3(cfg.anchor[0], cfg.anchor[1], cfg.anchor[2]);
      cardGroup.position.copy(startPos);
      this.group.add(cardGroup);

      // Tapered hairline elbow leader line connecting exact turbine hotspot to card border
      const anchorPt = new THREE.Vector3(cfg.anchor[0], cfg.anchor[1], cfg.anchor[2]);
      const edgeX =
        targetPos.x < 0 ? targetPos.x + CARD_WIDTH_M * 0.49 : targetPos.x - CARD_WIDTH_M * 0.49;
      const elbowPt = new THREE.Vector3(
        anchorPt.x + (edgeX - anchorPt.x) * 0.58,
        targetPos.y,
        anchorPt.z + (targetPos.z - anchorPt.z) * 0.58,
      );
      const endPt = new THREE.Vector3(edgeX, targetPos.y, targetPos.z);

      const lineGeo = new THREE.BufferGeometry().setFromPoints([anchorPt, elbowPt, endPt]);
      const lineColor = cfg.accent === 'amber' ? CONFIG.theme.amber : CONFIG.theme.cyan;
      const leaderMaterial = new THREE.LineBasicMaterial({
        color: lineColor,
        transparent: true,
        opacity: 0,
        depthWrite: false,
      });
      const leaderLine = new THREE.Line(lineGeo, leaderMaterial);
      leaderLine.renderOrder = 4;
      this.group.add(leaderLine);

      // Tiny glowing target reticle pinned to exact engine sub-component
      const anchorMat = new THREE.MeshBasicMaterial({
        color: lineColor,
        transparent: true,
        opacity: 0,
        depthWrite: false,
        side: THREE.DoubleSide,
      });
      const anchorDot = new THREE.Mesh(this.dotGeo, anchorMat);
      anchorDot.position.copy(anchorPt);
      anchorDot.renderOrder = 4;
      anchorDot.userData.cardId = cfg.id;
      this.group.add(anchorDot);

      const anchorRing = new THREE.Mesh(this.ringGeo, anchorMat);
      anchorRing.position.copy(anchorPt);
      anchorRing.renderOrder = 4;
      this.group.add(anchorRing);

      const node: CardNode = {
        config: cfg,
        group: cardGroup,
        plane,
        hitbox,
        canvas,
        ctx,
        texture,
        material,
        leaderLine,
        leaderMaterial,
        anchorDot,
        anchorRing,
        anchorMat,
        lastDisplayKey: '',
        baseScale: 1,
        targetPos,
        startPos,
        bobPhase: i * 1.35,
      };
      renderCardCanvas(ctx, cfg, undefined, false);
      texture.needsUpdate = true;
      this.nodes.push(node);
    }
  }

  setReducedMotion(rm: boolean): void {
    this.reducedMotion = rm;
  }

  updateTelemetry(readings: Map<string, TelemetryReading>): void {
    for (let i = 0; i < this.nodes.length; i++) {
      const node = this.nodes[i];
      const reading = readings.get(node.config.id);
      const isSelected = this.selectedId === node.config.id;
      const key = `${reading?.displayText ?? ''}|sel:${isSelected ? 1 : 0}`;
      if (key === node.lastDisplayKey) continue;
      node.lastDisplayKey = key;
      renderCardCanvas(node.ctx, node.config, reading, isSelected);
      node.texture.needsUpdate = true;
    }
  }

  setSelected(id: string | null, readings: Map<string, TelemetryReading>): void {
    if (this.selectedId === id) return;
    this.selectedId = id;
    this.updateTelemetry(readings);
  }

  setCardsVisible(visible: boolean): void {
    this.visibleFlag = visible;
    this.group.visible = visible;
  }

  setRevealProgress(p: number): void {
    this.revealProgress = Math.max(0, Math.min(1, p));
  }

  updateYawOnly(camera: THREE.Camera, dt: number): void {
    if (!this.visibleFlag) return;
    this.elapsedTime += dt;
    camera.getWorldPosition(_camWorldPos);

    for (let i = 0; i < this.nodes.length; i++) {
      const node = this.nodes[i];
      const delay = i * 0.14;
      const span = 0.52;
      const rawT = Math.max(0, Math.min(1, (this.revealProgress - delay) / span));
      const inv = 1 - rawT;
      const eased = 1 - inv * inv * inv;

      node.group.position.lerpVectors(node.startPos, node.targetPos, eased);
      if (!this.reducedMotion && rawT >= 0.95) {
        node.group.position.y += Math.sin(this.elapsedTime * 1.15 + node.bobPhase) * 0.0028;
      }

      const isSelected = this.selectedId === node.config.id;
      const hasSelection = this.selectedId !== null;
      const targetScale = isSelected ? 1.1 : hasSelection ? 0.9 : 1.0;
      node.baseScale = THREE.MathUtils.damp(node.baseScale, targetScale, 8, dt);
      node.group.scale.setScalar(Math.max(0.001, eased * node.baseScale));

      const targetOpacity = hasSelection ? (isSelected ? 1.0 : 0.5) : 0.98;
      const alpha = rawT * targetOpacity;
      node.material.opacity = alpha;
      node.leaderMaterial.opacity = alpha * (isSelected ? 0.92 : 0.45);
      node.anchorMat.opacity = alpha * 0.92;

      node.group.getWorldPosition(_cardWorldPos);
      node.group.lookAt(_camWorldPos.x, _cardWorldPos.y, _camWorldPos.z);
      node.anchorRing.lookAt(_camWorldPos);
    }
  }

  dispose(): void {
    this.cardGeo.dispose();
    this.hitboxGeo.dispose();
    this.dotGeo.dispose();
    this.ringGeo.dispose();
    for (const node of this.nodes) {
      node.texture.dispose();
      node.material.dispose();
      (node.hitbox.material as THREE.Material).dispose();
      node.leaderLine.geometry.dispose();
      node.leaderMaterial.dispose();
      node.anchorMat.dispose();
    }
    this.nodes = [];
    this.hitboxes.length = 0;
  }
}
