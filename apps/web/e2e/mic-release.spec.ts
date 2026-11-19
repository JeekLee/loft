import { expect, test } from "./hermetic-fixtures";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

test.use({ permissions: ["microphone"], launchOptions: { args: ["--use-fake-device-for-media-stream", "--use-fake-ui-for-media-stream"] } });
for (const viewport of [{ width: 412, height: 915 }, { width: 915, height: 412 }]) {
  test(`mic release and Bluetooth tip at ${viewport.width}x${viewport.height}`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await page.goto("/e2e/fixtures/mic-release.html");
    const mic = page.getByRole("button", { name: ko.voice.mic.label, exact: true });
    await mic.click();
    const tip = page.getByRole("status").filter({ hasText: ko.voice.mic.bluetoothTip });
    await expect(tip).toBeVisible();
    const box = (await tip.boundingBox())!;
    const micBox = (await mic.boundingBox())!;
    const sheetBox = (await page.locator("[data-sheet-state='collapsed'] [data-shell-panel]").boundingBox())!;
    expect(box.x).toBeGreaterThanOrEqual(0);
    expect(box.x + box.width).toBeLessThanOrEqual(viewport.width);
    expect(box.y).toBeGreaterThanOrEqual(0);
    // Clear the entire sheet bar (including its hit area), as well as the mic.
    expect(box.y + box.height + 12).toBeLessThanOrEqual(sheetBox.y);
    expect(box.y + box.height + 12).toBeLessThanOrEqual(micBox.y);
    const states = () => page.evaluate(() => (globalThis as unknown as { __micRelease: { states(): { id: string; readyState: string }[] } }).__micRelease.states());
    expect((await states())[0]!.readyState).toBe("live");
    const dismiss = page.getByRole("button", { name: ko.voice.mic.dismissTip });
    await dismiss.focus();
    await page.keyboard.press("Enter");
    await expect(tip).toBeHidden();
    await mic.click();
    await expect(mic).toHaveAttribute("aria-pressed", "false");
    expect((await states())[0]!.readyState).toBe("ended");
    await mic.click();
    await expect(mic).toHaveAttribute("aria-pressed", "true");
    const captures = await states();
    expect(captures[1]!.readyState).toBe("live");
    expect(captures[1]!.id).not.toBe(captures[0]!.id);
    await expect(tip).toBeHidden();
    await page.reload();
    await mic.click();
    await expect(mic).toHaveAttribute("aria-pressed", "true");
    await expect(tip).toBeHidden();
  });
}
