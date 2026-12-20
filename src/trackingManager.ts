import * as THREE from 'three';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';
import type { TrackingTier } from './capabilityRouter';
import type { ScenePortal } from './scenePortal';

interface XRLightEstimateLike {
  primaryLightIntensity?: DOMPointReadOnly;
  primaryLightDirection?: DOMPointReadOnly;
}

interface XRLightProbeLike {
  readonly probeSpace?: XRSpace;
}

interface XRSessionOptional extends XRSession {
  requestLightProbe?: () => Promise<XRLightProbeLike>;
}

interface XRFrameOptional extends XRFrame {
  getLightEstimate?: (probe: XRLightProbeLike) => XRLightEstimateLike | null;
}

export interface TrackingCallbacks {
  onPlaced: () => void;
  onCardSelect: (cardId: string | null) => void;
  onSurfaceLockChanged: (locked: boolean) => void;
  onTrackingLossChanged: (lost: boolean) => void;
  onSessionEnded: () => void;
  onCameraDenied: () => void;
}

const _raycaster = new THREE.Raycaster();
const _ndc = new THREE.Vector2();
const _hitPos = new THREE.Vector3();
const _hitQuat = new THREE.Quaternion();
const _hitScale = new THREE.Vector3();
const _deskPlane = new THREE.Plane(new THREE.Vector3(0, 1, 0), 0);
const _intersectPt = new THREE.Vector3();

// Studio default camera pose (dramatic 3/4 front-right cutaway angle)
const STUDIO_CAM_POS = new THREE.Vector3(0.46, 0.27, 0.64);
const STUDIO_TARGET = new THREE.Vector3(0.0, 0.118, 0.0);

/**
 * Manages Tier 1 (WebXR hit-test/anchors/light-estimation),
 * Tier 2 (iOS Safari Live Camera Desk Mode + touch gestures),
 * and Tier 3 (Universal Desktop Virtual Desk 3D Studio with OrbitControls).
 */
export class TrackingManager {
  private readonly controls: OrbitControls;
  private activeTier: TrackingTier = 'studio';
  private isPlaced = false;
  private isPaused = false;
  private surfaceLocked = false;
  private trackingLost = false;

  // WebXR runtime handles
  private xrSession: XRSession | null = null;
  private xrRefSpace: XRReferenceSpace | null = null;
  private xrHitTestSource: XRHitTestSource | null = null;
  private xrLightProbe: XRLightProbeLike | null = null;
  private xrAnchor: XRAnchor | null = null;

  // Camera passthrough handle
  private cameraStream: MediaStream | null = null;

  // Gesture state for Tier 2 & raycast tap differentiation
  private activePointers = new Map<number, { x: number; y: number }>();
  private pointerDownPos = { x: 0, y: 0 };
  private pointerMoved = false;
  private lastPinchDist = 0;

  // Smooth studio camera reset animation
  private cameraResetActive = false;

  // Loop handles
  private lastFrameTime = performance.now();
  private rafId = 0;
  private softwareTimerId = 0;
  private studioLoopRunning = false;

  constructor(
    private readonly portal: ScenePortal,
    private readonly videoEl: HTMLVideoElement,
    private readonly overlayEl: HTMLElement,
    private readonly reducedMotion: boolean,
    private readonly callbacks: TrackingCallbacks,
  ) {
    this.controls = new OrbitControls(this.portal.camera, this.portal.renderer.domElement);
    this.controls.enableDamping = !this.portal.isSoftwareRenderer;
    this.controls.dampingFactor = 0.06;
    this.controls.enablePan = false;
    this.controls.minDistance = 0.34;
    this.controls.maxDistance = 1.65;
    this.controls.minPolarAngle = 0.12;
    this.controls.maxPolarAngle = Math.PI * 0.48;
    this.controls.target.copy(STUDIO_TARGET);
    this.portal.camera.position.copy(STUDIO_CAM_POS);
    this.controls.update();

    this.controls.addEventListener('start', () => {
      this.cameraResetActive = false;
    });

    const canvas = this.portal.renderer.domElement;
    canvas.addEventListener('pointerdown', this.onPointerDown);
    canvas.addEventListener('pointermove', this.onPointerMove);
    canvas.addEventListener('pointerup', this.onPointerUp);
    canvas.addEventListener('pointercancel', this.onPointerCancel);

    _raycaster.layers.set(1);
  }

  get currentTier(): TrackingTier {
    return this.activeTier;
  }

