import { type Browser, type BrowserContext, expect, type Page } from "@playwright/test";

import { ApiSession } from "./live-client";
import { silentMp3 } from "./mp3";
import { clickDoor, mapView, newPage, onboardThroughScreens, pageApi } from "./world-page";

// Shared helpers of the live playback scenarios (M5 P10: playback.spec.ts, playback-hall.spec.ts). Every browser's
// playback engine exposes `window.__loftPlayback` (non-production builds only); a sample reads the player's own
// position and the wall clock in the same task, so two pages compare by the start instant each implies
// (wall − position), which is independent of when each page was sampled.

export const PUBLIC = "public-1";
export const PREFIX = "E2E P ";
export const SYNC_MS = 150;
export const DRIFT_MS = 200;
export const t = (template: string, values: Record<string, string | number>) =>
  Object.entries(values).reduce((text, [key, value]) => text.replaceAll(`{{${key}}}`, String(value)), template);
export const runId = () => Math.random().toString(36).slice(2, 6);

export type ItemDto = { id: string; title: string; durationMs: number };
export type PlaybackDto = {
  channelId: string;
  version: number;
  nowPlaying: { item: ItemDto; startedAtServerMs: number; delayMs: number } | null;
  upcoming: ItemDto[];
};
export type Upload = { id: string; title: string; durationMs: number };

/** Records every media element that plays (the mp3 player's `<audio>` is not in the DOM), for the drift scenario. */
export type Media = { paused: boolean; currentTime: number; play(): Promise<void> };
const CAPTURE_AUDIO = () => {
  const seen = new Set<Media>();
  const g = globalThis as unknown as { __e2eMedia: Set<Media>; HTMLMediaElement: { prototype: Media } };
  g.__e2eMedia = seen;
  const proto = g.HTMLMediaElement.prototype;
  const play = proto.play;
  proto.play = function (this: Media) {
    seen.add(this);
    return play.call(this);
  };
};

/**
 * Contexts a scenario opened: closed after each test (`closeOpened`), so its people leave the world before the next
 * spec (the `browser` fixture lives as long as the worker; a page left on floor 2 would be heard in voice.spec).
 */
const opened = new Set<BrowserContext>();
export const track = (page: Page) => {
  opened.add(page.context());
  return page;
};
export async function closeOpened() {
  for (const context of opened) await context.close();
  opened.clear();
}

export async function listener(browser: Browser, baseURL: string | undefined, name: string, label: string) {
  const page = track(await newPage(browser, baseURL));
  await page.addInitScript(CAPTURE_AUDIO);
  const id = await onboardThroughScreens(page, name, label);
  return { page, id };
}

type Sample = { pos: number | null; at: number; channel: string | null; item: string | null };
type DebugWindow = { __loftPlayback?: { positionMs(): number | null; channelId(): string | null; itemId(): string | null } };

export const sample = (page: Page): Promise<Sample> =>
  page.evaluate(() => {
    const hook = (globalThis as unknown as DebugWindow).__loftPlayback;
    return {
      pos: hook?.positionMs() ?? null,
      at: performance.timeOrigin + performance.now(),
      channel: hook?.channelId() ?? null,
      item: hook?.itemId() ?? null,
    };
  });

/** Waits until the page's player plays `itemId` (a position past 0). */
export async function playing(page: Page, itemId: string, timeout = 20_000) {
  await expect
    .poll(async () => {
      const s = await sample(page);
      return s.item === itemId && s.pos !== null && s.pos > 0;
    }, { message: `plays ${itemId}`, timeout })
    .toBe(true);
}

/** |position A − position B| at one instant: the difference of the start instants the two samples imply. */
export async function gap(a: Page, b: Page): Promise<number> {
  const [sa, sb] = await Promise.all([sample(a), sample(b)]);
  expect(sa.pos, "A plays").not.toBeNull();
  expect(sb.pos, "B plays").not.toBeNull();
  return Math.abs(sa.at - (sa.pos ?? 0) - (sb.at - (sb.pos ?? 0)));
}

/** Several samples 400 ms apart; the largest gap. */
export async function worstGap(a: Page, b: Page, samples = 6): Promise<number> {
  let worst = 0;
  for (let i = 0; i < samples; i++) {
    worst = Math.max(worst, await gap(a, b));
    await a.waitForTimeout(400);
  }
  return worst;
}

export const playbackOf = (session: ApiSession, studioId: string) => session.ok<PlaybackDto>("GET", `/api/studios/${studioId}/playback`);

/** The admin empties a public studio's queue (now playing included), so a rerun starts from the same state. */
export async function clearPublic(admin: ApiSession, studioId: string) {
  const state = await playbackOf(admin, studioId);
  for (const item of [...(state.nowPlaying ? [state.nowPlaying.item] : []), ...state.upcoming]) {
    const response = await admin.call("DELETE", `/api/studios/${studioId}/queue/${item.id}`);
    expect([204, 404], `DELETE ${item.id}`).toContain(response.status);
  }
}

export async function enterPublic(page: Page) {
  await clickDoor(page, { target: "public-studio:1" });
  await expect.poll(async () => (await mapView(page))?.mapId, { timeout: 15_000 }).toBe("studio");
}

export async function leaveStudio(page: Page, to: "hall-1f" | "floor-template" = "hall-1f") {
  await clickDoor(page, { target: "exit" });
  await expect.poll(async () => (await mapView(page))?.mapId, { timeout: 15_000 }).toBe(to);
}

/** The page's session uploads a generated mp3 through `POST /api/uploads` (Playwright's multipart). */
export async function uploadFrom(page: Page, title: string, seconds: number): Promise<Upload> {
  const xsrf = (await page.context().cookies()).find((c) => c.name === "XSRF-TOKEN")?.value ?? "";
  const response = await page.request.post("/api/uploads", {
    headers: { "X-XSRF-TOKEN": xsrf },
    multipart: { file: { name: `${title}.mp3`, mimeType: "audio/mpeg", buffer: silentMp3(seconds) }, title },
  });
  expect(response.status(), `upload ${title}`).toBe(201);
  return (await response.json()) as Upload;
}

export async function queueUpload(page: Page, studioId: string, uploadId: string): Promise<ItemDto> {
  const response = await pageApi(page, "POST", `/api/studios/${studioId}/queue`, { source: "UPLOAD", uploadId });
  return (await response.json()) as ItemDto;
}

type ClientEvent = { name: string; at: number; data?: Record<string, unknown> };

/** The page's recorded client events named `name` (`window.__LOFT_E2E__.events`, the last 200). */
export const clientEvents = (page: Page, name: string): Promise<ClientEvent[]> =>
  page.evaluate(
    (wanted) => ((globalThis as { __LOFT_E2E__?: { events?: readonly ClientEvent[] } }).__LOFT_E2E__?.events ?? []).filter((e) => e.name === wanted),
    name,
  );

/** PlaybackStates the page dropped as another channel's (`playback_state_out_of_scope`). */
export const outOfScope = async (page: Page) => (await clientEvents(page, "playback_state_out_of_scope")).length;

