import { expect, test } from "@playwright/test";

// Live scenario: needs the real server (`pnpm dev:infra` + `pnpm dev`) answering on /ws.
// Skipped unless LOFT_E2E_LIVE=1 so the default e2e run (and CI) stays hermetic.
test.skip(process.env.LOFT_E2E_LIVE !== "1", "live server scenario; set LOFT_E2E_LIVE=1");

test("connection indicator shows connected with a clock offset", async ({ page }) => {
  await page.goto("/");

  const indicator = page.getByTestId("connection-indicator");
  await expect(indicator).toHaveAttribute("data-status", "open", { timeout: 15_000 });
  // The offset reads e.g. "시계 오프셋 -3ms" once the first clock samples are in.
  await expect(indicator).toContainText(/-?\d+ms/, { timeout: 15_000 });
});
