export interface HeldKeyEvent {
  key: string;
  pressed: boolean;
  timestampMs: number;
}

/**
 * Tracks logically held virtual control keys for game steering and actions.
 * Guarantees clean key-up release on tracking dropout, clutch sleep, tab hide, or unmount.
 */
export class KeyboardAdapter {
  private readonly heldKeys = new Set<string>();
  private readonly listeners = new Set<(evt: HeldKeyEvent) => void>();

  subscribe(fn: (evt: HeldKeyEvent) => void): () => void {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  getHeldKeys(): string[] {
    return Array.from(this.heldKeys);
  }

  setKeyHeld(key: string, held: boolean, timestampMs: number): void {
    const isCurrentlyHeld = this.heldKeys.has(key);
    if (held && !isCurrentlyHeld) {
      this.heldKeys.add(key);
      this.emit({ key, pressed: true, timestampMs });
    } else if (!held && isCurrentlyHeld) {
      this.heldKeys.delete(key);
      this.emit({ key, pressed: false, timestampMs });
    }
  }

  updateSteerKeys(steerAxis: number, timestampMs: number): void {
    this.setKeyHeld('ArrowLeft', steerAxis < -0.15, timestampMs);
    this.setKeyHeld('ArrowRight', steerAxis > 0.15, timestampMs);
  }

  releaseAll(timestampMs: number): string[] {
    const released = Array.from(this.heldKeys);
    this.heldKeys.clear();
    for (const key of released) {
      this.emit({ key, pressed: false, timestampMs });
    }
    return released;
  }

  private emit(evt: HeldKeyEvent): void {
    for (const fn of this.listeners) {
      fn(evt);
    }
  }
}
