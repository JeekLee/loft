import { expect, type Page } from "@playwright/test";

import { RAF_GRACE_MS, withDeadline } from "./deadline";
import type { LoftHooks } from "./hooks";

type Settle = { settled: boolean; frames: number; reason: string };

/**
 * Waits until the camera (zoom, scroll, viewport) moves less than 0.5 px for 3 consecutive animation frames.
 * Camera follow lerps (Y 0.2) after spawns, map changes and walks; `mapToClient` read mid-lerp misses its target.
 * The 0.5 px tolerance is deliberate: the lerp only converges asymptotically.
 */
export async function waitForCameraSettled(page: Page, timeout = 5_000) {
  const result = await withDeadline(page.evaluate(timeout => new Promise<Settle>(resolve => {
    const read = () => (globalThis as { __LOFT_E2E__?: LoftHooks }).__LOFT_E2E__?.mapView?.()?.camera ?? null;
    const end = performance.now() + timeout;
    let previous = read(), still = 0, frames = 0;
    const tick = () => {
      frames++;
      const now = read();
      const same = !!now && !!previous && now.zoom === previous.zoom
        && Math.abs(now.scrollX - previous.scrollX) < 0.5 && Math.abs(now.scrollY - previous.scrollY) < 0.5
        && JSON.stringify(now.viewport) === JSON.stringify(previous.viewport);
      still = same ? still + 1 : 0;
      previous = now;
      if (still >= 3) resolve({ settled: true, frames, reason: "" });
      else if (performance.now() > end) resolve({ settled: false, frames, reason: now ? "still moving" : "no camera (no map shown)" });
      else requestAnimationFrame(tick);
    };
    requestAnimationFrame(tick);
  }), timeout), timeout + RAF_GRACE_MS, () => ({ settled: false, frames: 0, reason: "no animation frame ran (page hidden or fake clock paused)" }));
  expect(result.settled, `camera settled within ${timeout} ms (${result.frames} frames): ${result.reason}`).toBe(true);
}
