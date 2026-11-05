import { worldLocation } from "./support/settings";
import { fromBinary, type ServerMessage, ServerMessageSchema } from "@loft/protocol";
import { type Browser, expect, type Page } from "@playwright/test";

import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };

import { devLogin, fetchViewer, uniqueEmail } from "./dev-login";

// Shared helpers of the live world scenarios (world.spec.ts, studio.spec.ts). Everything waits on what the page
// draws (`window.__LOFT_E2E__.mapView()`: the Phaser scene's avatars, bubbles, emotes, doors) or on the DOM; no
// fixed sleeps. What must NOT arrive is proven on the wire (every ServerMessage a page receives is decoded here)
// behind a FIFO barrier: the actor is single-threaded and each socket's outbound queue is FIFO, so once a page has
// received an event the actor produced later, anything the actor produced earlier for that page has already arrived.

export type MapView = {
  mapId: string | null;
  camera: { viewport: { x: number } } | null;
  prompt: { x: number; y: number; text: string } | null;
  avatars: { userId: string; name: string; x: number; y: number; bubble: string | null; emote: string | null }[];
  elevators: { x: number; y: number; width: number; height: number }[];
  doors: { target: string; slot: number | null; x: number; y: number; width: number; height: number }[];
  slots: { slot: number; sprite: string; nameplate: string }[];
};
type ClientEvent = { name: string; data?: Record<string, unknown> };
type E2E = {
  __LOFT_E2E__?: {
    mapView?: () => MapView | undefined;
    mapToClient?: (x: number, y: number) => { x: number; y: number } | null | undefined;
    events?: readonly ClientEvent[];
  };
};

export const TOLERANCE_PX = 4;
export const TILE = 32;

export const mapView = (page: Page): Promise<MapView | null> =>
  page.evaluate(() => (globalThis as E2E).__LOFT_E2E__?.mapView?.() ?? null);

/** Client events that mean the real server disagreed with this page (corrections, resyncs, error replies). */
const TROUBLE = [
  "world_position_corrected",
  "world_resync_requested",
  "world_error",
  "world_snapshot_invalid",
  "world_event_out_of_scope",
];

/**
 * The page's trouble events, as `name` or `name:code`. Error replies the scenario provoked on purpose (e.g. STU-002
 * from a locked door) are passed in `expectedErrors` and left out.
 */
export const troubleOf = (page: Page, expectedErrors: readonly string[] = []): Promise<string[]> =>
  page.evaluate(
    ([names, expected]) =>
      ((globalThis as E2E).__LOFT_E2E__?.events ?? [])
        .filter((e) => names.includes(e.name))
        .map((e) => (e.data?.code === undefined ? e.name : `${e.name}:${String(e.data.code)}`))
        .filter((e) => !expected.some((code) => e === `world_error:${code}`)),
    [TROUBLE, expectedErrors] as const,
  );

/** Every ServerMessage the page's `/ws` sockets receive, decoded, in arrival order (reconnects included). */
export function recordWire(page: Page): ServerMessage[] {
  const frames: ServerMessage[] = [];
  page.on("websocket", (socket) => {
    if (!new URL(socket.url()).pathname.endsWith("/ws")) return;
    socket.on("framereceived", ({ payload }) => {
      if (typeof payload === "string") return;
      frames.push(fromBinary(ServerMessageSchema, new Uint8Array(payload)));
    });
  });
  return frames;
}

export const bubblesOn = (frames: readonly ServerMessage[], text: string, from?: string) =>
  frames.filter((f) => f.body.case === "chatBubble" && f.body.value.text === text && (from === undefined || f.body.value.userId === from));

/** Takes the focus off any control, so Enter and the arrow keys reach the page (not a button). */
export const blurPage = (page: Page) =>
  page.evaluate(() => (globalThis as { document?: { activeElement?: { blur?: () => void } | null } }).document?.activeElement?.blur?.());

/** Opens the bubble input with Enter, says `text`, sends it with Enter. */
export async function say(page: Page, text: string) {
  await blurPage(page);
  await page.keyboard.press("Enter");
  const input = page.getByRole("textbox", { name: ko.world.bubble.label });
  await input.fill(text);
  await input.press("Enter");
}

export const avatarOf = async (page: Page, userId: string) => (await mapView(page))?.avatars.find((a) => a.userId === userId) ?? null;

