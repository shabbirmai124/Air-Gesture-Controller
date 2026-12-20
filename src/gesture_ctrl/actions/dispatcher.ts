import type { GestureEvent } from '../core/types';
import type { LocalMusicPlayer } from '../targets/webAudioPlayer';
import type { KeyboardAdapter } from './keyboardAdapter';

export interface DispatchTargets {
  musicPlayer: LocalMusicPlayer;
  keyboardAdapter: KeyboardAdapter;
  onSyncMusic: () => void;
  onNextSlide: () => void;
  onPrevSlide: () => void;
  onGameJump: () => void;
  onGameBoost: () => void;
}

/**
 * Stage 5 Action Dispatcher: routes immutable GestureEvent objects to target adapters
 * and guarantees all held inputs are released cleanly on safety events.
 */
export class ActionDispatcher {
  private readonly targets: DispatchTargets;

  constructor(targets: DispatchTargets) {
    this.targets = targets;
  }

  dispatch(events: GestureEvent[], nowMs: number): void {
    if (events.length === 0) return;
    const { musicPlayer, keyboardAdapter } = this.targets;

    for (const evt of events) {
      switch (evt.action) {
        case 'play_pause':
          musicPlayer.togglePlay();
          this.targets.onSyncMusic();
          break;
        case 'volume_set':
          if (typeof evt.value === 'number') {
            musicPlayer.setVolume(evt.value);
            this.targets.onSyncMusic();
          }
          break;
        case 'next_track':
          musicPlayer.nextTrack();
          this.targets.onSyncMusic();
          break;
        case 'prev_track':
          musicPlayer.prevTrack();
          this.targets.onSyncMusic();
          break;
        case 'mute_toggle':
          musicPlayer.toggleMute();
          this.targets.onSyncMusic();
          break;
        case 'next_slide':
          this.targets.onNextSlide();
          break;
        case 'prev_slide':
          this.targets.onPrevSlide();
          break;
        case 'clutch_toggle':
          if (evt.label.includes('Sleeping')) {
            keyboardAdapter.releaseAll(nowMs);
          }
          musicPlayer.playCue(evt.label.includes('Active') ? 'wake' : 'sleep');
          break;
        case 'game_jump':
          this.targets.onGameJump();
          musicPlayer.playCue('click');
          break;
        case 'game_boost':
          this.targets.onGameBoost();
          musicPlayer.playCue('boost');
          break;
        case 'release_all':
          keyboardAdapter.releaseAll(nowMs);
          break;
        default:
          break;
      }
    }
  }

  releaseAllHeldInputs(nowMs: number): void {
    this.targets.keyboardAdapter.releaseAll(nowMs);
  }
}
