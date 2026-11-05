import { describe, expect, it } from "vitest";

import { chirp, detectLatency, summarize } from "./dsp";

const rate = 48_000;
function recording(delays: number[], missing: number[] = []) {
  let seed = 42;
  const samples = Float32Array.from({ length: rate * 5.6 }, () => {
    seed = (seed * 1664525 + 1013904223) >>> 0;
    return ((seed / 2 ** 32) * 2 - 1) * 0.032;
  });
  delays.forEach((delay, i) => {
    if (missing.includes(i)) return;
    const start = Math.round((i * 0.5 + delay / 1000) * rate);
    chirp(rate, i).forEach((v, j) => { samples[start + j] = samples[start + j]! + v; });
  });
  return samples;
}
describe("calibration matched filter", () => {
  it.each([0, 37, 113, 251, 537, 1137])("detects %d ms with -30 dB noise and two missing clicks", (delay) => {
    const result = detectLatency(recording(Array(8).fill(delay), [1, 5]), rate);
    expect(result).not.toBeNull();
    expect(Math.abs(result! - delay)).toBeLessThanOrEqual(1);
  });
  it("rejects noise alone and fewer than five detections", () => {
    expect(detectLatency(recording([], []), rate)).toBeNull();
    expect(detectLatency(recording(Array(8).fill(37), [0, 1, 2, 3]), rate)).toBeNull();
  });
  it("rejects IQR over 10ms and uses the median", () => {
    expect(detectLatency(recording([20, 30, 40, 50, 60, 70, 80, 90]), rate)).toBeNull();
    expect(summarize([35, 36, 37, 38, 39, 200])).toBe(37.5);
    expect(summarize([30, 30, 40, 40, 50, 50, 60, 60])).toBeNull();
  });
});
