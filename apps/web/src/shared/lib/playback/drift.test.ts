import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import {
  createDriftCorrector,
  DRIFT_CHECK_INTERVAL_MS,
  DRIFT_QUIET_AFTER_SEEK_MS,
  DRIFT_THRESHOLD_MS,
  REALIGN_THRESHOLD_MS,
} from "./drift";

/** A player whose position runs with the fake clock from `offset` ms ahead of the expected one. */
function setup(initialErrorMs: number) {
  let now = 0;
  let error = initialErrorMs;
  const expected = () => 60_000 + now;
  const seeks: number[] = [];
  const corrections: number[] = [];
  const corrector = createDriftCorrector({
    now: () => now,
    expectedMs: expected,
    actualMs: () => expected() + error,
    seek: (ms) => {
      seeks.push(ms);
      error = 0;
    },
    onCorrected: (errorMs) => corrections.push(errorMs),
  });
  const advance = (ms: number) => {
    now += ms;
    vi.advanceTimersByTime(ms);
  };
  return {
    corrector,
    seeks,
    corrections,
    advance,
    setError: (ms: number) => {
      error = ms;
    },
    expected,
  };
}

beforeEach(() => {
  vi.useFakeTimers();
});
afterEach(() => {
  vi.useRealTimers();
});

describe("DriftCorrector (ruling R7)", () => {
  it("uses the plan's values: 1 s check, 200 ms threshold, 3 s quiet after a seek", () => {
    expect(DRIFT_CHECK_INTERVAL_MS).toBe(1000);
    expect(DRIFT_THRESHOLD_MS).toBe(200);
    expect(DRIFT_QUIET_AFTER_SEEK_MS).toBe(3000);
  });

  it("seeks to the expected position when the player is 250 ms ahead", () => {
    const t = setup(250);
    t.corrector.start();
    t.advance(1000);
    expect(t.seeks).toEqual([61_000]);
    expect(t.corrections).toEqual([250]);
  });

  it("seeks when the player is 250 ms behind", () => {
    const t = setup(-250);
    t.corrector.start();
    t.advance(1000);
    expect(t.seeks).toEqual([61_000]);
  });

  it("leaves a 150 ms error alone", () => {
    const t = setup(150);
    t.corrector.start();
    t.advance(5000);
    expect(t.seeks).toEqual([]);
  });

  it("does not measure for 3 s after a seek (no buffering loop)", () => {
    const t = setup(250);
    t.corrector.start();
    t.advance(1000);
    expect(t.seeks).toHaveLength(1);
    t.setError(400);
    t.advance(2000);
    expect(t.seeks).toHaveLength(1);
    t.advance(1000);
    expect(t.seeks).toHaveLength(2);
  });

  it("an external seek (a new song, a reload) starts the quiet period too", () => {
    const t = setup(400);
    t.corrector.start();
    t.corrector.noteSeek();
    t.advance(2000);
    expect(t.seeks).toEqual([]);
    t.advance(1000);
    expect(t.seeks).toHaveLength(1);
  });

  it("checks immediately when the tab is visible again, even inside the quiet period", () => {
    const t = setup(250);
    t.corrector.start();
    t.corrector.noteSeek();
    t.setError(5000);
    t.corrector.checkNow();
    expect(t.seeks).toEqual([60_000]);
  });

  it("skips while there is nothing to compare (not playing, not started yet)", () => {
    const seek = vi.fn();
    const corrector = createDriftCorrector({ now: () => 0, expectedMs: () => null, actualMs: () => 10, seek });
    corrector.start();
    vi.advanceTimersByTime(3000);
    corrector.checkNow();
    expect(seek).not.toHaveBeenCalled();
  });

  it("stops checking after stop()", () => {
    const t = setup(250);
    t.corrector.start();
    t.corrector.stop();
    t.advance(5000);
    expect(t.seeks).toEqual([]);
  });

  it("start() twice keeps one timer", () => {
    const t = setup(250);
    t.corrector.start();
    t.corrector.start();
    t.advance(1000);
    expect(t.seeks).toHaveLength(1);
  });
});

describe("realign (ruling R38: the clock offset estimate moved)", () => {
  it("seeks above 50 ms at once, even inside the quiet period after a seek", () => {
    const t = setup(0);
    t.corrector.noteSeek();
    t.setError(-188);
    t.corrector.realign();
    expect(t.seeks).toEqual([t.expected()]);
    expect(t.corrections).toEqual([-188]);
  });

  it("leaves 50 ms or less alone", () => {
    const t = setup(REALIGN_THRESHOLD_MS);
    t.corrector.realign();
    t.setError(-REALIGN_THRESHOLD_MS);
    t.corrector.realign();
    expect(t.seeks).toEqual([]);
  });

  it("is finer than the periodic check (which keeps the 200 ms threshold)", () => {
    expect(REALIGN_THRESHOLD_MS).toBeLessThan(DRIFT_THRESHOLD_MS);
  });
});

