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
  it("ignores 10ms, publishes 30ms and drift over 20ms, recalculates after becoming visible", () => {
    let offset = 0;
    let ctx = 10;
    let perf = 2000;
    const anchor = createSongAnchor({ context: { getOutputTimestamp: () => ({ contextTime: ctx, performanceTime: perf }) },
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
    ctx += 0.04; // output clock moved 40 ms while hidden: one visible stamp is outvoted by the mapping in force
    anchor.visibilityChanged(true);
    expect(moved).toHaveBeenCalledTimes(1);
    ctx += 0.1; perf += 100; // the second fresh stamp confirms the shift
    anchor.refresh();
    expect(moved).toHaveBeenCalledTimes(2);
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

// Firefox listener stamps recorded in the live perform run (M21 P2, runs/p2-trace-3.log, taskset 10-13): Firefox returns
// { contextTime: currentTime − outputLatency, performanceTime: performance.now() }, so when one graph iteration runs late
// contextTime lags the wall clock by that stall and catches up on the next iteration. [contextTime s, performanceTime ms]
const FIREFOX_STALL_42MS: [number, number][] = [[10.963604166666666, 13844.9375], [11.070270833333334, 13944.9375],
  [11.166270833333334, 14045.9375], [11.2729375, 14145.9375], [11.3689375, 14245.9375], [11.454270833333334, 14373.9375],
  [11.454270833333334, 14375.9375], [11.454270833333334, 14376.9375], [11.5929375, 14474.9375], [11.5929375, 14477.9375],
  [11.699604166666667, 14574.9375], [11.795604166666667, 14674.9375], [11.902270833333333, 14775.9375], [11.998270833333333, 14875.9375]];
const FIREFOX_STALL_26MS: [number, number][] = [[16.770541666666666, 19576.875], [16.877208333333332, 19676.875],
  [16.973208333333332, 19777.875], [17.079875, 19881.875], [17.175875, 19982.875], [17.250541666666667, 20083.875],
  [17.250541666666667, 20086.875], [17.378541666666667, 20185.875], [17.378541666666667, 20187.875], [17.485208333333333, 20291.875],
  [17.559875, 20364.875], [17.591875, 20395.875], [17.698541666666667, 20495.875], [17.794541666666667, 20595.875]];

/** Replays output stamps; the server clock maps performance time exactly (offset 0), so only the output clock varies. */
function replay(stamps: [number, number][]) {
  let i = 0;
  const anchor = createSongAnchor({
    context: { getOutputTimestamp: () => ({ contextTime: stamps[i]![0], performanceTime: stamps[i]![1] }) },
    now: () => 1_794_602_876_576.5 + stamps[i]![1], performanceNow: () => stamps[i]![1], clockOffset: () => 0,
    startedAtServerMs: 1_794_602_876_576.5 + 10_000, delayMs: 500 });
  const moved = vi.fn(); anchor.onMove(moved);
  const step = () => { i++; anchor.refresh(); };
  return { anchor, moved, step, seek: (to: number) => { i = to; }, remaining: () => stamps.length - 1 - i };
}

describe("SongAnchor output clock (ADR-0017 amendment M21 P2)", () => {
  it.each([["42 ms", FIREFOX_STALL_42MS], ["26 ms", FIREFOX_STALL_26MS]])(
    "does not follow a one-iteration %s output-clock stall and back (recorded Firefox stamps)", (_, stamps) => {
      const r = replay(stamps);
      while (r.remaining() > 0) r.step();
      expect(r.moved).not.toHaveBeenCalled();
    });

  it("re-anchors on a sustained output-clock shift at the next fresh stamp, once", () => {
    // 100 ms pump; from stamp 5 on the output clock is 30 ms later for good (device latency change, real drift).
    const stamps: [number, number][] = Array.from({ length: 12 }, (_, k) => [10 + k * 0.1 + (k >= 5 ? 0.03 : 0), 2000 + k * 100]);
    const r = replay(stamps);
    for (let k = 1; k <= 5; k++) r.step();
    expect(r.moved).not.toHaveBeenCalled();
    r.step();
    expect(r.moved).toHaveBeenCalledExactlyOnceWith(expect.closeTo(30, 6));
    while (r.remaining() > 0) r.step();
    expect(r.moved).toHaveBeenCalledOnce();
  });

  it("re-anchors on sustained gradual drift within one stamp of crossing 20 ms", () => {
    // Output clock drifts 3 ms per 100 ms stamp; the raw mapping crosses 20 ms at stamp 7.
    const stamps: [number, number][] = Array.from({ length: 10 }, (_, k) => [10 + k * 0.1 + k * 0.003, 2000 + k * 100]);
    const r = replay(stamps);
    for (let k = 1; k <= 7; k++) r.step();
    expect(r.moved).not.toHaveBeenCalled();
    r.step();
    expect(r.moved).toHaveBeenCalledExactlyOnceWith(expect.closeTo(21, 0));
  });

  it("does not count repeated reads of the same stale output stamp as confirmation", () => {
    const stamps: [number, number][] = [[10, 2000], [10.1, 2100], [10.16, 2240], [10.16, 2250], [10.16, 2260], [10.3, 2300], [10.4, 2400]];
    const r = replay(stamps);
    while (r.remaining() > 0) r.step();
    expect(r.moved).not.toHaveBeenCalled();
  });

  it("after the tab becomes visible, moves once on a sustained shift (second fresh stamp); stamps from before hiding do not vote", () => {
    const stamps: [number, number][] = [[10, 2000], [10.1, 2100], [10.2, 2200], [10.3, 2300],
      // hidden for a minute (no pump reads); the output clock is now 35 ms later for good
      [70.335, 62300], [70.435, 62400], [70.535, 62500], [70.635, 62600]];
    const r = replay(stamps);
    for (let k = 1; k <= 3; k++) r.step();
    r.seek(4);
    r.anchor.visibilityChanged(true);
    expect(r.moved).not.toHaveBeenCalled();
    r.step();
    expect(r.moved).toHaveBeenCalledExactlyOnceWith(expect.closeTo(35, 6));
    while (r.remaining() > 0) r.step();
    expect(r.moved).toHaveBeenCalledOnce();
  });

  it("does not re-anchor on tab return when the first visible stamp is stale (M21 final review I2)", () => {
    const stamps: [number, number][] = [[10, 2000], [10.1, 2100], [10.2, 2200], [10.3, 2300],
      // hidden for a minute; the first visible stamp comes from a late graph iteration (reads 42 ms early), then normal
      [70.258, 62300], [70.4, 62400], [70.5, 62500], [70.6, 62600]];
    const r = replay(stamps);
    for (let k = 1; k <= 3; k++) r.step();
    r.seek(4);
    r.anchor.visibilityChanged(true);
    while (r.remaining() > 0) r.step();
    expect(r.moved).not.toHaveBeenCalled();
  });

  it("still applies a clock-offset step at once: it is an estimate, not an output-clock reading", () => {
    let offset = 0;
    const anchor = createSongAnchor({ context: { getOutputTimestamp: () => ({ contextTime: 10, performanceTime: 2000 }) },
      now: () => 100_000, performanceNow: () => 2000, clockOffset: () => offset, startedAtServerMs: 101_000, delayMs: 0 });
    const moved = vi.fn(); anchor.onMove(moved);
    offset = -60; anchor.refresh();
    expect(moved).toHaveBeenCalledExactlyOnceWith(expect.closeTo(60));
  });
});
