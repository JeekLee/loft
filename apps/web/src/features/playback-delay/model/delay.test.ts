import { describe, expect, it } from "vitest";

import { DEFAULT_DELAY_MS, DELAY_MAX_MS, DELAY_MIN_MS, DELAY_STEP_MS, formatDelaySeconds, isValidDelay, snapDelay } from "./delay";

describe("listener delay D (plan: 0.4–1.5 s in 0.05 s steps, default 0.5 s)", () => {
  it("has the plan's range", () => {
    expect([DELAY_MIN_MS, DELAY_MAX_MS, DELAY_STEP_MS, DEFAULT_DELAY_MS]).toEqual([400, 1500, 50, 500]);
  });

  it("accepts the edges and steps only", () => {
    for (const ms of [400, 450, 500, 1000, 1450, 1500]) expect(isValidDelay(ms)).toBe(true);
    for (const ms of [350, 399, 425, 1501, 1550, Number.NaN, 500.5]) expect(isValidDelay(ms)).toBe(false);
  });

  it("snaps to the nearest step inside the range", () => {
    expect(snapDelay(424)).toBe(400);
    expect(snapDelay(426)).toBe(450);
    expect(snapDelay(100)).toBe(400);
    expect(snapDelay(9999)).toBe(1500);
  });

  it("shows seconds without trailing zeros", () => {
    expect(formatDelaySeconds(500)).toBe("0.5");
    expect(formatDelaySeconds(550)).toBe("0.55");
    expect(formatDelaySeconds(1000)).toBe("1");
    expect(formatDelaySeconds(1500)).toBe("1.5");
  });
});
