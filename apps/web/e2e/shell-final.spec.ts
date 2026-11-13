import { expect, test, type Locator, type Page } from "./hermetic-fixtures";
import { gotoWorld } from "./support";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

async function shell(page: Page, scene = "studio") {
  await page.route("**/api/me", route => route.fulfill({ status: 401 }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/me/uploads", route => route.fulfill({ json: { items: [], usedBytes: 0, limitBytes: 209715200 } }));
  // Map, camera and own avatar on the shared first-boot budget (M21 F18).
  await gotoWorld(page, { url: `/e2e/fixtures/perform.html?shell=${scene}`, mapId: scene === "hall" ? "hall-1f" : "studio" });
  await expect(page.locator("canvas")).toBeVisible();
}
/**
 * Every control matched by `controls` (at least one): focusing it makes it the active element, and the topmost
 * element at its centre is the control (or inside it), within the viewport height. One in-page pass per retry
 * (M21 F17): per-control focus + `toBeFocused` + `evaluate` round trips (~2 s per button at 4 cores while the WebGL
 * canvas saturates the main thread) used up the test budget on the quick bar.
 */
async function reachable(controls: Locator) {
  await expect.poll(() => controls.evaluateAll(elements => elements.length === 0 ? ["no control matched"] : elements.flatMap((element, index) => {
    (element as HTMLElement).focus();
    const box = element.getBoundingClientRect();
    const doc = element.ownerDocument;
    const hit = doc.elementFromPoint(box.x + box.width / 2, box.y + box.height / 2);
    const problems = [
      ...doc.activeElement === element ? [] : ["not focused"],
      ...element === hit || element.contains(hit) ? [] : [hit ? `covered by <${hit.tagName.toLowerCase()} class="${hit.getAttribute("class") ?? ""}">` : "no element at its centre"],
      ...box.top >= 0 && box.bottom <= doc.documentElement.clientHeight ? [] : ["outside the viewport"],
    ];
    return problems.length ? [`#${index} ${element.getAttribute("aria-label") ?? element.textContent?.trim()}: ${problems.join(", ")}`] : [];
  })), { message: "controls focusable, hit-testable and inside the viewport" }).toEqual([]);
}
for (const width of [900, 1024]) {
  for (const kind of ["APPROVED", "REJECTED", "REVOKED", "RECOVERY"]) test(`notice action ${kind} stays reachable with open panel at ${width}`, async ({ page }) => {
    await page.setViewportSize({ width, height: 768 });
    let acknowledged = false;
    await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
    await page.route("**/api/me/notifications?*", route => route.fulfill({ json: { items: kind === "RECOVERY" || acknowledged ? [] : [{ id: "result", kind: `STUDIO_${kind}`, read: false, actor: null, friendRequest: null, studio: { name: "한밤의 음악 작업실", reason: kind === "APPROVED" ? null : "이름을 확인해 주세요", floor: 2, slot: 1 }, createdAt: "2026-11-05T00:00:00Z" }], unreadCount: acknowledged || kind === "RECOVERY" ? 0 : 1, nextBefore: null } }));
    await page.route("**/api/me/notifications/read", route => { acknowledged = true; return route.fulfill({ json: { unreadCount: 0 } }); });
    await shell(page);
    await expect(page.getByRole("button", { name: ko.shell.panelClose })).toBeVisible();
    if (kind === "RECOVERY") await page.evaluate(() => (globalThis as unknown as { __performFixture: { recover(): void } }).__performFixture.recover());
    const action = page.getByRole("button", { name: kind === "RECOVERY" ? ko.connection.replaced.useHere : ko.studio.notice.ack, exact: true });
    await reachable(action);
    const notice = (await page.locator("[data-centre-notices] [data-global-notice]").boundingBox())!;
    expect(Math.abs(notice.x + notice.width / 2 - width / 2)).toBeLessThan(2);
    expect(Math.abs(notice.y + notice.height / 2 - 768 / 2)).toBeLessThan(2);
    const camera = await page.evaluate(() => (globalThis as unknown as { __LOFT_E2E__: { mapView(): { camera: unknown } } }).__LOFT_E2E__.mapView().camera);
    const canvas = await page.locator("canvas").boundingBox();
    await action.click();
    await expect(action).toHaveCount(0);
    expect(await page.locator("canvas").boundingBox()).toEqual(canvas);
    expect(await page.evaluate(() => (globalThis as unknown as { __LOFT_E2E__: { mapView(): { camera: unknown } } }).__LOFT_E2E__.mapView().camera)).toEqual(camera);
  });
}
for (const [width, height] of [[1366,768], [390,844]]) test(`inventory upload controls are 44px at ${width}`, async ({ page }) => {
  await page.setViewportSize({ width: width!, height: height! });
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  await shell(page);
  await page.getByRole("button", { name: ko.inventory.title, exact: true }).click();
  await page.getByRole("button", { name: ko.library.add }).click();
  await page.getByRole("button", { name: /mp3 올리기/ }).click();
  const form = page.getByRole("form", { name: ko.upload.form.title });
  for (const control of await form.locator("button, input:not([hidden]):not([type=radio]), textarea, label:has(input[type=radio])").all()) {
    await control.scrollIntoViewIfNeeded();
    const box = (await control.boundingBox())!;
    expect(box.height).toBeGreaterThanOrEqual(44);
    expect(box.width).toBeGreaterThanOrEqual(44);
  }
  for (const file of await form.locator("input[type=file]:not([hidden])").all()) {
    const target = await file.evaluate(element => {
      const style = element.ownerDocument.defaultView!.getComputedStyle(element, "::file-selector-button");
      return { height: parseFloat(style.height), width: parseFloat(style.width) };
    });
    expect(target.height).toBeGreaterThanOrEqual(44);
    expect(target.width).toBeGreaterThanOrEqual(44);
  }
  const cancel = form.getByRole("button", { name: ko.upload.form.cancel });
  // `reachable` checks every match; the old strict-mode `locator.focus()` also required exactly one Cancel.
  await expect(cancel).toHaveCount(1);
  await reachable(cancel);
});
for (const [width, height] of [[800,600], [844,390]]) test(`short viewport preserves avatar/name and prompt at ${width}x${height}`, async ({ page }) => {
  await page.setViewportSize({ width: 1024, height: 768 });
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  await shell(page);
  await page.setViewportSize({ width: width!, height: height! });
  await expect(page.getByRole("button", { name: ko.shell.panelOpen })).toBeVisible();
  for (const [x,y] of [[176,176], [208,80]]) {
    await page.evaluate(([x,y]) => (globalThis as unknown as { __performFixture: { boundary(x: number,y: number): void } }).__performFixture.boundary(x!,y!), [x,y]);
    await expect.poll(() => page.evaluate(([x,y]) => {
      const hook = (globalThis as unknown as { __LOFT_E2E__: { mapToClient(x: number,y: number): { x: number;y: number }; mapView(): { camera: { zoom:number;viewport:{x:number;y:number;width:number;height:number} };avatars:{userId:string;labelBounds:{x:number;y:number;width:number;height:number}}[];prompt:{bounds:{x:number;y:number;width:number;height:number}}|null } } }).__LOFT_E2E__;
      const view = hook.mapView(), camera = view.camera;
      if (!camera) return false;
      const r = camera.viewport, p = hook.mapToClient(x!,y!);
      const label = view.avatars.find(a => a.userId === "me")?.labelBounds;
      const nameFits = !!label && label.x >= r.x && label.y >= r.y && label.x+label.width <= r.x+r.width && label.y+label.height <= r.y+r.height;
      const prompt = view.prompt?.bounds;
      const promptFits = x !== 208 || !!prompt && prompt.x >= r.x && prompt.y >= r.y && prompt.x+prompt.width <= r.x+r.width && prompt.y+prompt.height <= r.y+r.height;
      return nameFits && promptFits && r.height >= 160 && camera.zoom >= 2 && camera.zoom <= 4 && Number.isInteger(camera.zoom) && p.y - 38 * camera.zoom >= r.y && p.y <= r.y+r.height;
    }, [x,y])).toBe(true);
  }
  await page.getByRole("button", { name: ko.shell.panelOpen }).click();
  await expect(page.getByRole("button", { name: height! <= 500 ? ko.shell.panelClose : ko.shell.panelOpen })).toBeVisible();
});

for (const scene of ["hall", "perform"]) for (const width of [1024, 1366, 1920]) test(`full-width ${scene} map and reachable rounded quick bar at ${width}`, async ({ page }) => {
  await page.setViewportSize({ width, height: 1080 });
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  await shell(page, scene);
  const avatarX = scene === "hall" ? 400 : 208;
  for (const open of [true, false]) {
    if (!open) await page.getByRole("button", { name: ko.shell.panelClose }).click();
    await expect.poll(() => page.evaluate(() => {
      const view = (globalThis as unknown as { __LOFT_E2E__: { mapView(): { camera: { viewport: { x: number; width: number } } | null } } }).__LOFT_E2E__.mapView();
      return view?.camera ? view.camera.viewport.x + view.camera.viewport.width / 2 : 0;
    })).toBe(width / 2);
    const bar = page.locator(".quick-bar");
    if (width >= 1366 || !open) {
      const box = (await bar.boundingBox())!;
      expect(Math.abs(box.x + box.width / 2 - width / 2)).toBeLessThanOrEqual(1);
    }
    const buttons = bar.locator("button");
    expect(await buttons.count()).toBeGreaterThan(0);
    await reachable(buttons);
    // Read static geometry together: per-button protocol round trips used up the
    // test budget at large WebGL viewport sizes without finding an occlusion.
    const geometry = await buttons.evaluateAll(elements => {
      const panel = document.querySelector("[data-shell-panel]")!.getBoundingClientRect();
      return elements.map(element => {
        const box = element.getBoundingClientRect();
        return { width: box.width, height: box.height, left: box.left, right: box.right,
          panelLeft: panel.left, radius: getComputedStyle(element).borderRadius };
      });
    });
    for (const box of geometry) {
      expect(box.width).toBeGreaterThanOrEqual(44);
      expect(box.height).toBeGreaterThanOrEqual(44);
      expect(box.left).toBeGreaterThanOrEqual(0);
      expect(box.right).toBeLessThanOrEqual(width);
      if (open) expect(box.right).toBeLessThanOrEqual(box.panelLeft);
      expect(box.radius).not.toBe("0px");
    }
    await page.evaluate(x => (globalThis as unknown as { __performFixture: { boundary(x: number, y: number): void } }).__performFixture.boundary(x, 176), avatarX);
    if (open) await expect.poll(() => page.evaluate(x => {
      const hook = (globalThis as unknown as { __LOFT_E2E__: { mapToClient(x: number, y: number): { x: number }; mapView(): { camera: { zoom: number } } } }).__LOFT_E2E__;
      // A boundary snapshot can remount the map; wait for its new geometry hook.
      const point = hook.mapToClient?.(x, 176);
      const camera = hook.mapView?.()?.camera;
      return point && camera ? point.x + 16 * camera.zoom : Number.POSITIVE_INFINITY;
    }, avatarX)).toBeLessThanOrEqual((await page.locator("[data-shell-panel]").boundingBox())!.x);
  }
});

for (const width of [1920, 1366]) test(`mic hint and label never overlap at ${width}`, async ({ page }) => {
  await page.setViewportSize({ width, height: 1080 });
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  await shell(page, "hall");
  const mic = page.locator('.quick-bar button[aria-keyshortcuts="M"]');
  await expect(mic).toBeVisible();
  const label = await mic.locator(".sr-only").boundingBox();
  expect(label).not.toBeNull();
  // Chromium exposes the rendered ::after box through CDP, so the production markup stays unchanged.
  const cdp = await page.context().newCDPSession(page);
  try {
    const { root } = await cdp.send("DOM.getDocument");
    const { nodeId } = await cdp.send("DOM.querySelector", { nodeId: root.nodeId, selector: '.quick-bar button[aria-keyshortcuts="M"]' });
    const { node } = await cdp.send("DOM.describeNode", { nodeId });
    const hint = node.pseudoElements?.find(element => element.pseudoType === "after");
    expect(hint).toBeDefined();
    const { model } = await cdp.send("DOM.getBoxModel", { backendNodeId: hint!.backendNodeId });
    const xs = model.border.filter((_, index) => index % 2 === 0);
    const ys = model.border.filter((_, index) => index % 2 === 1);
    const hintBox = { left: Math.min(...xs), right: Math.max(...xs), top: Math.min(...ys), bottom: Math.max(...ys) };
    expect(label!.width).toBeGreaterThan(0);
    expect(label!.height).toBeGreaterThan(0);
    expect(hintBox.right - hintBox.left).toBeGreaterThan(0);
    expect(hintBox.bottom - hintBox.top).toBeGreaterThan(0);
    expect(hintBox.right <= label!.x || hintBox.left >= label!.x + label!.width ||
      hintBox.bottom <= label!.y || hintBox.top >= label!.y + label!.height).toBe(true);
  } finally {
    await cdp.detach();
  }
});
