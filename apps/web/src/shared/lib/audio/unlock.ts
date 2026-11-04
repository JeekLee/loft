import { useStore } from "zustand";
import { createStore, type StoreApi } from "zustand/vanilla";

import { recordClientEvent } from "@/shared/lib/telemetry";

export type AudioUnlockState = {
  /** Some source (other than voice, which keeps its own `canPlaybackAudio`) waits for a user gesture. */
  blocked: boolean;
};

export type AudioUnlock = {
  store: StoreApi<AudioUnlockState>;
  /** `source` cannot play until a gesture; `resume` runs inside the 소리 켜기 click (replaces an earlier one). */
  report(source: string, resume: () => void): void;
  /** `source` plays (or stopped wanting to). */
  clear(source: string): void;
  /** The 소리 켜기 click: runs every blocked source's resume synchronously (inside the gesture), then clears them. */
  unlock(): void;
  /** Tests. */
  reset(): void;
};

/**
 * The small shared "autoplay blocked" state behind the one 소리 켜기 pill (plan: M3's pill, one only): playback
 * reports here, the pill shows while voice **or** any source here is blocked, and one click resumes them all.
 */
export function createAudioUnlock(): AudioUnlock {
  const store = createStore<AudioUnlockState>()(() => ({ blocked: false }));
  const resumers = new Map<string, () => void>();
  const sync = () => store.setState({ blocked: resumers.size > 0 });
  return {
    store,
    report(source, resume) {
      resumers.set(source, resume);
      sync();
    },
    clear(source) {
      if (resumers.delete(source)) sync();
    },
    unlock() {
      const pending = [...resumers.entries()];
      resumers.clear();
      for (const [source, resume] of pending) {
        try {
          resume();
        } catch (error) {
          recordClientEvent("audio_unlock_failed", { source, reason: String(error) });
        }
      }
      sync();
    },
    reset() {
      resumers.clear();
      sync();
    },
  };
}

/** The app's one audio-unlock state. */
export const audioUnlock: AudioUnlock = createAudioUnlock();

/** True while a non-voice source (playback) waits for 소리 켜기. */
export const useAudioBlocked = (): boolean => useStore(audioUnlock.store, (s) => s.blocked);
