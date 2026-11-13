import type { Page } from "@playwright/test";

/**
 * How far ahead of the page's fake "now" `pause()` stops time: it must outlast the time between reading that "now"
 * and Playwright applying `pauseAt` (the clock flows meanwhile). 250 ms, or 4× the measured round trip when slower.
 */
const PAUSE_LEAD_MS = 250;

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
      const sent = performance.now();
      const now = await page.evaluate(() => Date.now());
      // Whole ms: `pauseAt` takes an integer, and 4× a measured round trip is fractional.
      const pausedAt = now + Math.ceil(Math.max(PAUSE_LEAD_MS, 4 * (performance.now() - sent)));
      await page.clock.pauseAt(pausedAt);
      return pausedAt;
    },
    /** Advances paused time by `ms`, firing due timers. */
    runFor: (ms: number) => page.clock.runFor(ms),
  };
}
