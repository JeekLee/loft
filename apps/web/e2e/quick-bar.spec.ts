import { expect, test, type Page } from "./hermetic-fixtures";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

for (const scene of ["hall", "studio"]) for (const [width, height] of [[1920, 1080], [1366, 768], [412, 915]]) {
  test(`${scene} circular quick controls at ${width}`, async ({ page }) => {
    await page.setViewportSize({ width: width!, height: height! });
    await openQuickShell(page, scene);
    const bar = page.locator(".quick-bar");
    for (const panel of width! > 767 ? ["open", "closed"] : ["mini"]) {
      if (panel === "closed") await page.getByRole("button", { name: ko.shell.panelClose }).click();
      await page.evaluate(() => document.fonts.ready);
      await page.evaluate(() => new Promise<void>(resolve => requestAnimationFrame(() => requestAnimationFrame(() => resolve()))));
      if (process.env.LOFT_N4_EVIDENCE) {
        const name = `${scene}-${width}x${height}-${panel}-${process.env.LOFT_N4_PHASE ?? "after"}`;
        await page.screenshot({ path: `${process.env.LOFT_N4_EVIDENCE}/${name}.png` });
        await bar.screenshot({ path: `${process.env.LOFT_N4_EVIDENCE}/${name}-bar.png` });
      }
      if (process.env.LOFT_N4_CAPTURE_ONLY) continue;
      if (width! > 767) {
        const hints = await bar.locator("button[aria-keyshortcuts]").evaluateAll(buttons => buttons.map(button => {
          const hint = getComputedStyle(button, "::after");
          return { position: hint.position, top: hint.top, right: hint.right, content: hint.content };
        }));
        expect(hints).toHaveLength(scene === "studio" ? 3 : 2);
        for (const hint of hints) {
          expect(hint.position).toBe("absolute");
          expect(hint.top).toBe(hints[0]!.top);
          expect(hint.right).toBe(hints[0]!.right);
          expect(hint.content).not.toBe("none");
        }
      }
      const geometry = await bar.evaluate(root => {
        const box = (element: Element) => {
          const r = element.getBoundingClientRect();
          return { x: r.x, y: r.y, right: r.right, bottom: r.bottom, width: r.width, height: r.height };
        };
        const pill = box(root);
        const buttons = Array.from(root.querySelectorAll("button")).map(button => {
          const bounds = box(button);
          const label = button.querySelector('span:not([aria-hidden="true"])');
          const icon = button.querySelector("svg");
          const hit = document.elementFromPoint(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2);
          return {
            ...bounds, radius: parseFloat(getComputedStyle(button).borderRadius),
            label: label ? box(label) : null, icon: icon ? box(icon) : null,
            hit: button === hit || button.contains(hit),
            inside: bounds.x >= pill.x && bounds.right <= pill.right && bounds.y >= pill.y && bounds.bottom <= pill.bottom,
          };
        });
        return {
          pill, radius: parseFloat(getComputedStyle(root).borderRadius), buttons,
          emoji: Array.from(root.querySelectorAll('[role="toolbar"] [role="toolbar"] button')).map(box),
        };
      });
      expect(geometry.radius).toBeGreaterThanOrEqual(geometry.pill.height / 2);
      expect(geometry.pill.x).toBeGreaterThanOrEqual(0);
      expect(geometry.pill.right).toBeLessThanOrEqual(width!);
      expect(geometry.pill.bottom).toBeLessThanOrEqual(height!);
      const first = geometry.buttons[0]!;
      for (const button of geometry.buttons) {
        expect(button.inside).toBe(true);
        expect(button.hit).toBe(true);
        expect(button.width).toBe(first.width);
        expect(button.height).toBe(first.height);
        if (width! > 767) {
          expect(button.width).toBe(button.height);
          expect(button.radius).toBeGreaterThanOrEqual(button.width / 2);
        }
        if (button.label) {
          expect(Math.abs(button.label.bottom - geometry.buttons.find(item => item.label)!.label!.bottom)).toBeLessThanOrEqual(1);
          expect(button.label.x).toBeGreaterThanOrEqual(button.x);
          expect(button.label.right).toBeLessThanOrEqual(button.right);
        }
        if (button.icon) expect(Math.abs(button.icon.y - geometry.buttons.find(item => item.icon)!.icon!.y)).toBeLessThanOrEqual(1);
      }
      if (width! > 767) {
        expect(geometry.emoji).toHaveLength(6);
        expect(new Set(geometry.emoji.map(box => box.y)).size).toBe(1);
      }
      const talkback = bar.locator('button[aria-keyshortcuts="T"]');
      await expect(talkback).toHaveCount(scene === "studio" ? 1 : 0);
      if (scene === "studio") {
        const box = (await talkback.boundingBox())!;
        expect(box.x).toBe(Math.max(...geometry.buttons.map(button => button.x)));
      }
    }
  });
}

