import { expect, test, type Locator, type Page } from "@playwright/test";

import { FIRST_BOOT_MS } from "./world";

/**
 * `page.goto(path)` for a dev fixture page (`e2e/fixtures/*.html`), then waits on the first-boot budget for
 * `<html data-loft-fixture-ready="1">` (set by `src/app/fixture-ready.tsx` after the fixture's first React commit),
 * or for `ready` to be visible when given. Later waits use the default budget. Annotates `fixture-boot-ms`.
 * Same one budget as world boots (T8): fixture cold boots (module graph + MSW worker, no Phaser) measured
 * 2026-11-13 at `taskset -c 0-3`, 1 worker, all 7 fixture pages, N1 excluded: n=79, median 1.0 s, p95 1.2 s,
 * max 2.0 s — well inside FIRST_BOOT_MS; a second, smaller budget would add a number without removing a failure mode.
 */
export async function gotoFixture(page: Page, path: string, { ready }: { ready?: Locator } = {}) {
  await page.goto(path);
  if (ready) await expect(ready).toBeVisible({ timeout: FIRST_BOOT_MS });
  else await expect(page.locator("html")).toHaveAttribute("data-loft-fixture-ready", "1", { timeout: FIRST_BOOT_MS });
  test.info().annotations.push({ type: "fixture-boot-ms", description: String(Math.round(await page.evaluate(() => performance.now()))) });
}
