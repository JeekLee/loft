// @vitest-environment jsdom
import { afterEach, expect, it, vi } from "vitest";
import { createThrottledClock } from "./throttled-clock";

afterEach(() => { vi.restoreAllMocks(); vi.useRealTimers(); });
it("defers a subsecond hidden callback to the next 1 Hz boundary with a coherent observed clock", async () => {
  const clock = createThrottledClock(137); clock.hidden(true);
  const observations: number[][] = [];
  setTimeout(() => observations.push([Date.now(), performance.now(), clock.now()]), 100);
  await clock.advance(862); expect(observations).toEqual([]);
  await clock.advance(1); expect(observations).toEqual([[1000, 863, 1000]]);
  clock.dispose();
});
it("coalesces overdue intervals after a freeze, then restores precise visible delivery", async () => {
  const clock = createThrottledClock(137); clock.hidden(true);
  const times: number[] = []; const timer = setInterval(() => times.push(Date.now()), 173);
  clock.freeze(5000); await clock.advance(862); expect(times).toEqual([]);
  await clock.advance(1); expect(times).toEqual([6000]);
  await clock.advance(1000); expect(times).toEqual([6000, 7000]);
  clock.hidden(false); await clock.advance(172); expect(times).toHaveLength(2);
  await clock.advance(1); expect(times).toEqual([6000, 7000, 7173]);
  clearInterval(timer); clock.dispose();
});
