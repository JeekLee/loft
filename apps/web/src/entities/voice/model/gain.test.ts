import { describe, expect, it } from "vitest";

import { distanceGain } from "./gain";

/** Ruling R1 defaults: full gain up to 2 tiles (64 px), 0 at the leave radius 6 tiles (192 px). */
const radii = { fullGainRadiusPx: 64, leaveRadiusPx: 192 };

describe("distanceGain", () => {
  it.each([
    [0, 1],
    [32, 1],
    [64, 1],
    [128, 0.5],
    [160, 0.25],
    [192, 0],
    [250, 0],
  ])("at %i px is %f", (distance, gain) => {
    expect(distanceGain(distance, radii, false)).toBeCloseTo(gain, 6);
  });

  it("is 1 for the same room whatever the distance", () => {
    expect(distanceGain(1000, radii, true)).toBe(1);
  });

  it("is 0 without a known distance (no position on this floor)", () => {
    expect(distanceGain(null, radii, false)).toBe(0);
    expect(distanceGain(null, radii, true)).toBe(1);
  });

  it("is a step at the leave radius when full = leave (no division by zero)", () => {
    expect(distanceGain(100, { fullGainRadiusPx: 100, leaveRadiusPx: 100 }, false)).toBe(1);
    expect(distanceGain(101, { fullGainRadiusPx: 100, leaveRadiusPx: 100 }, false)).toBe(0);
  });
});
