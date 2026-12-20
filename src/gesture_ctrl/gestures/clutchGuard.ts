import type { ClutchState } from '../core/types';

export interface ClutchTickResult {
  state: ClutchState;
  toggled: boolean;
  holdProgress: number; // 0..1 for open-palm clutch hold ring
  idleRemainingMs: number;
}

/**
 * Intentional clutch guard preventing accidental triggers while typing,
 * drinking water, or talking with hands.
 * - Sleeping (Gray): ignores all gestures except manual wake or 1s open-palm wake hold.
 * - Arming (Amber): user is holding open palm to toggle state.
 * - Active (Green): gestures trigger normally inside the active control zone.
 * Auto-sleeps after idleSleepMs of no hand inside the active zone.
 */
export class ClutchGuard {
  private state: ClutchState = 'sleeping';
  private wakeHoldStartMs: number | null = null;
  private lastActiveZoneSeenMs: number | null = null;
  private palmReleasedSinceToggle = true;

  getState(): ClutchState {
    return this.state;
  }

  setState(next: ClutchState, nowMs: number): void {
    this.state = next;
    this.wakeHoldStartMs = null;
    if (next === 'active') {
      this.lastActiveZoneSeenMs = nowMs;
    }
  }

  toggle(nowMs: number): ClutchState {
    const next: ClutchState = this.state === 'active' ? 'sleeping' : 'active';
    this.setState(next, nowMs);
    return next;
  }

  tick(
    nowMs: number,
    hasHand: boolean,
    inActiveZone: boolean,
    isOpenPalm: boolean,
    holdRequiredMs: number,
    idleSleepMs: number,
  ): ClutchTickResult {
    // Track last time a hand was inside the active control zone
    if (hasHand && inActiveZone) {
      this.lastActiveZoneSeenMs = nowMs;
    }

    // Idle auto-sleep when no hand has been inside the active zone
    if (
      this.state === 'active' &&
      this.lastActiveZoneSeenMs !== null &&
      nowMs - this.lastActiveZoneSeenMs >= idleSleepMs
    ) {
      this.state = 'sleeping';
      this.wakeHoldStartMs = null;
    }

    const idleRemainingMs =
      this.state === 'active' && this.lastActiveZoneSeenMs !== null
        ? Math.max(0, Math.round(idleSleepMs - (nowMs - this.lastActiveZoneSeenMs)))
        : 0;

    if (!isOpenPalm) {
      this.palmReleasedSinceToggle = true;
      this.wakeHoldStartMs = null;
      return {
        state: this.state,
        toggled: false,
        holdProgress: 0,
        idleRemainingMs,
      };
    }

    // Require hand to be inside active zone & open palm released since prior toggle
    if (!inActiveZone || !this.palmReleasedSinceToggle) {
      this.wakeHoldStartMs = null;
      return {
        state: this.state,
        toggled: false,
        holdProgress: 0,
        idleRemainingMs,
      };
    }

    if (this.wakeHoldStartMs === null) {
      this.wakeHoldStartMs = nowMs;
    }

    const elapsed = nowMs - this.wakeHoldStartMs;
    const progress = Math.min(1, Math.max(0, elapsed / holdRequiredMs));

    if (elapsed >= holdRequiredMs) {
      this.state = this.state === 'active' ? 'sleeping' : 'active';
      this.wakeHoldStartMs = null;
      this.palmReleasedSinceToggle = false;
      if (this.state === 'active') {
        this.lastActiveZoneSeenMs = nowMs;
      }
      return {
        state: this.state,
        toggled: true,
        holdProgress: 1,
        idleRemainingMs: this.state === 'active' ? idleSleepMs : 0,
      };
    }

    return {
      state: this.state === 'sleeping' ? 'arming' : this.state,
      toggled: false,
      holdProgress: progress,
      idleRemainingMs,
    };
  }

  reset(): void {
    this.wakeHoldStartMs = null;
    this.palmReleasedSinceToggle = true;
  }
}
