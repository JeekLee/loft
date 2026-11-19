import type { Page } from "@playwright/test";

/** The subset of the dev-only `window.__LOFT_E2E__` hooks (WorldMap, telemetry) the support helpers read. */
export type Camera = { zoom: number; scrollX: number; scrollY: number; viewport: { x: number; y: number; width: number; height: number } };
/** Screen bounds in canvas pixels. */
export type Bounds = { x: number; y: number; width: number; height: number };
export type Avatar = {
  userId: string; name: string; x: number; y: number; alpha: number; awayLabel: string | null;
  /** Sprite frame name, e.g. `up-sit`. */
  frame: string;
  labelBounds: Bounds; bubbleBounds: Bounds | null; emoteBounds: Bounds | null;
};
export type DoorSlot = {
  slot: number; sprite: string; nameplate: string; photoKey: string | null; photoFilter: "nearest" | "linear" | null; photoRect: Bounds | null;
  depths: { image: number; plate: number | null; photo: number | null; fill: number | null };
};
/**
 * The part of the engine's `mapView()` (`src/widgets/world-map/ui/engine.ts`) the e2e specs read. One shared reader
 * (`mapView`), so specs do not redeclare their own copy of the shape.
 */
export type MapView = {
  mapId: string | null; camera: Camera | null; avatars: Avatar[];
  prompt: { text: string; x: number; y: number; bounds: Bounds } | null;
  slots: DoorSlot[];
  easels: { slot: number; x: number; y: number; depth: number }[];
  neons: { studioId: string; text: string; alpha: number; x: number; y: number; bounds: Bounds; color: string }[];
  doorIntro: { studioId: string; text: string; fullText: string; photoVersion: number; bounds: Bounds } | null;
};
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
