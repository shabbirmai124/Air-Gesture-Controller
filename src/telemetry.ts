import { CONFIG, type TelemetryCardConfig } from './config';

export interface TelemetryReading {
  id: string;
  value: number;
  formattedValue: string;
  displayText: string;
  progress: number;
  history: number[];
  stale: boolean;
  lastUpdatedAt: number;
}

export type TelemetryListener = (readings: Map<string, TelemetryReading>) => void;

const HISTORY_LENGTH = 20;

/**
 * Documented live telemetry hook.
 * If CONFIG.telemetryEndpoint is configured, fetches JSON `{ values: Record<string, number> }`.
 * Otherwise generates smooth bounded simulated telemetry locally with zero network errors.
 */
export async function fetchTelemetry(
  cards: readonly TelemetryCardConfig[],
  tickIndex: number,
): Promise<{ values: Record<string, number>; stale: boolean }> {
  if (CONFIG.telemetryEndpoint) {
    try {
      const controller = new AbortController();
      const timer = window.setTimeout(() => controller.abort(), 3500);
      const res = await fetch(CONFIG.telemetryEndpoint, { signal: controller.signal });
      window.clearTimeout(timer);
      if (res.ok) {
        const json = (await res.json()) as { values?: Record<string, number> };
        if (json && typeof json.values === 'object' && json.values !== null) {
          return { values: json.values, stale: false };
        }
      }
      return { values: {}, stale: true };
    } catch {
      return { values: {}, stale: true };
    }
  }

  const values: Record<string, number> = {};
  for (let i = 0; i < cards.length; i++) {
    const c = cards[i];
    if (c.variance <= 0) {
      values[c.id] = c.baseValue;
      continue;
    }
    const wave =
      Math.sin(tickIndex * 0.42 + i * 1.7) * 0.6 +
      Math.cos(tickIndex * 0.19 + i * 0.9) * 0.4;
    const raw = c.baseValue + wave * c.variance;
    values[c.id] = Math.min(c.maxRange, Math.max(c.minRange, raw));
  }
  return { values, stale: false };
}

export function formatCardValue(card: TelemetryCardConfig, value: number): string {
  if (card.id === 'maintenance') {
    return `In ${Math.round(value)}${card.unit}`;
  }
  if (card.decimals === 0) {
    return `${Math.round(value).toLocaleString('en-US')}${card.unit === '°C' ? ' °C' : ` ${card.unit}`}`;
  }
  return `${value.toFixed(card.decimals)}${card.unit}`;
}

export class TelemetryEngine {
  private readings = new Map<string, TelemetryReading>();
  private listeners = new Set<TelemetryListener>();
  private intervalId: number | null = null;
  private tickIndex = 0;
  private inFlight = false;

  constructor(private readonly cards: readonly TelemetryCardConfig[] = CONFIG.cards) {
    const now = Date.now();
    for (const c of this.cards) {
      const formatted = formatCardValue(c, c.baseValue);
      const history: number[] = [];
      for (let i = 0; i < HISTORY_LENGTH; i++) {
        const wave = c.variance > 0 ? Math.sin(i * 0.5) * c.variance * 0.45 : 0;
        history.push(Math.min(c.maxRange, Math.max(c.minRange, c.baseValue + wave)));
      }
      this.readings.set(c.id, {
        id: c.id,
        value: c.baseValue,
        formattedValue: formatted,
        displayText: `${c.eyebrow}|${formatted}|${c.statusText}`,
        progress: (c.baseValue - c.minRange) / Math.max(1e-5, c.maxRange - c.minRange),
        history,
        stale: false,
        lastUpdatedAt: now,
      });
    }
  }

  getReadings(): Map<string, TelemetryReading> {
    return this.readings;
  }

  subscribe(listener: TelemetryListener): () => void {
    this.listeners.add(listener);
    listener(this.readings);
    return () => {
      this.listeners.delete(listener);
    };
  }

  start(): void {
    if (this.intervalId !== null) return;
    const intervalMs = Math.max(1000, Math.round(1000 / CONFIG.telemetryUpdateHz));
    this.intervalId = window.setInterval(() => {
      void this.poll();
    }, intervalMs);
  }

  stop(): void {
    if (this.intervalId !== null) {
      window.clearInterval(this.intervalId);
      this.intervalId = null;
    }
  }

  private async poll(): Promise<void> {
    if (this.inFlight) return;
    this.inFlight = true;
    try {
      this.tickIndex += 1;
      const { values, stale } = await fetchTelemetry(this.cards, this.tickIndex);
      const now = Date.now();
      let changed = false;

      for (const c of this.cards) {
        const current = this.readings.get(c.id);
        if (!current) continue;

        const nextVal = typeof values[c.id] === 'number' ? values[c.id] : current.value;
        const nextFormatted = formatCardValue(c, nextVal);
        const nextHistory = current.history.slice(1);
        nextHistory.push(nextVal);
        const nextProgress = Math.min(
          1,
          Math.max(0, (nextVal - c.minRange) / Math.max(1e-5, c.maxRange - c.minRange)),
        );
        const nextDisplayKey = `${c.eyebrow}|${nextFormatted}|${stale ? 'Stale' : c.statusText}`;

        if (nextDisplayKey !== current.displayText || Math.abs(nextVal - current.value) > 0.01) {
          changed = true;
        }

        this.readings.set(c.id, {
          id: c.id,
          value: nextVal,
          formattedValue: nextFormatted,
          displayText: nextDisplayKey,
          progress: nextProgress,
          history: nextHistory,
          stale,
          lastUpdatedAt: stale ? current.lastUpdatedAt : now,
        });
      }

      if (changed) {
        for (const listener of this.listeners) {
          listener(this.readings);
        }
      }
    } finally {
      this.inFlight = false;
    }
  }

  dispose(): void {
    this.stop();
    this.listeners.clear();
  }
}

export interface AnalyticsEvent {
  name:
    | 'portal_view'
    | 'portal_launch'
    | 'permission_granted'
    | 'permission_denied'
    | 'portal_placed'
    | 'card_select'
    | 'relocate'
    | 'snapshot'
    | 'exit';
  meta?: Record<string, string | number | boolean>;
}

/** Lightweight structured analytics hook ready for wiring into GA4/PostHog/Segment. */
export function trackEvent(event: AnalyticsEvent): void {
  const detail = { ...event, timestamp: Date.now() };
  window.dispatchEvent(new CustomEvent('hologram-analytics', { detail }));
}
