import { expect, type Page } from "@playwright/test";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
export const panelText = (action: "open" | "close" | "label") => ({ open: ko.shell.panelOpen, close: ko.shell.panelClose, label: ko.shell.panelRegion })[action];
export const floorText = (number: number) => ko.shell.floorLocation.replace("{{floor}}", String(number));

/**
 * Optional waits around `clickVisibleMap`'s reads and waypoint clicks (hermetic `support/world.ts` `walkTo` passes
 * them: camera settled before each `mapToClient` read, and each waypoint leg walked to a stop). Without them the
 * behaviour is the original one (live suite, unmigrated specs).
 */
export type MapClickWaits = {
  beforeRead?: () => Promise<void>;
  /** Performs `click` (a waypoint at page point `to`) and waits for that leg's walk. */
  waypoint?: (click: () => Promise<void>, to: { x: number; y: number }) => Promise<void>;
};

/** Walk visible waypoints when safe camera framing puts a distant destination offscreen. */
export async function clickVisibleMap(page: Page, x: number, y: number, waits: MapClickWaits = {}) {
  const read = () => page.evaluate(([x, y]) => {
    const hook = (globalThis as unknown as { __LOFT_E2E__?: { mapToClient(x: number, y: number): { x: number; y: number } | null; mapView(): { camera: { viewport: { x: number; y: number; width: number; height: number } } | null; avatars: { x: number; y: number }[] } } }).__LOFT_E2E__;
    const panel = document.querySelector<HTMLElement>("[data-shell-panel]");
    const rect = panel && getComputedStyle(panel).visibility !== "hidden" ? panel.getBoundingClientRect() : null;
    return hook ? {
      point: hook.mapToClient(x!, y!), view: hook.mapView(),
      panel: rect && rect.width > 0 && rect.height > 0 ? { left: rect.left, right: rect.right, top: rect.top, bottom: rect.bottom } : null,
    } : null;
  }, [x, y]);
  for (let step = 0; step < 24; step++) {
    await waits.beforeRead?.();
    const state = await read();
    expect(state?.point).toBeTruthy();
    const p = state!.point!, viewport = state!.view.camera!.viewport;
    // M8 draws the full-width canvas behind the panel. Its camera viewport alone is not a hit-test region.
    const safe = { left: viewport.x, right: viewport.x + viewport.width, top: viewport.y, bottom: viewport.y + viewport.height };
    const panel = state!.panel;
    if (panel && panel.left < safe.right && panel.right > safe.left && panel.top < safe.bottom && panel.bottom > safe.top) {
      if (panel.left > safe.left + 24) safe.right = Math.min(safe.right, panel.left);
      else if (panel.top > safe.top + 24) safe.bottom = Math.min(safe.bottom, panel.top);
      else if (panel.right < safe.right - 24) safe.left = Math.max(safe.left, panel.right);
    }
    const inside = p.x >= safe.left + 6 && p.x <= safe.right - 6 && p.y >= safe.top + 6 && p.y <= safe.bottom - 6;
    if (inside) { await page.mouse.click(p.x, p.y); return; }
    const old = p;
    const to = { x: Math.max(safe.left + 12, Math.min(p.x, safe.right - 12)), y: Math.max(safe.top + 12, Math.min(p.y, safe.bottom - 12)) };
    const click = () => page.mouse.click(to.x, to.y);
    if (waits.waypoint) await waits.waypoint(click, to);
    else await click();
    await expect.poll(async () => { const now = (await read())?.point; return now ? Math.hypot(now.x - old.x, now.y - old.y) : 0; }).toBeGreaterThan(4);
  }
  throw new Error("Destination did not enter the safe camera viewport");
}
