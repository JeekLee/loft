import { describe, expect, it, vi } from "vitest";

import { createSongAnchor } from "./song-anchor";

describe("SongAnchor", () => {
  it.each([0, 500])("maps server time through output timestamp with D=%i", (delayMs) => {
    const anchor = createSongAnchor({ context: { getOutputTimestamp: () => ({ contextTime: 10, performanceTime: 2000 }) },
      now: () => 100_000, performanceNow: () => 2000, clockOffset: () => 100,
      startedAtServerMs: 101_100, delayMs });
    expect(anchor.ctxTimeAt(0)).toBe(11 + delayMs / 1000);
    expect(anchor.songPosAt(anchor.ctxTimeAt(1234))).toBeCloseTo(1234);
  });
  it("ignores 10ms, publishes 30ms and drift over 20ms, recalculates when visible", () => {
    let offset = 0;
    let ctx = 10;
    const anchor = createSongAnchor({ context: { getOutputTimestamp: () => ({ contextTime: ctx, performanceTime: 2000 }) },
      now: () => 100_000, performanceNow: () => 2000, clockOffset: () => offset,
      startedAtServerMs: 101_000, delayMs: 0 });
    const moved = vi.fn();
    anchor.onMove(moved);
    offset = -10;
    anchor.refresh();
    expect(moved).not.toHaveBeenCalled();
    offset = -30;
    anchor.refresh();
    expect(moved).toHaveBeenLastCalledWith(expect.closeTo(30));
    ctx += 0.04;
    anchor.visibilityChanged(true);
    expect(moved).toHaveBeenLastCalledWith(expect.closeTo(40));
  });
});

it("keeps a scheduled click's captured mapping distinct from a later legitimate refresh", () => {
  let offset = 0;
  const anchor = createSongAnchor({ context: { getOutputTimestamp: () => ({ contextTime: 0, performanceTime: 2000 }) },
    now: () => 100_000, performanceNow: () => 2000, clockOffset: () => offset,
    startedAtServerMs: 100_700, delayMs: 0 });
  const scheduled = { songMs: 1500, zero: anchor.ctxTimeAt(0) };
  const renderedAt = scheduled.zero + scheduled.songMs / 1000;
  const moved = vi.fn(); anchor.onMove(moved);
  offset = 20.02043; anchor.refresh();
  expect(moved).toHaveBeenCalledExactlyOnceWith(expect.closeTo(-20.02043));
  expect((renderedAt - anchor.ctxTimeAt(1500)) * 1000).toBeCloseTo(20.02043);
  expect(renderedAt).toBe(scheduled.zero + scheduled.songMs / 1000);
});
