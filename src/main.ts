import './styles.css';
import { AudioAndHaptics } from './audioAndHaptics';
import { probeCapabilities } from './capabilityRouter';
import { ScenePortal } from './scenePortal';
import { TelemetryEngine, trackEvent } from './telemetry';
import { TrackingManager } from './trackingManager';
import { PortalUI } from './uiAndTelemetry';

async function bootstrap(): Promise<void> {
  const container = document.getElementById('canvas-container');
  const videoEl = document.getElementById('camera-video') as HTMLVideoElement | null;
  const overlayEl = document.getElementById('ui-overlay');

  if (!container || !videoEl || !overlayEl) {
    throw new Error('Required DOM containers are missing from index.html');
  }

  const caps = await probeCapabilities();
  const audio = new AudioAndHaptics();
  const telemetry = new TelemetryEngine();

  let selectedCardId: string | null = null;
  let cardsVisible = true;
  let lastActiveTier = caps.recommendedTier;

  let ui: PortalUI;
  let tracking: TrackingManager;

  const portal = new ScenePortal(container, caps.isSoftwareGl, caps.reducedMotion, {
    onContextLost: () => {
      tracking.setPaused(true);
      ui.setState({ screen: 'interrupted' });
    },
    onContextRestored: () => {
      tracking.setPaused(false);
    },
    onRevealComplete: () => {
      // Reveal finished cleanly
    },
  });

  const handleCardSelect = (cardId: string | null): void => {
    selectedCardId = cardId;
    portal.cards.setSelected(cardId, telemetry.getReadings());
    if (cardId) {
      audio.playCardSelect();
      portal.triggerGlitch(0.45);
      trackEvent({ name: 'card_select', meta: { cardId } });
    }
    ui.setState({ selectedCardId });
  };

  tracking = new TrackingManager(portal, videoEl, overlayEl, caps.reducedMotion, {
    onPlaced: () => {
      audio.playPortalOpen();
      trackEvent({ name: 'portal_placed', meta: { tier: tracking.currentTier } });
      ui.setState({ screen: 'active', tier: tracking.currentTier });
    },
    onCardSelect: (cardId) => {
      handleCardSelect(selectedCardId === cardId ? null : cardId);
    },
    onSurfaceLockChanged: (locked) => {
      if (locked && !tracking.placed) {
        audio.playLockIn();
      }
      ui.setState({ surfaceLocked: locked });
    },
    onTrackingLossChanged: (lost) => {
      ui.setState({ trackingLost: lost });
    },
    onSessionEnded: () => {
      selectedCardId = null;
      portal.cards.setSelected(null, telemetry.getReadings());
      tracking.startStudioPreview();
      ui.setState({ screen: 'landing', tier: 'studio', selectedCardId: null, trackingLost: false });
      trackEvent({ name: 'exit' });
    },
    onCameraDenied: () => {
      trackEvent({ name: 'permission_denied' });
      ui.setState({ screen: 'permission-denied' });
    },
  });

  const enterPreferredAR = async (): Promise<void> => {
    if (caps.webxrSupported) {
      lastActiveTier = 'webxr';
      ui.setState({ screen: 'scanning', tier: 'webxr', surfaceLocked: false });
      const ok = await tracking.startWebXRMode();
      if (ok) {
        trackEvent({ name: 'permission_granted', meta: { tier: 'webxr' } });
        return;
      }
    }

    if (caps.cameraSupported && caps.isMobile) {
      lastActiveTier = 'camera';
      const ok = await tracking.startCameraMode();
      if (ok) {
        trackEvent({ name: 'permission_granted', meta: { tier: 'camera' } });
        ui.setState({ screen: 'scanning', tier: 'camera', surfaceLocked: true });
      }
      return;
    }

    lastActiveTier = 'studio';
    await tracking.startStudioMode();
  };

  ui = new PortalUI(overlayEl, caps, {
    onLaunchClick: () => {
      // Strictly unlock Web Audio inside direct click handler (iOS Safari requirement)
      audio.unlock();
      trackEvent({ name: 'portal_launch', meta: { recommended: caps.recommendedTier } });

      if (caps.isInAppBrowser) {
        ui.setState({ screen: 'inapp-guard' });
        return;
      }

      if (caps.recommendedTier === 'studio') {
        lastActiveTier = 'studio';
        void tracking.startStudioMode();
        return;
      }

      ui.setState({ screen: 'permission-primer' });
    },

    onConfirmPermission: () => {
      audio.unlock();
      void enterPreferredAR();
    },

    onSwitchToStudio: () => {
      audio.unlock();
      lastActiveTier = 'studio';
      void tracking.startStudioMode();
    },

    onRelocate: () => {
      audio.playRelocate();
      trackEvent({ name: 'relocate', meta: { tier: tracking.currentTier } });
      handleCardSelect(null);
      tracking.relocate();
      if (tracking.currentTier !== 'studio') {
        ui.setState({ screen: 'scanning', surfaceLocked: tracking.currentTier === 'camera' });
      }
    },

    onToggleCards: () => {
      cardsVisible = !cardsVisible;
      portal.cards.setCardsVisible(cardsVisible);
      if (!cardsVisible) handleCardSelect(null);
      ui.setState({ cardsVisible });
    },

    onToggleVisualMode: () => {
      const next = portal.getVisualMode() === 'hybrid' ? 'holo' : 'hybrid';
      portal.setVisualMode(next);
      audio.playCardSelect();
      ui.setState({ visualMode: next });
    },

    onSnapshot: () => {
      const dataUrl = portal.captureSnapshot(videoEl);
      if (dataUrl) {
        trackEvent({ name: 'snapshot', meta: { tier: tracking.currentTier } });
        ui.showSnapshot(dataUrl);
      }
    },

    onToggleMute: () => {
      const muted = audio.toggleMute();
      ui.setState({ muted });
    },

    onExit: () => {
      audio.playRelocate();
      selectedCardId = null;
      portal.cards.setSelected(null, telemetry.getReadings());
      void tracking.stopActiveAR().then(() => {
        tracking.startStudioPreview();
        ui.setState({
          screen: 'landing',
          tier: 'studio',
          selectedCardId: null,
          trackingLost: false,
        });
      });
      trackEvent({ name: 'exit' });
    },

    onResume: () => {
      audio.unlock();
      tracking.setPaused(false);
      if (lastActiveTier === 'studio') {
        ui.setState({ screen: 'active', tier: 'studio' });
      } else {
        void enterPreferredAR();
      }
    },

    onSelectCard: (cardId) => {
      handleCardSelect(cardId);
    },

    onCopyLink: async () => {
      try {
        await navigator.clipboard.writeText(window.location.href);
        return true;
      } catch {
        return false;
      }
    },
  });

  // Subscribe live 1 Hz telemetry to both 3D canvas cards & accessible HTML drawer
  const unsubscribeTelemetry = telemetry.subscribe((readings) => {
    portal.updateTelemetry(readings);
    ui.updateReadings(readings);
  });
  telemetry.start();

  // Start gentle live 3D turbine studio preview immediately behind landing screen
  tracking.startStudioPreview();
  trackEvent({ name: 'portal_view', meta: { tier: caps.recommendedTier } });

  // Keyboard shortcuts for Desktop 3D Studio accessibility
  const onKeyDown = (e: KeyboardEvent): void => {
    if (e.key === 'Escape') {
      ui.closeModals();
      handleCardSelect(null);
    } else if (e.key === 'r' || e.key === 'R') {
      tracking.relocate();
    } else if (e.key === 'm' || e.key === 'M') {
      const muted = audio.toggleMute();
      ui.setState({ muted });
    } else if (e.key === 'c' || e.key === 'C') {
      cardsVisible = !cardsVisible;
      portal.cards.setCardsVisible(cardsVisible);
      ui.setState({ cardsVisible });
    } else if (e.key === 'v' || e.key === 'V') {
      const next = portal.getVisualMode() === 'hybrid' ? 'holo' : 'hybrid';
      portal.setVisualMode(next);
      audio.playCardSelect();
      ui.setState({ visualMode: next });
    } else if (e.key === '1') {
      handleCardSelect('velocity');
    } else if (e.key === '2') {
      handleCardSelect('thermal');
    } else if (e.key === '3') {
      handleCardSelect('efficiency');
    } else if (e.key === '4') {
      handleCardSelect('maintenance');
    }
  };
  window.addEventListener('keydown', onKeyDown);

  const onResize = (): void => {
    portal.resize(container.clientWidth || window.innerWidth, container.clientHeight || window.innerHeight);
  };
  window.addEventListener('resize', onResize);

  const onVisibilityChange = (): void => {
    if (document.hidden) {
      tracking.setPaused(true);
      telemetry.stop();
      if (tracking.currentTier === 'camera' || tracking.currentTier === 'webxr') {
        ui.setState({ screen: 'interrupted' });
      }
    } else {
      telemetry.start();
      if (tracking.currentTier === 'studio') {
        tracking.setPaused(false);
      }
    }
  };
  document.addEventListener('visibilitychange', onVisibilityChange);

  window.addEventListener(
    'beforeunload',
    () => {
      window.removeEventListener('keydown', onKeyDown);
      window.removeEventListener('resize', onResize);
      document.removeEventListener('visibilitychange', onVisibilityChange);
      unsubscribeTelemetry();
      telemetry.dispose();
      tracking.dispose();
      portal.dispose();
      audio.dispose();
      ui.dispose();
    },
    { once: true },
  );
}

void bootstrap();
