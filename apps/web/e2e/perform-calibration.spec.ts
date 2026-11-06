import { expect, test } from "./hermetic-fixtures";
import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { answerPing } from "./pong";

// Dedicated feature-on config keeps the unfinished feature dark in the ordinary M5 e2e suite.
test("settings calibration records a real loopback graph and re-calibrates the device pair", async ({ page }, testInfo) => {
  test.skip(testInfo.config.metadata.performCalibration !== true, "Run with playwright.calibration.config.ts");
  await page.route("**/api/me", (route) => route.fulfill({ json: {
    id: "0190f5a2-7b3c-7def-8000-000000000001", email: "luna@example.com", role: "USER",
    nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatarManifest.default, onboarding: "COMPLETE",
  } }));
  await page.route("**/api/me/blocks", (route) => route.fulfill({ json: [] }));
  await page.route("**/api/me/studio", (route) => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.route("**/api/me/uploads", (route) => route.fulfill({ json: { items: [], usedBytes: 0, limitBytes: 209715200 } }));
  await page.routeWebSocket(/\/ws$/, (ws) => ws.onMessage((data) => void answerPing(ws, data)));
  await page.goto("/settings?tab=perform");
  const row = page.getByText(ko.performCalibration.row);
  await expect(row).toBeVisible();
  type HookWindow = { __loftCalibration?: { loopbackDelayMs: number | null }; localStorage: { getItem(key: string): string | null } };
  for (const delay of [37, 113]) {
    await page.evaluate((ms) => { (globalThis as unknown as HookWindow).__loftCalibration!.loopbackDelayMs = ms; }, delay);
    await page.getByRole("button", { name: ko.performCalibration.recalibrate }).click();
    const dialog = page.getByRole("dialog", { name: ko.performCalibration.title });
    await expect(dialog.getByText(ko.performCalibration.instruction)).toBeVisible();
    if (delay === 37) await page.screenshot({ path: testInfo.outputPath("calibration.png") });
    await dialog.getByRole("button", { name: ko.performCalibration.start, exact: true }).click();
    await expect(dialog.getByRole("status")).toContainText("ms", { timeout: 15_000 });
    const stored = await page.evaluate(() => JSON.parse((globalThis as unknown as HookWindow).localStorage.getItem("loft.perform.latency.v1:default|default") ?? "null") as { latencyMs: number; method: string } | null);
    expect(stored?.method).toBe("loopback");
    expect(Math.abs(stored!.latencyMs - delay)).toBeLessThanOrEqual(2);
    await dialog.getByRole("button", { name: ko.common.close }).click();
    await expect(row.locator("..")).toContainText(`${Math.round(stored!.latencyMs)}ms`);
  }
});
