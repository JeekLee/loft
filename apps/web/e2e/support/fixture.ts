import { expect, type Locator, type Page } from "@playwright/test";

import { FIRST_BOOT_MS } from "./world";

/**
 * `page.goto(path)` for a dev fixture page (`e2e/fixtures/*.html`), then waits on the first-boot budget for
 * `<html data-loft-fixture-ready="1">` (set by `src/app/fixture-ready.tsx` after the fixture's first React commit),
 * or for `ready` to be visible when given. Later waits use the default budget.
 */
export async function gotoFixture(page: Page, path: string, { ready }: { ready?: Locator } = {}) {
  await page.goto(path);
  if (ready) await expect(ready).toBeVisible({ timeout: FIRST_BOOT_MS });
  else await expect(page.locator("html")).toHaveAttribute("data-loft-fixture-ready", "1", { timeout: FIRST_BOOT_MS });
}
