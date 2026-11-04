import { recordClientEvent } from "@/shared/lib/telemetry";

import type { KeyValueStorage } from "./ports";

const MUTED_PREFIX = "loft.voice.muted.";
export const INPUT_DEVICE_KEY = "loft.voice.inputDevice";

/** Storage that may be missing or throw (private mode, blocked site data): reads fall back, writes are best effort. */
export type VoicePreferences = {
  muted(userId: string): Set<string>;
  setMuted(userId: string, ids: Iterable<string>): void;
  inputDevice(): string | null;
  setInputDevice(deviceId: string | null): void;
};

export const mutedKey = (userId: string) => `${MUTED_PREFIX}${userId}`;

export function createVoicePreferences(storage: KeyValueStorage | null): VoicePreferences {
  const read = (key: string): string | null => {
    try {
      return storage?.getItem(key) ?? null;
    } catch {
      recordClientEvent("voice_storage_failed", { op: "read" });
      return null;
    }
  };
  const write = (key: string, value: string | null) => {
    try {
      if (value === null) storage?.removeItem(key);
      else storage?.setItem(key, value);
    } catch {
      recordClientEvent("voice_storage_failed", { op: "write" });
    }
  };
  return {
    muted(userId) {
      const raw = read(mutedKey(userId));
      if (raw === null) return new Set();
      try {
        const parsed: unknown = JSON.parse(raw);
        return new Set(Array.isArray(parsed) ? parsed.filter((id): id is string => typeof id === "string") : []);
      } catch {
        return new Set();
      }
    },
    setMuted(userId, ids) {
      const list = [...ids].sort();
      write(mutedKey(userId), list.length === 0 ? null : JSON.stringify(list));
    },
    inputDevice: () => read(INPUT_DEVICE_KEY),
    setInputDevice: (deviceId) => write(INPUT_DEVICE_KEY, deviceId),
  };
}
