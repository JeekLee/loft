import { afterEach, describe, expect, it, vi } from "vitest";

import { canReadOutputLatency, outputClock } from "./output-clock";

describe("canReadOutputLatency (KI-066)", () => {
  it("is false on Gecko, which exposes mozInnerScreenX", () => {
    expect(canReadOutputLatency({ mozInnerScreenX: 0 })).toBe(false);
  });
  it("is true elsewhere", () => {
    expect(canReadOutputLatency({})).toBe(true);
  });
});

describe("outputClock", () => {
  it("passes the engine's output timestamp through when the latency is safe to read", () => {
    const stamp = { contextTime: 9.97, performanceTime: 2000 };
    const getOutputTimestamp = vi.fn(function (this: unknown) { expect(this).toBe(context); return stamp; });
    const context = { getOutputTimestamp, currentTime: 10 };
    const clock = outputClock(context, () => 2001, true);
    expect(clock.getOutputTimestamp()).toBe(stamp);
    expect(getOutputTimestamp).toHaveBeenCalledOnce();
  });
  it("on Gecko stamps currentTime against performance.now() and never asks the engine", () => {
    const getOutputTimestamp = vi.fn(() => ({ contextTime: 0, performanceTime: 0 }));
    const context = { getOutputTimestamp, currentTime: 10 };
    let perf = 2000;
    const clock = outputClock(context, () => perf, false);
    expect(clock.getOutputTimestamp()).toEqual({ contextTime: 10, performanceTime: 2000 });
    context.currentTime = 10.5;
    perf = 2500;
    expect(clock.getOutputTimestamp()).toEqual({ contextTime: 10.5, performanceTime: 2500 });
    expect(getOutputTimestamp).not.toHaveBeenCalled();
  });
});

describe("outputClock default wiring (no readOutputLatency argument)", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    expect("mozInnerScreenX" in globalThis).toBe(false);
  });
  const context = (getOutputTimestamp: () => AudioTimestamp) => ({ getOutputTimestamp, currentTime: 10 });

  it("on a Gecko global never calls the native getOutputTimestamp", () => {
    vi.stubGlobal("mozInnerScreenX", 0);
    const native = vi.fn((): AudioTimestamp => { throw new Error("KI-066: native getOutputTimestamp read on Gecko"); });
    expect(outputClock(context(native), () => 2000).getOutputTimestamp()).toEqual({ contextTime: 10, performanceTime: 2000 });
    expect(native).not.toHaveBeenCalled();
  });
  it("on a non-Gecko global uses the native method even when the UA says Firefox", () => {
    vi.stubGlobal("navigator", { ...globalThis.navigator, userAgent: "Mozilla/5.0 (X11; Linux aarch64; rv:157.0) Gecko/20100101 Firefox/157.0" });
    const native = vi.fn((): AudioTimestamp => ({ contextTime: 9.97, performanceTime: 1999 }));
    expect(outputClock(context(native), () => 2000).getOutputTimestamp()).toEqual({ contextTime: 9.97, performanceTime: 1999 });
    expect(native).toHaveBeenCalledOnce();
  });
});
