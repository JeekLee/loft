import { test, type Page } from "@playwright/test";

/**
 * How far ahead of the page's fake "now" `pause()` stops time: it must outlast the time between reading that "now"
 * and Playwright applying `pauseAt` (the clock flows meanwhile). 250 ms, or 4× the measured round trip when slower.
 * A heavy frame can still delay `pauseAt` past it: the target is then recomputed (ruling T20, not a test retry;
 * nothing else re-runs), at most PAUSE_ATTEMPTS times, and a retarget is annotated. Each attempt doubles the BASE
 * lead (250, 500, 1000, 2000 ms) and the effective lead stays max(base, 4× the round trip measured on that attempt),
 * so while 4× rtt dominates the effective lead is not doubled. That is enough: a failed `pauseAt` has already paused
 * time, so the next target is ahead of a stopped clock.
 */
const PAUSE_LEAD_MS = 250;
const PAUSE_ATTEMPTS = 4;
const PAST = "Cannot fast-forward to the past";

/**
 * Installs Playwright's fake clock BEFORE navigation (throws on a page that already loaded something: the clock
 * starts at `at` and flows with real time, and Phaser/rAF advance it, so a later `pauseAt(at)` would be "in the
 * past"). Time keeps flowing (the app boots normally) until `pause()`, which stops it a short lead ahead of the
 * page's current fake time and returns that instant; `runFor(ms)` then moves time explicitly (toast lifetimes,
 * timers). While paused, `requestAnimationFrame` does not fire either — don't wait for rendering in that window.
 */
export async function freezeClock(page: Page, at: number | Date = Date.now()) {
  if (page.url() !== "about:blank") throw new Error(`freezeClock must run before navigation (page is at ${page.url()})`);
  await page.clock.install({ time: at });
  return {
    /** Stops time a lead ahead of the page's fake now (never in the past) and returns that instant (epoch ms). */
    async pause() {
      const tried: string[] = [];
      for (let attempt = 1, lead = PAUSE_LEAD_MS; ; attempt++, lead *= 2) {
        const sent = performance.now();
        const now = await page.evaluate(() => Date.now());
        const rtt = performance.now() - sent;
        // Whole ms: `pauseAt` takes an integer, and 4× a measured round trip is fractional.
        const pausedAt = now + Math.ceil(Math.max(lead, 4 * rtt));
        try {
          await page.clock.pauseAt(pausedAt);
        } catch (error) {
          if (!String(error).includes(PAST)) throw error;
          tried.push(`lead ${Math.ceil(Math.max(lead, 4 * rtt))} ms (rtt ${Math.round(rtt)} ms)`);
          if (attempt < PAUSE_ATTEMPTS) continue;
          throw new Error(`freezeClock.pause: time passed every target: ${tried.join(", ")}`, { cause: error });
        }
        if (attempt > 1) test.info().annotations.push({ type: "clock-pause-retarget", description: tried.join(", ") });
        return pausedAt;
      }
    },
    /** Advances paused time by `ms`, firing due timers. */
    runFor: (ms: number) => page.clock.runFor(ms),
  };
}

/**
 * Hands a boot-time `page.clock.setFixedTime(at)` clock over to paused, explicitly advanced time at the same instant
 * (then drive it with `page.clock.runFor`). Pause first: the fixed "now" is `at`, so `pauseAt(at)` is never in the
 * past; then unfix `Date.now` at `at`. An `install(at - 1000)` + `pauseAt(at)` lets the clock flow between the two
 * calls and throws "Cannot fast-forward to the past" once they are > 1 s apart (M21 A4, playback-panel:468 under
 * 4 cores). `at` must be the value given to `setFixedTime` (an integer epoch ms).
 */
export async function pauseFixedClock(page: Page, at: number) {
  await page.clock.pauseAt(at);
  await page.clock.setSystemTime(at);
}