async function openQuickShell(page: Page, scene: string) {
  await page.route("**/api/me", route => route.fulfill({ status: 401 }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.route("**/api/me/uploads", route => route.fulfill({ json: { items: [], usedBytes: 0, limitBytes: 209715200 } }));
  await page.goto(`/e2e/fixtures/perform.html?shell=${scene}`);
  await expect(page.locator('.quick-bar button[aria-keyshortcuts="M"]')).toBeVisible({ timeout: 15000 });
  await expect.poll(() => page.evaluate(() => (globalThis as unknown as { __LOFT_E2E__?: { mapView?: () => { camera: unknown } } }).__LOFT_E2E__?.mapView?.().camera ?? null), { timeout: 15000 }).not.toBeNull();
}

for (const scene of ["hall", "studio"]) for (const [width, height] of [[1920, 1080], [1366, 768]]) {
  test(`${scene} desktop composer Send stays readable at ${width}`, async ({ page }) => {
    await page.setViewportSize({ width: width!, height: height! });
    await openQuickShell(page, scene);
    for (const method of ["click", "Enter"]) {
      if (method === "click") await page.getByRole("button", { name: ko.world.bubble.open, exact: true }).click();
      else await page.keyboard.press("Enter");
      const send = page.locator("[data-speech-composer]").getByRole("button", { name: ko.world.bubble.send, exact: true });
      await expect(send).toBeVisible();
      await expect.poll(() => send.evaluate(button => {
        const bounds = button.getBoundingClientRect();
        const hit = document.elementFromPoint(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2);
        return button === hit || button.contains(hit);
      })).toBe(true);
      const contrast = await send.evaluate(button => {
        const luminance = (color: string) => {
          const rgb = color.match(/[\d.]+/g)!.slice(0, 3).map(value => {
            const channel = Number(value) / 255;
            return channel <= 0.04045 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4;
          });
          return rgb[0]! * 0.2126 + rgb[1]! * 0.7152 + rgb[2]! * 0.0722;
        };
        const style = getComputedStyle(button);
        const foreground = luminance(style.color), background = luminance(style.backgroundColor);
        return (Math.max(foreground, background) + 0.05) / (Math.min(foreground, background) + 0.05);
      });
      expect(contrast).toBeGreaterThanOrEqual(4.5);
      const bounds = (await send.boundingBox())!;
      expect(bounds.x).toBeGreaterThanOrEqual(0);
      expect(bounds.y + bounds.height).toBeLessThanOrEqual(height!);
      expect(bounds.x + bounds.width).toBeLessThanOrEqual(width!);
      if (process.env.LOFT_N4_EVIDENCE) {
        await page.evaluate(() => document.fonts.ready);
        const name = `${scene}-${width}x${height}-composer-${method}-after`;
        await page.screenshot({ path: `${process.env.LOFT_N4_EVIDENCE}/${name}.png` });
        await page.locator(".quick-bar").screenshot({ path: `${process.env.LOFT_N4_EVIDENCE}/${name}-bar.png` });
      }
      await page.keyboard.press("Escape");
      await expect(send).toHaveCount(0);
    }
  });
}

test("studio desktop focus follows bag, speech, talkback visual order", async ({ page }) => {
  await page.setViewportSize({ width: 1366, height: 768 });
  await openQuickShell(page, "studio");
  const bar = page.locator(".quick-bar");
  const bag = bar.locator('button[aria-keyshortcuts="I"]');
  const speech = bar.getByRole("button", { name: ko.world.bubble.open, exact: true });
  const talkback = bar.locator('button[aria-keyshortcuts="T"]');
  expect(await speech.evaluate(element => !!(element.compareDocumentPosition(document.querySelector('.quick-bar button[aria-keyshortcuts="T"]')!) & Node.DOCUMENT_POSITION_FOLLOWING))).toBe(true);
  await bag.focus();
  await page.keyboard.press("Tab");
  await expect(speech).toBeFocused();
  await page.keyboard.press("Tab");
  await expect(talkback).toBeFocused();
  await page.keyboard.press("Shift+Tab");
  await expect(speech).toBeFocused();
});
