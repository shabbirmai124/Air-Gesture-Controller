import QRCode from 'qrcode';
import { CONFIG, type TelemetryCardConfig } from './config';
import type { DeviceCapabilities, TrackingTier } from './capabilityRouter';
import type { TelemetryReading } from './telemetry';
import type { VisualMode } from './proceduralTurbine';

export type AppScreen =
  | 'landing'
  | 'inapp-guard'
  | 'permission-primer'
  | 'permission-denied'
  | 'scanning'
  | 'active'
  | 'interrupted';

export interface UIActions {
  onLaunchClick: () => void;
  onConfirmPermission: () => void;
  onSwitchToStudio: () => void;
  onRelocate: () => void;
  onToggleCards: () => void;
  onToggleVisualMode: () => void;
  onSnapshot: () => void;
  onToggleMute: () => void;
  onExit: () => void;
  onResume: () => void;
  onSelectCard: (cardId: string | null) => void;
  onCopyLink: () => Promise<boolean>;
}

/**
 * Prevents UI interactions from bleeding into WebXR `select` events or 3D raycasts.
 */
function isolateUIElement(el: HTMLElement): void {
  const stop = (e: Event) => {
    e.stopPropagation();
  };
  el.addEventListener('pointerdown', stop);
  el.addEventListener('pointerup', stop);
  el.addEventListener('touchstart', stop, { passive: true });
  el.addEventListener('touchend', stop, { passive: true });
  el.addEventListener('click', stop);
  el.addEventListener('beforexrselect', (e) => {
    e.preventDefault();
    e.stopPropagation();
  });
}

function buildSparklineSVG(history: number[], minVal: number, maxVal: number, colorHex: string): string {
  if (history.length < 2) return '';
  const w = 220;
  const h = 44;
  const pad = 4;
  const span = Math.max(1e-4, maxVal - minVal);
  const pts = history.map((v, i) => {
    const x = pad + (i / (history.length - 1)) * (w - pad * 2);
    const norm = Math.max(0, Math.min(1, (v - minVal) / span));
    const y = h - pad - norm * (h - pad * 2);
    return `${x.toFixed(1)},${y.toFixed(1)}`;
  });
  return `
    <svg viewBox="0 0 ${w} ${h}" class="sparkline" aria-hidden="true">
      <polyline
        fill="none"
        stroke="${colorHex}"
        stroke-width="2"
        stroke-linecap="round"
        stroke-linejoin="round"
        points="${pts.join(' ')}"
      />
    </svg>
  `;
}

export class PortalUI {
  private screen: AppScreen = 'landing';
  private tier: TrackingTier = 'studio';
  private selectedCardId: string | null = null;
  private cardsVisible = true;
  private visualMode: VisualMode = 'hybrid';
  private muted = false;
  private trackingLost = false;
  private surfaceLocked = false;
  private showScanHint = false;
  private scanTimerId: number | null = null;
  private qrModalOpen = false;
  private snapshotDataUrl: string | null = null;
  private lastReadings = new Map<string, TelemetryReading>();
  private copyToast = false;
  private qrDataUrl: string | null = null;

  private readonly shell = document.createElement('div');
  private readonly ariaMirror = document.createElement('div');
  private readonly modalRoot = document.createElement('div');

  constructor(
    private readonly root: HTMLElement,
    private readonly caps: DeviceCapabilities,
    private readonly actions: UIActions,
  ) {
    this.shell.className = 'ui-shell';
    this.modalRoot.className = 'modal-root';

    this.ariaMirror.className = 'sr-only';
    this.ariaMirror.setAttribute('aria-live', 'polite');
    this.ariaMirror.setAttribute('aria-atomic', 'false');

    this.root.appendChild(this.shell);
    this.root.appendChild(this.modalRoot);
    this.root.appendChild(this.ariaMirror);

    isolateUIElement(this.shell);
    isolateUIElement(this.modalRoot);

    void this.generateQRCode();
    this.render();
  }

  private async generateQRCode(): Promise<void> {
    try {
      this.qrDataUrl = await QRCode.toDataURL(window.location.href, {
        width: 240,
        margin: 1,
        color: {
          dark: '#00F0FF',
          light: '#070e18',
        },
      });
      if (this.qrModalOpen) {
        this.renderModal();
      }
    } catch {
      this.qrDataUrl = null;
    }
  }

