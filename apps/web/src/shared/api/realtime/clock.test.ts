import { describe, expect, it } from "vitest";

import { type ClockSample, estimateClockOffset } from "./clock";

const sample = (clientSentAt: number, serverNow: number, clientReceivedAt: number): ClockSample => ({
  clientSentAt,
  serverNow,
  clientReceivedAt,
});

describe("estimateClockOffset", () => {
  it("uses the sample with the smallest RTT", () => {
    // RTT 100 and RTT 20 → the RTT 20 sample wins: 1100 - (200 + 10) = 890
    expect(estimateClockOffset([sample(0, 1000, 100), sample(200, 1100, 220)])).toBe(890);
  });

  it("discards samples with a negative RTT or an RTT over 5000ms (Review Focus 3)", () => {
    expect(estimateClockOffset([sample(0, 500, -5), sample(0, 900, 9000)])).toBeNull();
  });

  it("keeps samples whose RTT is exactly on the 0 and 5000 bounds", () => {
    expect(estimateClockOffset([sample(100, 400, 100)])).toBe(300);
    expect(estimateClockOffset([sample(0, 10_000, 5000)])).toBe(7500);
  });

  it("ignores invalid samples next to a valid one", () => {
    // the invalid ones have a smaller (negative) RTT but must not win
    expect(estimateClockOffset([sample(0, 500, -5), sample(0, 1000, 40), sample(0, 900, 9000)])).toBe(980);
  });

  it("returns null when there are no samples", () => {
    expect(estimateClockOffset([])).toBeNull();
  });
});
