import { expect, test, type Locator, type Page } from "@playwright/test";

import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };
import { clickVisibleMap } from "../shell";
import { waitForCameraSettled } from "./camera";
import { mapView, ownAvatar, type LoftHooks, type MapView } from "./hooks";

/**
 * The one cold-boot budget (M21 T8): navigation → lazy Phaser chunk, scene boot, map/font/texture/avatar assets →
 * first map drawn with the own avatar. Every later wait uses Playwright's default 5 s.
 * Measured 2026-11-13 (M21 H, `first-boot-ms` annotation = page `performance.now()` at readiness, N1 runs excluded):
 * - `taskset -c 0-3`, full suite, default workers (2): n=55, median 4.9 s, p95 6.7 s, max 9.4 s (two-page away.spec).
 * - `taskset -c 0-3`, scoped specs/6 viewports, 1 worker: n=105, median 3.6 s, p95 6.4 s, max 7.0 s.
 * - all cores, full suite, default workers: n=55, median 2.0 s, p95 2.2 s, max 2.3 s.
 * 15 s = 1.6× the worst throttled boot, 2.2× its p95; a slower boot is a regression worth a red run.
 */
export const FIRST_BOOT_MS = 15_000;

export type WorldReady = { mapId?: string; self?: string; settle?: boolean; timeout?: number };
type MapWait = Omit<WorldReady, "mapId"> & { /** First map after a navigation: annotate `first-boot-ms`. */ boot?: boolean };

/**
 * Waits for: `mapView().mapId === mapId` (any map when omitted) with a camera, and the own avatar
 * (`worldState().selfUserId`, or `self`) drawn. Fails at once with the client's reason when the map reports
 * `mapStatus() === "error"` (asset/engine fetch failed — e.g. N1 host network change), instead of timing out.
 */
export async function waitForMap(page: Page, mapId?: string, { self, settle = true, timeout = 5_000, boot = false }: MapWait = {}): Promise<MapView> {
  const handle = await page.waitForFunction(({ mapId, self }) => {
    const hooks = (globalThis as { __LOFT_E2E__?: LoftHooks }).__LOFT_E2E__;
    if (hooks?.mapStatus?.() === "error") return { error: true };
    const view = hooks?.mapView?.();
    if (!view?.camera || view.mapId === null || (mapId !== undefined && view.mapId !== mapId)) return false;
    const id = self ?? hooks?.worldState?.().selfUserId;
    return id && view.avatars.some(a => a.userId === id) ? { error: false } : false;
  }, { mapId, self }, { timeout, polling: 100 }).catch(async (error: unknown) => {
    const state = await page.evaluate(() => {
      const hooks = (globalThis as { __LOFT_E2E__?: LoftHooks }).__LOFT_E2E__;
      return { mapStatus: hooks?.mapStatus?.(), world: hooks?.worldState?.(), mapId: hooks?.mapView?.()?.mapId };
    }).catch(() => null);
    throw new Error(`map ${mapId ?? "(any)"} with own avatar not ready in ${timeout} ms; last ${JSON.stringify(state)}`, { cause: error });
  });
  if ((await handle.jsonValue() as { error: boolean }).error) {
    const failures = await page.evaluate(() => ((globalThis as { __LOFT_E2E__?: LoftHooks }).__LOFT_E2E__?.events ?? [])
      .filter(e => e.name === "world_map_load_failed" || e.name === "world_map_engine_load_failed"));
    throw new Error(`map load failed (mapStatus "error"): ${JSON.stringify(failures)}`);
  }
  // Navigation start → first map with own avatar, from the page's own clock (T8 budget evidence in every run).
  if (boot) test.info().annotations.push({ type: "first-boot-ms", description: String(Math.round(await page.evaluate(() => performance.now()))) });
  if (settle) await waitForCameraSettled(page);
  return (await mapView(page))!;
}

/** `page.goto(url)`, then `waitForMap` on the single first-boot budget (`FIRST_BOOT_MS`). */
export async function gotoWorld(page: Page, { url = "/", ...ready }: WorldReady & { url?: string } = {}) {
  await page.goto(url);
  return waitForMap(page, ready.mapId, { timeout: FIRST_BOOT_MS, boot: true, ...ready });
}

/** `page.reload()`, then `waitForMap` on the first-boot budget (a reload cold-boots the engine again). */
export async function reloadWorld(page: Page, ready: WorldReady = {}) {
  await page.reload();
  return waitForMap(page, ready.mapId, { timeout: FIRST_BOOT_MS, boot: true, ...ready });
}

