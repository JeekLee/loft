import { describe, expect, it } from "vitest";

import { createVoicePreferences, INPUT_DEVICE_KEY, mutedKey } from "./preferences";

function memoryStorage() {
  const data = new Map<string, string>();
  return {
    data,
    getItem: (key: string) => data.get(key) ?? null,
    setItem: (key: string, value: string) => void data.set(key, value),
    removeItem: (key: string) => void data.delete(key),
  };
}

const throwing = {
  getItem: () => {
    throw new Error("SecurityError");
  },
  setItem: () => {
    throw new Error("QuotaExceededError");
  },
  removeItem: () => {
    throw new Error("SecurityError");
  },
};

describe("voice preferences", () => {
  it("keeps personal mutes per user id", () => {
    const storage = memoryStorage();
    const prefs = createVoicePreferences(storage);
    prefs.setMuted("me", ["b", "a"]);
    expect(storage.data.get(mutedKey("me"))).toBe('["a","b"]');
    expect([...createVoicePreferences(storage).muted("me")].sort()).toEqual(["a", "b"]);
    expect(createVoicePreferences(storage).muted("someone-else").size).toBe(0);
  });

  it("removes the key when nobody is muted", () => {
    const storage = memoryStorage();
    const prefs = createVoicePreferences(storage);
    prefs.setMuted("me", ["a"]);
    prefs.setMuted("me", []);
    expect(storage.data.has(mutedKey("me"))).toBe(false);
  });

  it("ignores broken JSON and non-string entries", () => {
    const storage = memoryStorage();
    storage.data.set(mutedKey("me"), "{nope");
    expect(createVoicePreferences(storage).muted("me").size).toBe(0);
    storage.data.set(mutedKey("me"), '["a", 3, null]');
    expect([...createVoicePreferences(storage).muted("me")]).toEqual(["a"]);
  });

  it("remembers the input device", () => {
    const storage = memoryStorage();
    createVoicePreferences(storage).setInputDevice("mic-2");
    expect(storage.data.get(INPUT_DEVICE_KEY)).toBe("mic-2");
    expect(createVoicePreferences(storage).inputDevice()).toBe("mic-2");
    createVoicePreferences(storage).setInputDevice(null);
    expect(storage.data.has(INPUT_DEVICE_KEY)).toBe(false);
  });

  it("works without storage and when storage throws", () => {
    for (const storage of [null, throwing]) {
      const prefs = createVoicePreferences(storage);
      expect(() => prefs.setMuted("me", ["a"])).not.toThrow();
      expect(prefs.muted("me").size).toBe(0);
      expect(() => prefs.setInputDevice("x")).not.toThrow();
      expect(prefs.inputDevice()).toBeNull();
    }
  });
});
