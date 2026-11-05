import { expect, type Page, test } from "@playwright/test";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
export const panelText = (action: "open" | "close" | "label") => test.info().config.metadata.uiV2 ? ({ open: ko.shell.panelOpen, close: ko.shell.panelClose, label: ko.shell.panelRegion })[action] : ko.world.panel[action];
export const floorText = (number: number) => test.info().config.metadata.uiV2 ? ko.shell.floorLocation.replace("{{floor}}", String(number)) : ko.world.floor.replace("{{number}}", String(number));

/** Walk visible waypoints when safe camera framing puts a distant destination offscreen. */
export async function clickVisibleMap(page: Page, x: number, y: number) {
  const read = () => page.evaluate(([x, y]) => {
    const hook = (globalThis as unknown as { __LOFT_E2E__?: { mapToClient(x: number, y: number): { x: number; y: number } | null; mapView(): { camera: { viewport: { x: number; y: number; width: number; height: number } } | null; avatars: { x: number; y: number }[] } } }).__LOFT_E2E__;
    return hook ? { point: hook.mapToClient(x!, y!), view: hook.mapView() } : null;
  }, [x, y]);
  for (let step = 0; step < 24; step++) {
    const state = await read();
    expect(state?.point).toBeTruthy();
    const p = state!.point!, viewport = state!.view.camera!.viewport;
    // The canvas origin is zero on the world screen in v2; legacy callers use their original click helper.
    const inside = p.x >= viewport.x + 6 && p.x <= viewport.x + viewport.width - 6 && p.y >= viewport.y + 6 && p.y <= viewport.y + viewport.height - 6;
    if (inside) { await page.mouse.click(p.x, p.y); return; }
    const old = p;
    await page.mouse.click(Math.max(viewport.x + 12, Math.min(p.x, viewport.x + viewport.width - 12)), Math.max(viewport.y + 12, Math.min(p.y, viewport.y + viewport.height - 12)));
    await expect.poll(async () => { const now = (await read())?.point; return now ? Math.hypot(now.x - old.x, now.y - old.y) : 0; }).toBeGreaterThan(4);
  }
  throw new Error("Destination did not enter the safe camera viewport");
}
