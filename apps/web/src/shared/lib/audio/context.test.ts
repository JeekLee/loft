// @vitest-environment jsdom
import { describe, expect, it, vi } from "vitest";

import { createSharedAudio, SHARED_SAMPLE_RATE } from "./context";

class FakeGain {
  gain = { value: 1 };
  connect = vi.fn((node: unknown) => node);
}
class FakeContext {
  state: AudioContextState = "suspended";
  destination = { kind: "destination" };
  constructor(public readonly options?: AudioContextOptions) {}
  createGain = vi.fn(() => new FakeGain());
  resume = vi.fn(async () => {
    this.state = "running";
  });
}

describe("createSharedAudio (ruling R13)", () => {
  it("creates one 48 kHz context lazily and reuses it", () => {
    const create = vi.fn((options?: AudioContextOptions) => new FakeContext(options) as unknown as AudioContext);
    const audio = createSharedAudio({ create, log: vi.fn() });
    expect(create).not.toHaveBeenCalled();
    const first = audio.context();
    expect(audio.context()).toBe(first);
    expect(create).toHaveBeenCalledTimes(1);
    expect(create).toHaveBeenCalledWith({ sampleRate: SHARED_SAMPLE_RATE });
    expect(SHARED_SAMPLE_RATE).toBe(48_000);
  });

  it("falls back to the default rate when 48 kHz throws, and logs once", () => {
    const log = vi.fn();
    const create = vi.fn((options?: AudioContextOptions) => {
      if (options?.sampleRate) throw new DOMException("unsupported", "NotSupportedError");
      return new FakeContext(options) as unknown as AudioContext;
    });
    const audio = createSharedAudio({ create, log });
    const ctx = audio.context() as unknown as FakeContext;
    expect(ctx.options).toBeUndefined();
    audio.context();
    expect(log).toHaveBeenCalledTimes(1);
    expect(log).toHaveBeenCalledWith("audio_context_rate_fallback", expect.objectContaining({ wanted: 48_000 }));
  });

  it("has one master gain connected to the destination", () => {
    const audio = createSharedAudio({ create: () => new FakeContext() as unknown as AudioContext, log: vi.fn() });
    const master = audio.master() as unknown as FakeGain;
    expect(audio.master()).toBe(master);
    const ctx = audio.context() as unknown as FakeContext;
    expect(master.connect).toHaveBeenCalledWith(ctx.destination);
  });

  it("isRunning is false while the browser keeps the context suspended; resume() starts it", async () => {
    const audio = createSharedAudio({ create: () => new FakeContext() as unknown as AudioContext, log: vi.fn() });
    expect(audio.isRunning()).toBe(true); // no context yet: nothing is blocked
    audio.context();
    expect(audio.isRunning()).toBe(false);
    await audio.resume();
    expect(audio.isRunning()).toBe(true);
  });
});

it("does not suspend or close the shared context when the page is hidden", async () => {
  const context = Object.assign(new FakeContext(), { suspend: vi.fn(), close: vi.fn() });
  const audio = createSharedAudio({ create: () => context as unknown as AudioContext });
  await audio.resume();
  Object.defineProperty(document, "visibilityState", { configurable: true, value: "hidden" });
  document.dispatchEvent(new Event("visibilitychange"));
  expect(context.suspend).not.toHaveBeenCalled();
  expect(context.close).not.toHaveBeenCalled();
  expect(audio.isRunning()).toBe(true);
  Reflect.deleteProperty(document, "visibilityState");
});
