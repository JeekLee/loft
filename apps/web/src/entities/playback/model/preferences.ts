import { recordClientEvent } from "@/shared/lib/telemetry";

/** `localStorage`, or `null` where it is unavailable (private mode, blocked storage). */
export type KeyValueStorage = Pick<Storage, "getItem" | "setItem" | "removeItem">;

/** Plan default: the studio volume slider starts at 80 %. */
export const DEFAULT_STUDIO_VOLUME = 0.8;
/** Ruling R11: hall music starts at 30 %. */
export const DEFAULT_HALL_VOLUME = 0.3;

const KEYS = {
  volume: "loft.playback.volume",
  hallVolume: "loft.playback.hall.volume",
  hallMuted: "loft.playback.hall.muted",
} as const;

export type PlaybackPreferences = {
  volume(): number;
  setVolume(value: number): void;
  hallVolume(): number;
  setHallVolume(value: number): void;
  hallMuted(): boolean;
  setHallMuted(muted: boolean): void;
};

const clamp01 = (value: number) => Math.min(1, Math.max(0, value));

/** Volume and hall mute, this browser only (plan, ruling R11). Every storage access is guarded: failures fall back. */
export function createPlaybackPreferences(storage: KeyValueStorage | null): PlaybackPreferences {
  const read = (key: string): string | null => {
    try {
      return storage?.getItem(key) ?? null;
    } catch (error) {
      recordClientEvent("playback_preferences_failed", { op: "read", reason: String(error) });
      return null;
    }
  };
  const write = (key: string, value: string) => {
    try {
      storage?.setItem(key, value);
    } catch (error) {
      recordClientEvent("playback_preferences_failed", { op: "write", reason: String(error) });
    }
  };
  const readVolume = (key: string, fallback: number) => {
    const raw = read(key);
    const value = raw === null ? Number.NaN : Number(raw);
    return Number.isFinite(value) ? clamp01(value) : fallback;
  };
  return {
    volume: () => readVolume(KEYS.volume, DEFAULT_STUDIO_VOLUME),
    setVolume: (value) => write(KEYS.volume, String(clamp01(value))),
    hallVolume: () => readVolume(KEYS.hallVolume, DEFAULT_HALL_VOLUME),
    setHallVolume: (value) => write(KEYS.hallVolume, String(clamp01(value))),
    hallMuted: () => read(KEYS.hallMuted) === "true",
    setHallMuted: (muted) => write(KEYS.hallMuted, String(muted)),
  };
}
