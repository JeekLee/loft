import type { Page } from "@playwright/test";

/**
 * Installs Playwright's fake clock paused at `at` (default: now), so real-timer UI (toasts, notices) stays until
 * the test moves time with `page.clock.runFor(ms)`. Call before `goto` when the page's own timers must be fake.
 */
export async function freezeClock(page: Page, at: number | Date = Date.now()) {
  await page.clock.install({ time: at });
  await page.clock.pauseAt(at);
  return page.clock;
}