/** Clicks the map at a map pixel (the camera follows the viewer, so the screen point is computed right before). */
export async function clickMap(page: Page, x: number, y: number) {
  const point = await page.evaluate(([px, py]) => (globalThis as E2E).__LOFT_E2E__?.mapToClient?.(px, py) ?? null, [x, y] as const);
  expect(point, "map is drawn").not.toBeNull();
  // The v2 panel floats over the canvas: use its disclosure before clicking covered map cells.
  const panel = page.locator("[data-shell-panel]:not([inert])");
  const box = await panel.count() ? await panel.boundingBox() : null;
  const covered = point && box && point.x >= box.x && point.x <= box.x + box.width && point.y >= box.y && point.y <= box.y + box.height;
  if (covered) await page.getByRole("button", { name: ko.world.panel.close }).click();
  await page.mouse.click(point?.x ?? 0, point?.y ?? 0);
  if (covered) await page.getByRole("button", { name: ko.world.panel.open }).click();
}

/** Clicks the middle of the first door whose target (or slot) matches: the viewer walks there and opens it. */
export async function clickDoor(page: Page, match: { target?: string; slot?: number }) {
  const find = async () =>
    (await mapView(page))?.doors.find(
      (d) => (match.target === undefined || d.target === match.target) && (match.slot === undefined || d.slot === match.slot),
    );
  // Right after a join or a floor change the map may not be drawn yet.
  await expect.poll(async () => (await find()) !== undefined, { message: `door ${JSON.stringify(match)}`, timeout: 15_000 }).toBe(true);
  const door = await find();
  await clickMap(page, (door?.x ?? 0) + (door?.width ?? 0) / 2, (door?.y ?? 0) + (door?.height ?? 0) / 2);
}

/** First login through the screens: nickname, then the avatar step, then the connected home. */
export async function onboardThroughScreens(page: Page, name: string, label = "world") {
  await devLogin(page, uniqueEmail(label));
  await page.goto("/");
  await expect(page).toHaveURL(/\/onboarding$/u);
  await page.getByRole("textbox", { name: ko.nickname.label }).fill(name);
  await page.getByRole("button", { name: ko.onboarding.submit }).click();
  await page.getByRole("button", { name: ko.onboarding.saved.next }).click();
  await expect(page.getByRole("heading", { level: 1, name: ko.onboarding.avatar.title })).toBeVisible();
  await page.getByRole("button", { name: ko.onboarding.avatar.submit }).click();
  await expect(page).toHaveURL(/\/$/u);
  await expect(page.getByTestId("connection-indicator")).toHaveAttribute("data-status", "open", { timeout: 15_000 });
  return (await fetchViewer(page)).id;
}

export async function newPage(browser: Browser, baseURL: string | undefined) {
  const context = await browser.newContext({ baseURL });
  return context.newPage();
}

export const peopleList = (page: Page) =>
  page.getByRole("complementary", { name: ko.world.panel.label }).getByRole("list", { name: ko.world.people.listLabel });

export const mapRegion = (page: Page) => page.getByRole("region", { name: ko.world.map.region });

/** Walks to the elevator (a click on it), opens it and rides to floor `number`; waits for that floor's map. */
export async function rideTo(page: Page, number: number, expectEmptySlots?: number) {
  const dialog = await openElevator(page);
  const button = dialog.getByRole("button", { name: ko.world.elevator.go.replace("{{number}}", String(number)) });
  if (expectEmptySlots !== undefined) {
    await expect(button.getByText(ko.world.elevator.emptySlot, { exact: true })).toHaveCount(expectEmptySlots);
  }
  await button.click();
  await expect(dialog).toHaveCount(0);
  await expect(worldLocation(page).getByText(`${number}층`)).toBeVisible();
  await expect.poll(async () => (await mapView(page))?.mapId).toBe(number === 1 ? "hall-1f" : "floor-template");
}

/** Clicks the elevator (the viewer walks there) and waits for its dialog. */
export async function openElevator(page: Page) {
  await expect.poll(async () => (await mapView(page))?.elevators.length ?? 0, { timeout: 15_000 }).toBeGreaterThan(0);
  const lift = (await mapView(page))?.elevators[0];
  await clickMap(page, (lift?.x ?? 0) + (lift?.width ?? 0) / 2, (lift?.y ?? 0) + (lift?.height ?? 0) / 2);
  const dialog = page.getByRole("dialog", { name: ko.world.elevator.title });
  await expect(dialog).toBeVisible({ timeout: 15_000 });
  return dialog;
}

/** The page's own session as JSON calls (the browser context's cookies; double-submit CSRF header). */
export async function pageApi(page: Page, method: "PUT" | "POST" | "DELETE", path: string, data?: unknown) {
  const xsrf = (await page.context().cookies()).find((c) => c.name === "XSRF-TOKEN")?.value ?? "";
  const response = await page.request.fetch(path, { method, data, headers: { "X-XSRF-TOKEN": xsrf } });
  expect(response.ok(), `${method} ${path} → ${response.status()}`).toBe(true);
  return response;
}
