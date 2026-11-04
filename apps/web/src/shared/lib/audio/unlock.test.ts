import { afterEach, describe, expect, it, vi } from "vitest";

import { audioUnlock, createAudioUnlock } from "./unlock";

afterEach(() => {
  audioUnlock.reset();
});

describe("audio unlock (one 소리 켜기 pill for voice and playback)", () => {
  it("is not blocked until a source reports it", () => {
    const unlock = createAudioUnlock();
    expect(unlock.store.getState().blocked).toBe(false);
  });

  it("is blocked while any source is blocked", () => {
    const unlock = createAudioUnlock();
    unlock.report("playback", () => {});
    unlock.report("hall", () => {});
    expect(unlock.store.getState().blocked).toBe(true);
    unlock.clear("playback");
    expect(unlock.store.getState().blocked).toBe(true);
    unlock.clear("hall");
    expect(unlock.store.getState().blocked).toBe(false);
  });

  it("unlock() runs every blocked source's resume synchronously (inside the click) and clears them", () => {
    const unlock = createAudioUnlock();
    const calls: string[] = [];
    unlock.report("playback", () => calls.push("playback"));
    unlock.report("other", () => calls.push("other"));
    unlock.unlock();
    expect(calls).toEqual(["playback", "other"]);
    expect(unlock.store.getState().blocked).toBe(false);
  });

  it("a throwing resume does not stop the others", () => {
    const unlock = createAudioUnlock();
    const other = vi.fn();
    unlock.report("a", () => {
      throw new Error("boom");
    });
    unlock.report("b", other);
    unlock.unlock();
    expect(other).toHaveBeenCalled();
  });

  it("a new report replaces the source's resume", () => {
    const unlock = createAudioUnlock();
    const first = vi.fn();
    const second = vi.fn();
    unlock.report("playback", first);
    unlock.report("playback", second);
    unlock.unlock();
    expect(first).not.toHaveBeenCalled();
    expect(second).toHaveBeenCalled();
  });
});
