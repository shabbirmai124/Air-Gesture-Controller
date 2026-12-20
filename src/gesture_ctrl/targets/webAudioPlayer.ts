export interface TrackInfo {
  id: string;
  title: string;
  artist: string;
  bpm: number;
  chords: number[][];
  accentHue: string;
}

export const DEMO_TRACKS: TrackInfo[] = [
  {
    id: 'midnight-drift',
    title: 'Midnight Drift',
    artist: 'Studio Loop · Ambient Synth',
    bpm: 92,
    chords: [
      [220.0, 261.63, 329.63, 392.0],
      [174.61, 220.0, 261.63, 329.63],
      [196.0, 246.94, 293.66, 392.0],
      [164.81, 196.0, 246.94, 329.63],
    ],
    accentHue: '#3B82F6',
  },
  {
    id: 'signal-pulse',
    title: 'Signal Pulse',
    artist: 'Studio Loop · Analog Arp',
    bpm: 108,
    chords: [
      [146.83, 220.0, 261.63, 329.63],
      [196.0, 246.94, 329.63, 392.0],
      [130.81, 196.0, 246.94, 293.66],
      [164.81, 220.0, 293.66, 349.23],
    ],
    accentHue: '#14B8A6',
  },
  {
    id: 'quiet-orbit',
    title: 'Quiet Orbit',
    artist: 'Studio Loop · Warm Keys',
    bpm: 78,
    chords: [
      [196.0, 246.94, 293.66, 369.99],
      [164.81, 196.0, 246.94, 293.66],
      [130.81, 164.81, 196.0, 246.94],
      [146.83, 185.0, 220.0, 293.66],
    ],
    accentHue: '#8B5CF6',
  },
];

/**
 * Local zero-dependency Web Audio synthesizer for Music Mode testing.
 * Responds in real time to Play/Pause, Volume, Mute, Track Skip, and Clutch audio cues.
 */
export class LocalMusicPlayer {
  private ctx: AudioContext | null = null;
  private masterGain: GainNode | null = null;
  private intervalId: number | null = null;
  private playing = false;
  private muted = false;
  private volume = 55;
  private trackIdx = 0;
  private chordStep = 0;

  private ensureContext(): AudioContext | null {
    if (typeof window === 'undefined') return null;
    if (!this.ctx) {
      const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
      if (!AudioCtx) return null;
      this.ctx = new AudioCtx();
      this.masterGain = this.ctx.createGain();
      this.masterGain.gain.value = this.muted ? 0 : (this.volume / 100) * 0.25;
      this.masterGain.connect(this.ctx.destination);
    }
    if (this.ctx.state === 'suspended') {
      void this.ctx.resume();
    }
    return this.ctx;
  }

  getState() {
    return {
      playing: this.playing,
      muted: this.muted,
      volume: this.volume,
      trackIndex: this.trackIdx,
      track: DEMO_TRACKS[this.trackIdx],
    };
  }

  playCue(kind: 'wake' | 'sleep' | 'click' | 'boost'): void {
    const ctx = this.ensureContext();
    if (!ctx || this.muted) return;
    const osc = ctx.createOscillator();
    const g = ctx.createGain();
    osc.type = 'sine';
    const now = ctx.currentTime;
    const startFreq = kind === 'wake' ? 520 : kind === 'sleep' ? 380 : kind === 'boost' ? 660 : 440;
    const endFreq = kind === 'wake' ? 740 : kind === 'sleep' ? 240 : kind === 'boost' ? 980 : 440;
    osc.frequency.setValueAtTime(startFreq, now);
    osc.frequency.exponentialRampToValueAtTime(endFreq, now + 0.11);
    g.gain.setValueAtTime(0.06, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.14);
    osc.connect(g);
    g.connect(ctx.destination);
    osc.start(now);
    osc.stop(now + 0.15);
  }

  setVolume(vol: number): void {
    this.volume = Math.min(100, Math.max(0, Math.round(vol)));
    if (this.masterGain && this.ctx) {
      const target = this.muted ? 0 : (this.volume / 100) * 0.25;
      this.masterGain.gain.setTargetAtTime(target, this.ctx.currentTime, 0.03);
    }
  }

  toggleMute(): boolean {
    this.muted = !this.muted;
    this.setVolume(this.volume);
    return this.muted;
  }

  togglePlay(): boolean {
    if (this.playing) {
      this.pause();
    } else {
      this.play();
    }
    return this.playing;
  }

  play(): void {
    const ctx = this.ensureContext();
    if (!ctx) return;
    this.playing = true;
    this.stopScheduler();
    this.triggerChord();
    const msPerBeat = (60 / DEMO_TRACKS[this.trackIdx].bpm) * 1000 * 2;
    this.intervalId = window.setInterval(() => this.triggerChord(), msPerBeat);
  }

  pause(): void {
    this.playing = false;
    this.stopScheduler();
  }

  nextTrack(): TrackInfo {
    this.trackIdx = (this.trackIdx + 1) % DEMO_TRACKS.length;
    this.chordStep = 0;
    if (this.playing) this.play();
    return DEMO_TRACKS[this.trackIdx];
  }

  prevTrack(): TrackInfo {
    this.trackIdx = (this.trackIdx - 1 + DEMO_TRACKS.length) % DEMO_TRACKS.length;
    this.chordStep = 0;
    if (this.playing) this.play();
    return DEMO_TRACKS[this.trackIdx];
  }

  private triggerChord(): void {
    if (!this.ctx || !this.masterGain || !this.playing) return;
    const track = DEMO_TRACKS[this.trackIdx];
    const chord = track.chords[this.chordStep % track.chords.length];
    this.chordStep += 1;
    const now = this.ctx.currentTime;
    const dur = (60 / track.bpm) * 1.9;

    chord.forEach((freq, i) => {
      if (!this.ctx || !this.masterGain) return;
      const osc = this.ctx.createOscillator();
      const env = this.ctx.createGain();
      osc.type = i === 0 ? 'triangle' : 'sine';
      osc.frequency.setValueAtTime(freq, now);
      env.gain.setValueAtTime(0.001, now);
      env.gain.linearRampToValueAtTime(0.18 / chord.length, now + 0.08);
      env.gain.exponentialRampToValueAtTime(0.001, now + dur);
      osc.connect(env);
      env.connect(this.masterGain);
      osc.start(now);
      osc.stop(now + dur + 0.05);
    });
  }

  private stopScheduler(): void {
    if (this.intervalId !== null) {
      window.clearInterval(this.intervalId);
      this.intervalId = null;
    }
  }

  dispose(): void {
    this.pause();
    if (this.ctx) {
      void this.ctx.close();
      this.ctx = null;
      this.masterGain = null;
    }
  }
}