  get placed(): boolean {
    return this.isPlaced;
  }

  /** Starts the idle live preview behind the Landing Screen */
  startStudioPreview(): void {
    this.activeTier = 'studio';
    this.portal.setTier('studio');
    this.controls.enabled = true;
    this.isPlaced = true;
    this.portal.showPortalImmediate();
    this.startLoop();
  }

  async startStudioMode(): Promise<void> {
    await this.stopActiveAR();
    this.activeTier = 'studio';
    this.portal.setTier('studio');
    this.videoEl.classList.add('hidden');
    this.controls.enabled = true;
    this.portal.camera.position.copy(STUDIO_CAM_POS);
    this.controls.target.copy(STUDIO_TARGET);
    this.controls.update();
    this.isPlaced = true;
    this.setSurfaceLocked(true);
    this.setTrackingLost(false);
    this.portal.startReveal();
    this.callbacks.onPlaced();
    this.startLoop();
  }

  async startCameraMode(): Promise<boolean> {
    await this.stopActiveAR();
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: {
          facingMode: { ideal: 'environment' },
          width: { ideal: 1280 },
          height: { ideal: 720 },
        },
        audio: false,
      });
      this.cameraStream = stream;
      this.videoEl.srcObject = stream;
      this.videoEl.setAttribute('playsinline', '');
      this.videoEl.muted = true;
      this.videoEl.autoplay = true;
      await this.videoEl.play().catch(() => {});
      this.videoEl.classList.remove('hidden');

      this.activeTier = 'camera';
      this.portal.setTier('camera');
      this.controls.enabled = false;
      this.portal.camera.position.set(0, 0.28, 0.65);
      this.portal.camera.lookAt(0, 0.14, 0);
      this.isPlaced = false;
      this.setSurfaceLocked(true);
      this.setTrackingLost(false);
      this.portal.hidePortal();
      this.portal.reticle.visible = false;
      this.startLoop();
      return true;
    } catch {
      this.callbacks.onCameraDenied();
      return false;
    }
  }

  async startWebXRMode(): Promise<boolean> {
    if (!('xr' in navigator) || !navigator.xr) return false;
    await this.stopActiveAR();
    this.stopLoop();

    try {
      const sessionInit: XRSessionInit = {
        requiredFeatures: ['hit-test'],
        optionalFeatures: ['dom-overlay', 'anchors', 'light-estimation', 'local-floor'],
        domOverlay: { root: this.overlayEl },
      };

      const session = await navigator.xr.requestSession('immersive-ar', sessionInit);
      this.xrSession = session;
      session.addEventListener('end', this.onXRSessionEnd);
      session.addEventListener('select', this.onXRSelect);

      this.activeTier = 'webxr';
      this.portal.setTier('webxr');
      this.videoEl.classList.add('hidden');
      this.controls.enabled = false;
      this.isPlaced = false;
      this.setSurfaceLocked(false);
      this.setTrackingLost(false);
      this.portal.hidePortal();

      this.portal.renderer.xr.setReferenceSpaceType('local');
      await this.portal.renderer.xr.setSession(session);

      const refSpace = await session.requestReferenceSpace('local');
      const viewerSpace = await session.requestReferenceSpace('viewer');
      this.xrRefSpace = refSpace;

      if (session.requestHitTestSource) {
        this.xrHitTestSource = (await session.requestHitTestSource({ space: viewerSpace })) ?? null;
      }

      const optSession = session as XRSessionOptional;
      if (typeof optSession.requestLightProbe === 'function') {
        try {
          this.xrLightProbe = await optSession.requestLightProbe();
        } catch {
          this.xrLightProbe = null;
        }
      }

      this.lastFrameTime = performance.now();
      this.portal.renderer.setAnimationLoop(this.onXRFrame);
      return true;
    } catch {
      await this.stopActiveAR();
      return false;
    }
  }

  relocate(): void {
    if (this.activeTier === 'studio') {
      this.cameraResetActive = true;
      this.portal.resetTransform();
      this.portal.triggerGlitch(0.6);
      return;
    }

    this.portal.startRetract(() => {
      this.isPlaced = false;
      this.releaseAnchor();
      if (this.activeTier === 'webxr') {
        this.setSurfaceLocked(false);
      } else if (this.activeTier === 'camera') {
        this.setSurfaceLocked(true);
      }
      this.portal.resetTransform();
    });
  }

  setPaused(paused: boolean): void {
    this.isPaused = paused;
    if (paused) {
      this.stopLoop();
    } else if (this.activeTier !== 'webxr') {
      this.lastFrameTime = performance.now();
      this.startLoop();
    }
  }

  async stopActiveAR(): Promise<void> {
    this.releaseAnchor();

    if (this.xrHitTestSource) {
      try {
        this.xrHitTestSource.cancel();
      } catch {
        // Ignore
      }
      this.xrHitTestSource = null;
    }
    this.xrLightProbe = null;
    this.xrRefSpace = null;

    if (this.xrSession) {
      const s = this.xrSession;
      this.xrSession = null;
      s.removeEventListener('end', this.onXRSessionEnd);
      s.removeEventListener('select', this.onXRSelect);
      this.portal.renderer.setAnimationLoop(null);
      try {
        await s.end();
      } catch {
        // Session may already be ended
      }
    }

    if (this.cameraStream) {
      for (const track of this.cameraStream.getTracks()) {
        track.stop();
      }
      this.cameraStream = null;
    }
    this.videoEl.srcObject = null;
    this.videoEl.classList.add('hidden');
  }

  private releaseAnchor(): void {
    if (this.xrAnchor) {
      try {
        this.xrAnchor.delete();
      } catch {
        // Ignore
      }
      this.xrAnchor = null;
    }
  }

  private onXRSessionEnd = (): void => {
    this.portal.renderer.setAnimationLoop(null);
    this.releaseAnchor();
    this.xrHitTestSource = null;
    this.xrLightProbe = null;
    this.xrRefSpace = null;
    this.xrSession = null;
    this.callbacks.onSessionEnded();
  };

  private onXRSelect = (event: XRInputSourceEvent): void => {
    if (!this.isPlaced && this.portal.reticle.visible && this.xrRefSpace) {
      this.placeFromReticle(event.frame);
    }
  };

  private placeFromReticle(frame?: XRFrame): void {
    this.portal.reticle.matrix.decompose(_hitPos, _hitQuat, _hitScale);
    this.portal.portalRoot.position.copy(_hitPos);
    this.portal.portalRoot.quaternion.copy(_hitQuat);
    this.portal.reticle.visible = false;
    this.isPlaced = true;
    this.portal.startReveal();
    this.callbacks.onPlaced();

    // Bind persistent XRAnchor when supported
    const optFrame = frame as XRFrameOptional | undefined;
    if (optFrame && typeof optFrame.createAnchor === 'function' && this.xrRefSpace) {
      const transform = new XRRigidTransform({
        x: _hitPos.x,
        y: _hitPos.y,
        z: _hitPos.z,
        w: 1,
      });
      void optFrame
        .createAnchor(transform, this.xrRefSpace)
        .then((anchor) => {
          if (this.isPlaced && this.activeTier === 'webxr') {
            this.xrAnchor = anchor;
          } else {
            anchor.delete();
          }
        })
        .catch(() => {
          // Optional anchor creation unsupported on this frame
        });
    }
  }

  private onXRFrame = (timestamp: number, frame: XRFrame | undefined): void => {
    const dt = (timestamp - this.lastFrameTime) / 1000;
    this.lastFrameTime = timestamp;

    if (frame && this.xrRefSpace) {
      const viewerPose = frame.getViewerPose(this.xrRefSpace);
      this.setTrackingLost(!viewerPose);

      // Update light estimation when supported
      const optFrame = frame as XRFrameOptional;
      if (this.xrLightProbe && typeof optFrame.getLightEstimate === 'function') {
        try {
          const estimate = optFrame.getLightEstimate(this.xrLightProbe);
          if (estimate && estimate.primaryLightIntensity) {
            const p = estimate.primaryLightIntensity;
            const d = estimate.primaryLightDirection;
            const avg = (p.x + p.y + p.z) / 3;
            this.portal.setLightEstimationBoost(
              0.85 + Math.min(0.6, avg * 0.25),
              d?.x,
              d?.y,
              d?.z,
            );
          }
        } catch {
          // Ignore optional probe error
        }
      }

      // Hit-test reticle while placing
      if (!this.isPlaced && this.xrHitTestSource) {
        const hits = frame.getHitTestResults(this.xrHitTestSource);
        if (hits.length > 0) {
          const pose = hits[0].getPose(this.xrRefSpace);
          if (pose) {
            this.portal.reticle.visible = true;
            this.portal.reticle.matrix.fromArray(pose.transform.matrix);
            this.setSurfaceLocked(true);
          } else {
            this.portal.reticle.visible = false;
            this.setSurfaceLocked(false);
          }
        } else {
          this.portal.reticle.visible = false;
          this.setSurfaceLocked(false);
        }
      }

      // Follow persistent anchor to eliminate drift
      if (this.isPlaced && this.xrAnchor) {
        const anchorPose = frame.getPose(this.xrAnchor.anchorSpace, this.xrRefSpace);
        if (anchorPose) {
          this.portal.portalRoot.position.set(
            anchorPose.transform.position.x,
            anchorPose.transform.position.y,
            anchorPose.transform.position.z,
          );
          this.portal.portalRoot.quaternion.set(
            anchorPose.transform.orientation.x,
            anchorPose.transform.orientation.y,
            anchorPose.transform.orientation.z,
            anchorPose.transform.orientation.w,
          );
        }
      }
    }

    this.portal.step(dt);
    this.portal.render();
  };

  private setSurfaceLocked(locked: boolean): void {
    if (this.surfaceLocked === locked) return;
    this.surfaceLocked = locked;
    this.callbacks.onSurfaceLockChanged(locked);
  }

  private setTrackingLost(lost: boolean): void {
    if (this.trackingLost === lost) return;
    this.trackingLost = lost;
    this.portal.setTrackingLost(lost);
    this.callbacks.onTrackingLossChanged(lost);
  }

  private startLoop(): void {
    if (this.studioLoopRunning || this.activeTier === 'webxr' || this.isPaused) return;
    this.studioLoopRunning = true;
    this.lastFrameTime = performance.now();
    this.tick();
  }

  private stopLoop(): void {
    this.studioLoopRunning = false;
    if (this.rafId) {
      cancelAnimationFrame(this.rafId);
      this.rafId = 0;
    }
    if (this.softwareTimerId) {
      window.clearTimeout(this.softwareTimerId);
      this.softwareTimerId = 0;
    }
  }

  private scheduleNextSoftwareFrame(cb: () => void): void {
    const gl = this.portal.renderer.getContext() as WebGL2RenderingContext;
    if (gl && typeof gl.fenceSync === 'function') {
      const sync = gl.fenceSync(gl.SYNC_GPU_COMMANDS_COMPLETE, 0);
      gl.flush();
      const poll = () => {
        if (!this.studioLoopRunning) {
          if (sync) gl.deleteSync(sync);
          return;
        }
        const state = sync ? gl.getSyncParameter(sync, gl.SYNC_STATUS) : gl.ALREADY_SIGNALED;
        if (state === gl.UNSIGNALED) {
          this.softwareTimerId = window.setTimeout(poll, 8);
        } else {
          if (sync) gl.deleteSync(sync);
          this.softwareTimerId = window.setTimeout(cb, 80);
        }
      };
      this.softwareTimerId = window.setTimeout(poll, 8);
    } else {
      this.softwareTimerId = window.setTimeout(cb, 100);
    }
  }

  private tick = (): void => {
    if (!this.studioLoopRunning) return;
    const now = performance.now();
    const dt = Math.min(0.05, Math.max(0.001, (now - this.lastFrameTime) / 1000));
    this.lastFrameTime = now;

    if (this.activeTier === 'studio') {
      if (this.cameraResetActive) {
        this.portal.camera.position.lerp(STUDIO_CAM_POS, 1 - Math.exp(-7 * dt));
        this.controls.target.lerp(STUDIO_TARGET, 1 - Math.exp(-7 * dt));
        if (this.portal.camera.position.distanceTo(STUDIO_CAM_POS) < 0.006) {
          this.portal.camera.position.copy(STUDIO_CAM_POS);
          this.controls.target.copy(STUDIO_TARGET);
          this.cameraResetActive = false;
        }
      } else if (!this.reducedMotion && this.activePointers.size === 0 && !this.portal.isSoftwareRenderer) {
        // Gentle idle showcase breathing rotation only when untouched
        this.portal.rotateBy(dt * 0.045);
      }
      this.controls.update();
    }

    this.portal.step(dt);
    this.portal.render();

    if (this.portal.isSoftwareRenderer) {
      this.scheduleNextSoftwareFrame(this.tick);
    } else {
      this.rafId = requestAnimationFrame(this.tick);
    }
  };

  private updateNDC(clientX: number, clientY: number): void {
    const rect = this.portal.renderer.domElement.getBoundingClientRect();
    _ndc.x = ((clientX - rect.left) / Math.max(1, rect.width)) * 2 - 1;
    _ndc.y = -((clientY - rect.top) / Math.max(1, rect.height)) * 2 + 1;
  }

  private tryRaycastCard(clientX: number, clientY: number): string | null {
    if (!this.portal.isPortalVisible) return null;
    this.updateNDC(clientX, clientY);
    _raycaster.setFromCamera(_ndc, this.portal.camera);
    const hits = _raycaster.intersectObjects(this.portal.getSelectableObjects(), false);
    if (hits.length > 0) {
      const cardId = hits[0].object.userData.cardId;
      if (typeof cardId === 'string') return cardId;
    }
    return null;
  }

  private placeCameraPortalAtTap(clientX: number, clientY: number): void {
    this.updateNDC(clientX, clientY);
    _raycaster.setFromCamera(_ndc, this.portal.camera);
    if (_raycaster.ray.intersectPlane(_deskPlane, _intersectPt)) {
      const clampedX = Math.max(-0.28, Math.min(0.28, _intersectPt.x));
      const clampedZ = Math.max(-0.55, Math.min(0.22, _intersectPt.z));
      this.portal.portalRoot.position.set(clampedX, 0, clampedZ);
    } else {
      this.portal.portalRoot.position.set(0, 0, -0.05);
    }
    this.portal.portalRoot.quaternion.identity();
    this.isPlaced = true;
    this.portal.startReveal();
    this.callbacks.onPlaced();
  }

  private onPointerDown = (e: PointerEvent): void => {
    this.activePointers.set(e.pointerId, { x: e.clientX, y: e.clientY });
    if (this.activePointers.size === 1) {
      this.pointerDownPos.x = e.clientX;
      this.pointerDownPos.y = e.clientY;
      this.pointerMoved = false;
    } else if (this.activePointers.size === 2) {
      const pts = Array.from(this.activePointers.values());
      this.lastPinchDist = Math.hypot(pts[0].x - pts[1].x, pts[0].y - pts[1].y);
      this.pointerMoved = true;
    }
  };

  private onPointerMove = (e: PointerEvent): void => {
    const prev = this.activePointers.get(e.pointerId);
    if (!prev) return;
    const dx = e.clientX - prev.x;
    prev.x = e.clientX;
    prev.y = e.clientY;

    if (Math.hypot(e.clientX - this.pointerDownPos.x, e.clientY - this.pointerDownPos.y) > 8) {
      this.pointerMoved = true;
    }

    if (this.activeTier === 'studio') return;

    // 1-finger horizontal drag rotates hologram around Y-axis in WebXR/Camera mode
    if (this.activePointers.size === 1 && this.isPlaced) {
      this.portal.rotateBy(dx * 0.0085);
    } else if (this.activePointers.size === 2 && this.isPlaced) {
      const pts = Array.from(this.activePointers.values());
      const dist = Math.hypot(pts[0].x - pts[1].x, pts[0].y - pts[1].y);
      if (this.lastPinchDist > 8 && dist > 8) {
        this.portal.scaleBy(dist / this.lastPinchDist);
      }
      this.lastPinchDist = dist;
    }
  };

  private onPointerUp = (e: PointerEvent): void => {
    const wasSingleTap = !this.pointerMoved && this.activePointers.size === 1;
    this.activePointers.delete(e.pointerId);
    if (!wasSingleTap) return;

    if (!this.isPlaced && this.activeTier === 'camera') {
      this.placeCameraPortalAtTap(e.clientX, e.clientY);
      return;
    }

    const cardId = this.tryRaycastCard(e.clientX, e.clientY);
    if (cardId) {
      this.callbacks.onCardSelect(cardId);
    }
  };

  private onPointerCancel = (e: PointerEvent): void => {
    this.activePointers.delete(e.pointerId);
  };

  dispose(): void {
    this.stopLoop();
    void this.stopActiveAR();
    const canvas = this.portal.renderer.domElement;
    canvas.removeEventListener('pointerdown', this.onPointerDown);
    canvas.removeEventListener('pointermove', this.onPointerMove);
    canvas.removeEventListener('pointerup', this.onPointerUp);
    canvas.removeEventListener('pointercancel', this.onPointerCancel);
    this.controls.dispose();
  }
}