  setState(patch: {
    screen?: AppScreen;
    tier?: TrackingTier;
    selectedCardId?: string | null;
    cardsVisible?: boolean;
    visualMode?: VisualMode;
    muted?: boolean;
    trackingLost?: boolean;
    surfaceLocked?: boolean;
  }): void {
    const prevScreen = this.screen;
    if (patch.screen !== undefined) this.screen = patch.screen;
    if (patch.tier !== undefined) this.tier = patch.tier;
    if (patch.selectedCardId !== undefined) this.selectedCardId = patch.selectedCardId;
    if (patch.cardsVisible !== undefined) this.cardsVisible = patch.cardsVisible;
    if (patch.visualMode !== undefined) this.visualMode = patch.visualMode;
    if (patch.muted !== undefined) this.muted = patch.muted;
    if (patch.trackingLost !== undefined) this.trackingLost = patch.trackingLost;
    if (patch.surfaceLocked !== undefined) this.surfaceLocked = patch.surfaceLocked;

    if (this.screen === 'scanning' && prevScreen !== 'scanning') {
      this.showScanHint = false;
      this.clearScanTimer();
      this.scanTimerId = window.setTimeout(() => {
        if (this.screen === 'scanning') {
          this.showScanHint = true;
          this.render();
        }
      }, 6000);
    } else if (this.screen !== 'scanning') {
      this.clearScanTimer();
      this.showScanHint = false;
    }

    this.render();
  }

  updateReadings(readings: Map<string, TelemetryReading>): void {
    this.lastReadings = readings;

    // Update ARIA live mirror concisely
    const summaryParts: string[] = [];
    for (const c of CONFIG.cards) {
      const r = readings.get(c.id);
      if (r) summaryParts.push(`${c.label}: ${r.formattedValue}`);
    }
    this.ariaMirror.textContent = summaryParts.join('. ');

    // Patch open detail drawer live without recreating DOM focus
    if (this.screen === 'active' && this.selectedCardId) {
      const cfg = CONFIG.cards.find((c) => c.id === this.selectedCardId);
      const reading = readings.get(this.selectedCardId);
      if (cfg && reading) {
        const valEl = this.shell.querySelector('[data-live-value]');
        const sparkEl = this.shell.querySelector('[data-live-sparkline]');
        if (valEl) valEl.textContent = reading.formattedValue;
        if (sparkEl) {
          sparkEl.innerHTML = buildSparklineSVG(
            reading.history,
            cfg.minRange,
            cfg.maxRange,
            cfg.accent === 'amber' ? CONFIG.theme.amberHex : CONFIG.theme.cyanHex,
          );
        }
      }
    }
  }

  showSnapshot(dataUrl: string): void {
    this.snapshotDataUrl = dataUrl;
    this.qrModalOpen = false;
    this.renderModal();
  }

  openQRModal(): void {
    this.qrModalOpen = true;
    this.snapshotDataUrl = null;
    this.renderModal();
  }

  closeModals(): void {
    this.qrModalOpen = false;
    this.snapshotDataUrl = null;
    this.renderModal();
  }

  private clearScanTimer(): void {
    if (this.scanTimerId !== null) {
      window.clearTimeout(this.scanTimerId);
      this.scanTimerId = null;
    }
  }

  private getTierBadge(): string {
    if (this.tier === 'webxr') return 'WebXR AR';
    if (this.tier === 'camera') return 'Live Camera AR';
    return '3D Desk Studio';
  }

  private getSelectedCard(): TelemetryCardConfig | null {
    if (!this.selectedCardId) return null;
    return CONFIG.cards.find((c) => c.id === this.selectedCardId) ?? null;
  }

