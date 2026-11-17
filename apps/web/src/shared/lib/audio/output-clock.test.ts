import { describe, expect, it, vi } from "vitest";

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
    const getOutputTimestamp = vi.fn(() => ({ contextTime: 9.97, performanceTime: 2000 }));
    const clock = outputClock({ getOutputTimestamp, currentTime: 10 }, () => 2001, true);
    expect(clock.getOutputTimestamp()).toEqual({ contextTime: 9.97, performanceTime: 2000 });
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