/** Waits for the own avatar drawn, optionally within 1 px of `at` (e.g. a snapshot or correction position). */
export async function waitForOwnAvatar(page: Page, { self, at }: { self?: string; at?: { x: number; y: number } } = {}) {
  await expect.poll(async () => {
    const avatar = await ownAvatar(page, self);
    if (!avatar) return "missing";
    return !at || (Math.abs(avatar.x - at.x) <= 1 && Math.abs(avatar.y - at.y) <= 1) ? "ready" : `at ${avatar.x},${avatar.y}`;
  }, { message: `own avatar drawn${at ? ` at ${at.x},${at.y}` : ""}` }).toBe("ready");
  return (await ownAvatar(page, self))!;
}

/** Waits for the unified in-world prompt (`mapView().prompt.text`) to show `text`. */
export async function waitForPrompt(page: Page, text: string) {
  await expect.poll(async () => (await mapView(page))?.prompt?.text ?? null, { message: `prompt "${text}"` }).toBe(text);
}

/**
 * Clicks map pixel (x, y) through `clickVisibleMap` (camera settled first), then waits until the own avatar stands
 * still — within `tolerance` px of `arrive` when given, otherwise after it moved at all — for 3 animation frames.
 * Local budget (documented, M21): 2 s + 4 × Manhattan distance / 128 px/s (walk speed); ×4 covers A* detours and
 * the frame clamp (`locomotion.ts` MAX_FRAME_MS) at low fps. Never less than the default 5 s.
 */
export async function walkTo(page: Page, target: { x: number; y: number }, { arrive, tolerance = 2, self }: { arrive?: { x: number; y: number }; tolerance?: number; self?: string } = {}) {
  const start = await ownAvatar(page, self);
  expect(start, "own avatar drawn before walking").toBeTruthy();
  const goal = arrive ?? target;
  const timeout = Math.max(5_000, 2_000 + 4 * 1_000 * (Math.abs(goal.x - start!.x) + Math.abs(goal.y - start!.y)) / 128);
  await clickVisibleMap(page, target.x, target.y);
  const result = await page.evaluate(({ start, arrive, tolerance, self, timeout }) => new Promise<{ ok: boolean; at: { x: number; y: number } | null }>(resolve => {
    const hooks = (globalThis as { __LOFT_E2E__?: LoftHooks }).__LOFT_E2E__;
    const read = () => { const id = self ?? hooks?.worldState?.().selfUserId; return hooks?.mapView?.()?.avatars.find(a => a.userId === id) ?? null; };
    const end = performance.now() + timeout;
    let previous = read(), still = 0, moved = false;
    const tick = () => {
      const now = read();
      if (now && (now.x !== start.x || now.y !== start.y)) moved = true;
      still = now && previous && now.x === previous.x && now.y === previous.y ? still + 1 : 0;
      previous = now;
      const there = arrive ? !!now && Math.abs(now.x - arrive.x) <= tolerance && Math.abs(now.y - arrive.y) <= tolerance : moved;
      if (there && still >= 3) resolve({ ok: true, at: now });
      else if (performance.now() > end) resolve({ ok: false, at: now });
      else requestAnimationFrame(tick);
    };
    requestAnimationFrame(tick);
  }), { start: { x: start!.x, y: start!.y }, arrive: arrive ?? null, tolerance, self: self ?? null, timeout });
  expect(result.ok, `own avatar ${arrive ? `arrived at ${arrive.x},${arrive.y}` : "walked and stopped"} within ${timeout} ms (at ${JSON.stringify(result.at)})`).toBe(true);
  return result.at!;
}

/** Waits for the shell HUD: the viewer's display name and the connection status "연결됨" (socket open). */
export async function waitForHud(page: Page) {
  const hud = page.locator("[data-shell-hud]");
  await expect(hud.locator("[data-display-name]")).toBeVisible();
  await expect(hud.getByText(ko.connection.status.open, { exact: true })).toBeVisible();
  return hud;
}

/** Waits for an `<audio>`/`<video>` with `readyState >= HAVE_FUTURE_DATA` (3): it can play without stalling. */
export async function waitForAudioReady(media: Locator) {
  await expect.poll(() => media.evaluate(el => (el as HTMLMediaElement).readyState), { message: "media readyState >= HAVE_FUTURE_DATA" })
    .toBeGreaterThanOrEqual(3);
}