  private render(): void {
    this.shell.innerHTML = '';

    if (this.screen === 'landing') {
      this.renderLanding();
    } else if (this.screen === 'inapp-guard') {
      this.renderInAppGuard();
    } else if (this.screen === 'permission-primer') {
      this.renderPermissionPrimer();
    } else if (this.screen === 'permission-denied') {
      this.renderPermissionDenied();
    } else if (this.screen === 'scanning') {
      this.renderScanning();
    } else if (this.screen === 'active') {
      this.renderActive();
    } else if (this.screen === 'interrupted') {
      this.renderInterrupted();
    }

    this.renderModal();
  }

  private renderLanding(): void {
    const modeLabel =
      this.caps.recommendedTier === 'webxr'
        ? 'Markerless WebXR Ready'
        : this.caps.recommendedTier === 'camera'
          ? 'Live Camera AR Ready'
          : 'Desktop 3D Studio';

    const quickLookMarkup =
      CONFIG.quickLookUsdzUrl && this.caps.isIOS
        ? `<a rel="ar" href="${CONFIG.quickLookUsdzUrl}" class="btn btn-secondary">AR Quick Look (iOS)</a>`
        : '';

    this.shell.innerHTML = `
      <header class="top-bar">
        <div class="brand-lockup">
          <span class="brand-mark"></span>
          <span>${CONFIG.projectName}</span>
        </div>
        <div class="mode-tag">${modeLabel}</div>
      </header>
      <div class="landing-dock">
        <div class="landing-actions">
          <button type="button" class="btn btn-primary" data-action="launch">Launch Desk Portal</button>
          <button type="button" class="btn btn-secondary" data-action="studio">3D Studio</button>
          <button type="button" class="btn btn-secondary" data-action="visual-mode">
            ${this.visualMode === 'hybrid' ? 'Scan: X-Ray Holo' : 'View: Cutaway PBR'}
          </button>
          ${quickLookMarkup}
        </div>
        <p class="privacy-note">Drag to orbit · Scroll to zoom · Camera processing stays strictly on-device.</p>
      </div>
    `;

    this.shell.querySelector('[data-action="launch"]')?.addEventListener('click', () => {
      this.actions.onLaunchClick();
    });
    this.shell.querySelector('[data-action="studio"]')?.addEventListener('click', () => {
      this.actions.onSwitchToStudio();
    });
    this.shell.querySelector('[data-action="visual-mode"]')?.addEventListener('click', () => {
      this.actions.onToggleVisualMode();
    });
  }

  private renderInAppGuard(): void {
    const name = this.caps.inAppBrowserName ?? 'an in-app browser';
    this.shell.innerHTML = `
      <div class="center-card">
        <div class="card-eyebrow">BROWSER CHECK</div>
        <h2 class="card-title">Open in Chrome or Safari</h2>
        <p class="card-desc">
          You opened this link inside ${name}, which blocks WebXR and camera access. Copy the link below to open it in your device browser.
        </p>
        <div class="stack-actions">
          <button type="button" class="btn btn-primary" data-action="copy">
            ${this.copyToast ? 'Link Copied' : 'Copy Portal Link'}
          </button>
          <button type="button" class="btn btn-secondary" data-action="studio">
            Continue in 3D Desk Studio
          </button>
        </div>
      </div>
    `;

    this.shell.querySelector('[data-action="copy"]')?.addEventListener('click', async () => {
      const ok = await this.actions.onCopyLink();
      if (ok) {
        this.copyToast = true;
        this.render();
        window.setTimeout(() => {
          this.copyToast = false;
          if (this.screen === 'inapp-guard') this.render();
        }, 2000);
      }
    });
    this.shell.querySelector('[data-action="studio"]')?.addEventListener('click', () => {
      this.actions.onSwitchToStudio();
    });
  }

  private renderPermissionPrimer(): void {
    this.shell.innerHTML = `
      <div class="center-card">
        <div class="card-eyebrow">CAMERA ACCESS</div>
        <h2 class="card-title">Point at Your Desk</h2>
        <p class="card-desc">
          Camera access is used to anchor the 3D hologram portal onto your tabletop. Everything runs locally on your device—nothing is recorded or sent anywhere.
        </p>
        <div class="stack-actions">
          <button type="button" class="btn btn-primary" data-action="allow">Enable Camera & Start</button>
          <button type="button" class="btn btn-secondary" data-action="studio">Use 3D Desk Studio Instead</button>
        </div>
      </div>
    `;

    this.shell.querySelector('[data-action="allow"]')?.addEventListener('click', () => {
      this.actions.onConfirmPermission();
    });
    this.shell.querySelector('[data-action="studio"]')?.addEventListener('click', () => {
      this.actions.onSwitchToStudio();
    });
  }

