import { expect, test, type Page } from "./hermetic-fixtures";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

async function shell(page: Page) {
  await page.route("**/api/me", r => r.fulfill({ status: 401 }));
  await page.route("**/api/me/blocks", r => r.fulfill({ json: [] }));
  await page.route("**/api/me/studio", r => r.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.goto("/e2e/fixtures/perform.html?shell=hall");
  await expect.poll(() => page.evaluate(() => (window as unknown as { __LOFT_E2E__?: { mapView?(): { avatars: unknown[] } } }).__LOFT_E2E__?.mapView?.()?.avatars.length ?? 0), { timeout: 15000 }).toBeGreaterThan(0);
  await page.evaluate(() => document.fonts.ready);
  await page.emulateMedia({ reducedMotion: "reduce" });
}
async function capture(page: Page, name: string) {
  if (!process.env.LOFT_I5_EVIDENCE) return;
  await page.screenshot({ path: `${process.env.LOFT_I5_EVIDENCE}/${name}-world.png`, animations: "disabled" });
  await page.screenshot({ path: `${process.env.LOFT_I5_EVIDENCE}/${name}.png`, animations: "disabled", style: "canvas { visibility: hidden !important; }" });
}
async function insets(page: Page) {
  // CSS custom properties are a test seam for the zero-inset Linux emulator.
  await page.locator(".game-shell").evaluate(el => {
    const style = (el as HTMLElement).style;
    for (const [side, value] of Object.entries({ top: 59, bottom: 34, left: 20, right: 28 })) style.setProperty(`--phone-inset-${side}`, `${value}px`);
  });
}
async function keyboard(page: Page) {
  await page.getByRole("button", { name: ko.world.bubble.open, exact: true }).click();
  await page.getByRole("textbox", { name: ko.world.bubble.label }).fill("키보드 테스트");
  const canvas = page.locator("canvas");
  const frame = await canvas.evaluate(el => ({ width: el.getAttribute("width"), height: el.getAttribute("height"), bounds: el.getBoundingClientRect().toJSON() }));
  // Inject the browser capability itself; no production global test hook.
  await page.evaluate(() => {
    Object.defineProperties(window.visualViewport!, { height: { configurable: true, value: 470 }, offsetTop: { configurable: true, value: 45 } });
    for (let i = 0; i < 20; i++) {
      window.visualViewport!.dispatchEvent(new Event("resize"));
      window.visualViewport!.dispatchEvent(new Event("scroll"));
    }
  });
  await page.evaluate(() => new Promise<void>(resolve => requestAnimationFrame(() => requestAnimationFrame(() => resolve()))));
  await expect.poll(() => canvas.evaluate(el => ({ width: el.getAttribute("width"), height: el.getAttribute("height"), bounds: el.getBoundingClientRect().toJSON() }))).toEqual(frame);
}

test.describe("desktop and Android shell", () => {
  test.skip(({ browserName }) => browserName === "webkit", "Chromium comparison only");
  test("retains the existing layout", async ({ page }, info) => {
    if (!info.project.name.includes("android")) await page.setViewportSize({ width: 1440, height: 900 });
    await shell(page);
    await capture(page, `${info.project.name}-collapsed`);
    await page.getByRole("button", { name: ko.world.bubble.open, exact: true }).click();
    await page.getByRole("textbox", { name: ko.world.bubble.label }).fill("테스트");
    await capture(page, `${info.project.name}-composer`);
  });
});

test.describe("iPhone layout", () => {
  test.skip(({ browserName }) => browserName !== "webkit", "WebKit layout verification");
  for (const width of [375, 390, 430]) test(`safe areas and keyboard at ${width}px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 844 });
    await shell(page); await insets(page);
    const root = page.locator(".game-shell");
    if (!process.env.LOFT_I5_BASELINE) {
      // Dynamic toolbar: dvh follows the available height and the quick bar stays visible.
      await page.setViewportSize({ width, height: 740 });
      await expect.poll(() => root.evaluate(el => el.clientHeight)).toBe(740);
      const bar = (await page.locator("[data-shell-controls]").boundingBox())!;
      expect(bar.y + bar.height).toBeLessThanOrEqual(740 - 34);
      await page.setViewportSize({ width, height: 844 });
    }
    await capture(page, `iphone-${width}-portrait`);
    await keyboard(page);
    await expect(page.getByRole("textbox", { name: ko.world.bubble.label })).toBeFocused();
    await capture(page, `iphone-${width}-keyboard`);
    if (process.env.LOFT_I5_BASELINE) return;
    await expect.poll(() => root.evaluate(el => getComputedStyle(el).getPropertyValue("--phone-keyboard"))).toBe("329px");
    const hud = (await page.locator("[data-shell-hud]").boundingBox())!;
    expect(hud.y).toBeGreaterThanOrEqual(59); expect(hud.x).toBeGreaterThanOrEqual(20);
    const bar = (await page.locator("[data-shell-controls]").boundingBox())!;
    expect(bar.y + bar.height).toBeLessThanOrEqual(515 - 34);
    const input = page.getByRole("textbox", { name: ko.world.bubble.label });
    expect(await input.evaluate(el => parseFloat(getComputedStyle(el).fontSize))).toBeGreaterThanOrEqual(16);
    expect(await page.evaluate(() => ({ x: scrollX, y: scrollY, width: document.documentElement.scrollWidth, height: document.documentElement.scrollHeight }))).toEqual({ x: 0, y: 0, width, height: 844 });
    expect(await root.evaluate(el => getComputedStyle(el).overscrollBehavior)).toBe("none");
    await input.press("Escape");
    await expect.poll(() => root.evaluate(el => getComputedStyle(el).getPropertyValue("--phone-keyboard"))).toBe("0px");
    await keyboard(page);
    await page.getByRole("button", { name: ko.world.bubble.send, exact: true }).click();
    await expect(input).toHaveCount(0);
    await expect.poll(() => page.evaluate(() => (window as unknown as { __performFixture: { chats: string[] } }).__performFixture.chats)).toEqual(["키보드 테스트"]);
    await expect.poll(() => root.evaluate(el => getComputedStyle(el).getPropertyValue("--phone-keyboard"))).toBe("0px");
    const mini = (await page.locator("[data-shell-panel]").boundingBox())!;
    expect(mini.x).toBeGreaterThanOrEqual(20); expect(mini.x + mini.width).toBeLessThanOrEqual(width - 28);
    const normalBar = (await page.locator("[data-shell-controls]").boundingBox())!;
    expect(normalBar.y + normalBar.height).toBeLessThanOrEqual(844 - 34);
    // Rotation includes asymmetric landscape safe areas and full sheet gutters.
    await page.setViewportSize({ width: 844, height: width });
    await expect(root).toHaveAttribute("data-phone", "landscape");
    await page.getByRole("button", { name: ko.shell.panelOpen }).click();
    await expect(root).toHaveAttribute("data-sheet-state", "full");
    expect(await page.locator("[data-shell-panel]").evaluate(el => {
      const css = getComputedStyle(el); return { left: parseFloat(css.paddingLeft), right: parseFloat(css.paddingRight), top: parseFloat(css.paddingTop) };
    })).toEqual({ left: 20, right: 28, top: 59 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(844);
  });
});
