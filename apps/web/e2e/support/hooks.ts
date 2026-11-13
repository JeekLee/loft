import type { Page } from "@playwright/test";

/** The subset of the dev-only `window.__LOFT_E2E__` hooks (WorldMap, telemetry) the support helpers read. */
export type Camera = { zoom: number; scrollX: number; scrollY: number; viewport: { x: number; y: number; width: number; height: number } };
export type Avatar = { userId: string; name: string; x: number; y: number; alpha: number; awayLabel: string | null };
export type MapView = { mapId: string | null; camera: Camera | null; avatars: Avatar[]; prompt: { text: string; x: number; y: number } | null };
export type WorldState = { status: string; selfUserId: string | null; seq: number; mapId: string | null };
export type ClientEvent = { name: string; at: number; data?: Record<string, unknown> };
export type LoftHooks = {
  mapView?(): MapView | null;
  mapToClient?(x: number, y: number): { x: number; y: number } | null;
  mapStats?(): unknown;
  mapStatus?(): "loading" | "ready" | "error";
  worldState?(): WorldState;
  events?: readonly ClientEvent[];
};

/** `mapView()` as drawn right now (null before the map widget mounted). */
export const mapView = (page: Page) => page.evaluate(() =>
  ((globalThis as { __LOFT_E2E__?: LoftHooks }).__LOFT_E2E__?.mapView?.() ?? null) as MapView | null);

/** The own avatar as drawn (`worldState().selfUserId` unless `self` is given). */
export const ownAvatar = (page: Page, self?: string) => page.evaluate(self => {
  const hooks = (globalThis as { __LOFT_E2E__?: LoftHooks }).__LOFT_E2E__;
  const id = self ?? hooks?.worldState?.().selfUserId;
  return hooks?.mapView?.()?.avatars.find(a => a.userId === id) ?? null;
}, self);