  private renderPermissionDenied(): void {
    this.shell.innerHTML = `
      <div class="center-card">
        <div class="card-eyebrow amber">CAMERA UNAVAILABLE</div>
        <h2 class="card-title">Camera Permission Needed</h2>
        <p class="card-desc">
          Allow camera access in your browser settings to place the hologram on a real desk, or inspect the exact same model right now in the 3D Desk Studio.
        </p>
        <div class="stack-actions">
          <button type="button" class="btn btn-primary" data-action="studio">Open 3D Desk Studio</button>
          <button type="button" class="btn btn-secondary" data-action="retry">Try Camera Again</button>
        </div>
      </div>
    `;

    this.shell.querySelector('[data-action="studio"]')?.addEventListener('click', () => {
      this.actions.onSwitchToStudio();
    });
    this.shell.querySelector('[data-action="retry"]')?.addEventListener('click', () => {
      this.actions.onConfirmPermission();
    });
  }

  private renderScanning(): void {
    const heading =
      this.tier === 'webxr'
        ? this.surfaceLocked
          ? 'Desk Locked — Tap Anywhere to Place Portal'
          : 'Move Slowly Over a Well-Lit Desk'
        : 'Tap Anywhere on Your Desk to Drop the Portal';

    const hint = this.showScanHint
      ? `<p class="scan-tip">Try aiming at a textured desk area, notebook, or coaster for faster lock-in.</p>`
      : '';

    this.shell.innerHTML = `
      <header class="top-bar">
        <div class="brand-lockup">
          <span class="brand-mark"></span>
          <span>${CONFIG.projectName}</span>
        </div>
        <button type="button" class="icon-chip" data-action="exit">Exit</button>
      </header>
      <div class="scan-banner">
        <div class="scan-title">${heading}</div>
        ${hint}
      </div>
    `;

    this.shell.querySelector('[data-action="exit"]')?.addEventListener('click', () => {
      this.actions.onExit();
    });
  }

  private renderActive(): void {
    const selected = this.getSelectedCard();
    const reading = selected ? this.lastReadings.get(selected.id) : undefined;
    const accentHex = selected
      ? selected.accent === 'amber'
        ? CONFIG.theme.amberHex
        : CONFIG.theme.cyanHex
      : CONFIG.theme.cyanHex;

    const trackingToast = this.trackingLost
      ? `<div class="toast-banner">Move slowly over your desk to re-lock tracking</div>`
      : '';

    const cardPills = CONFIG.cards
      .map(
        (c) => `
        <button
          type="button"
          class="card-chip ${this.selectedCardId === c.id ? 'active' : ''} ${c.accent}"
          data-select-card="${c.id}"
        >${c.label}</button>
      `,
      )
      .join('');

    const statusBadge =
      selected && reading
        ? reading.stale
          ? '▲ Stale'
          : `${
              selected.statusLevel === 'optimal'
                ? '★'
                : selected.statusLevel === 'nominal'
                  ? '✓'
                  : selected.statusLevel === 'stable'
                    ? '◆'
                    : selected.statusLevel === 'active'
                      ? '▸'
                      : '▲'
            } ${selected.statusText}`
        : '';

    const drawerMarkup =
      selected && reading
        ? `
        <section class="detail-drawer ${selected.accent}" aria-label="${selected.label} details">
          <div class="drawer-head">
            <div>
              <div class="drawer-eyebrow">${selected.eyebrow} · ${selected.subsystem} · ${statusBadge}</div>
              <div class="drawer-title-row">
                <h3 class="drawer-title">${selected.label}</h3>
                <span class="drawer-value" data-live-value>${reading.formattedValue}</span>
              </div>
            </div>
            <button type="button" class="close-btn" data-action="close-drawer" aria-label="Close detail panel">✕</button>
          </div>
          <div class="drawer-body">
            <p class="drawer-desc">${selected.description}</p>
            <div class="sparkline-wrap" data-live-sparkline>
              ${buildSparklineSVG(reading.history, selected.minRange, selected.maxRange, accentHex)}
            </div>
          </div>
          <div class="drawer-specs">
            ${selected.specs
              .map(
                (s) => `
              <div class="spec-item">
                <span class="spec-key">${s.key}</span>
                <span class="spec-val">${s.value}</span>
              </div>`,
              )
              .join('')}
          </div>
        </section>
      `
        : '';

    const quickLookBtn =
      CONFIG.quickLookUsdzUrl && this.caps.isIOS
        ? `<a rel="ar" href="${CONFIG.quickLookUsdzUrl}" class="tool-btn">Quick Look</a>`
        : '';

    this.shell.innerHTML = `
      <header class="top-bar">
        <div class="brand-lockup">
          <span class="brand-mark"></span>
          <span>${CONFIG.projectName}</span>
        </div>
        <div class="top-meta">
          <span class="mode-tag">${this.getTierBadge()}</span>
        </div>
      </header>

      ${trackingToast}

      <div class="active-bottom">
        <div class="chip-strip" role="tablist" aria-label="Telemetry subsystems">
          ${cardPills}
        </div>
        ${drawerMarkup}
        <nav class="thumb-bar" aria-label="Portal controls">
          <button type="button" class="tool-btn is-on" data-action="visual-mode">
            ${this.visualMode === 'hybrid' ? 'Hybrid + Holo' : 'Full Holo Scan'}
          </button>
          <button type="button" class="tool-btn" data-action="relocate">
            ${this.tier === 'studio' ? 'Reset View' : 'Relocate'}
          </button>
          <button type="button" class="tool-btn ${this.cardsVisible ? 'is-on' : ''}" data-action="toggle-cards">
            ${this.cardsVisible ? 'Hide Cards' : 'Show Cards'}
          </button>
          <button type="button" class="tool-btn" data-action="snapshot">Snapshot</button>
          <button type="button" class="tool-btn" data-action="mute">
            ${this.muted ? 'Unmute' : 'Audio On'}
          </button>
          <button type="button" class="tool-btn" data-action="qr">Phone QR</button>
          ${quickLookBtn}
          <button type="button" class="tool-btn danger" data-action="exit">Exit</button>
        </nav>
      </div>
    `;

    this.shell.querySelectorAll('[data-select-card]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const id = btn.getAttribute('data-select-card');
        if (!id) return;
        this.actions.onSelectCard(this.selectedCardId === id ? null : id);
      });
    });

    this.shell.querySelector('[data-action="close-drawer"]')?.addEventListener('click', () => {
      this.actions.onSelectCard(null);
    });
    this.shell.querySelector('[data-action="visual-mode"]')?.addEventListener('click', () => {
      this.actions.onToggleVisualMode();
    });
    this.shell.querySelector('[data-action="relocate"]')?.addEventListener('click', () => {
      this.actions.onRelocate();
    });
    this.shell.querySelector('[data-action="toggle-cards"]')?.addEventListener('click', () => {
      this.actions.onToggleCards();
    });
    this.shell.querySelector('[data-action="snapshot"]')?.addEventListener('click', () => {
      this.actions.onSnapshot();
    });
    this.shell.querySelector('[data-action="mute"]')?.addEventListener('click', () => {
      this.actions.onToggleMute();
    });
    this.shell.querySelector('[data-action="qr"]')?.addEventListener('click', () => {
      this.openQRModal();
    });
    this.shell.querySelector('[data-action="exit"]')?.addEventListener('click', () => {
      this.actions.onExit();
    });
  }

  private renderInterrupted(): void {
    this.shell.innerHTML = `
      <div class="center-card">
        <div class="card-eyebrow">SESSION PAUSED</div>
        <h2 class="card-title">Portal Interrupted</h2>
        <p class="card-desc">Tap below to smoothly resume the 3D hologram portal and telemetry stream.</p>
        <div class="stack-actions">
          <button type="button" class="btn btn-primary" data-action="resume">Tap to Resume Portal</button>
          <button type="button" class="btn btn-secondary" data-action="exit">Back to Home</button>
        </div>
      </div>
    `;

    this.shell.querySelector('[data-action="resume"]')?.addEventListener('click', () => {
      this.actions.onResume();
    });
    this.shell.querySelector('[data-action="exit"]')?.addEventListener('click', () => {
      this.actions.onExit();
    });
  }

  private renderModal(): void {
    this.modalRoot.innerHTML = '';
    if (this.qrModalOpen) {
      this.modalRoot.innerHTML = `
        <div class="modal-backdrop" data-close-modal="1">
          <div class="modal-card" role="dialog" aria-modal="true" aria-label="Open on phone">
            <div class="drawer-head">
              <div>
                <div class="card-eyebrow">MOBILE HANDOFF</div>
                <h3 class="card-title">Open on Your Phone</h3>
              </div>
              <button type="button" class="close-btn" data-close-modal="1" aria-label="Close modal">✕</button>
            </div>
            <div class="qr-box">
              ${
                this.qrDataUrl
                  ? `<img src="${this.qrDataUrl}" alt="QR code to open Desk Hologram Portal on mobile" class="qr-image" />`
                  : `<div class="qr-fallback">Generating QR…</div>`
              }
            </div>
            <p class="card-desc">Scan with Android Chrome for markerless WebXR, or iPhone Safari for Live Camera Desk Mode.</p>
            <div class="stack-actions">
              <button type="button" class="btn btn-primary" data-action="modal-copy">
                ${this.copyToast ? 'Copied URL' : 'Copy Link'}
              </button>
            </div>
          </div>
        </div>
      `;
      this.modalRoot.querySelector('[data-action="modal-copy"]')?.addEventListener('click', async () => {
        const ok = await this.actions.onCopyLink();
        if (ok) {
          this.copyToast = true;
          this.renderModal();
          window.setTimeout(() => {
            this.copyToast = false;
            if (this.qrModalOpen) this.renderModal();
          }, 1800);
        }
      });
    } else if (this.snapshotDataUrl) {
      this.modalRoot.innerHTML = `
        <div class="modal-backdrop" data-close-modal="1">
          <div class="modal-card" role="dialog" aria-modal="true" aria-label="Snapshot preview">
            <div class="drawer-head">
              <div>
                <div class="card-eyebrow">CAPTURE READY</div>
                <h3 class="card-title">Portal Snapshot</h3>
              </div>
              <button type="button" class="close-btn" data-close-modal="1" aria-label="Close snapshot">✕</button>
            </div>
            <img src="${this.snapshotDataUrl}" alt="Captured Desk Hologram Portal frame" class="snapshot-preview" />
            <div class="stack-actions">
              <a href="${this.snapshotDataUrl}" download="desk-hologram-portal.png" class="btn btn-primary">Download PNG</a>
              ${
                typeof navigator.share === 'function'
                  ? `<button type="button" class="btn btn-secondary" data-action="share-snapshot">Share Snapshot</button>`
                  : ''
              }
              <button type="button" class="btn btn-secondary" data-close-modal="1">Done</button>
            </div>
          </div>
        </div>
      `;

      this.modalRoot.querySelector('[data-action="share-snapshot"]')?.addEventListener('click', async () => {
        if (!this.snapshotDataUrl) return;
        try {
          const res = await fetch(this.snapshotDataUrl);
          const blob = await res.blob();
          const file = new File([blob], 'desk-hologram-portal.png', { type: 'image/png' });
          if (navigator.canShare?.({ files: [file] })) {
            await navigator.share({ title: CONFIG.projectName, files: [file] });
          } else {
            await navigator.share({ title: CONFIG.projectName, url: window.location.href });
          }
        } catch {
          // User canceled share dialog
        }
      });
    }

    this.modalRoot.querySelectorAll('[data-close-modal]').forEach((el) => {
      el.addEventListener('click', (e) => {
        if (e.target === el || el.tagName === 'BUTTON') {
          this.closeModals();
        }
      });
    });
  }

  dispose(): void {
    this.clearScanTimer();
    this.shell.remove();
    this.modalRoot.remove();
    this.ariaMirror.remove();
  }
}
