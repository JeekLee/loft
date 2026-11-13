import { mockSoundCloud } from "./soundcloud";
import { panelText } from "./shell";
import {
  ClientMessageSchema,
  create,
  Facing,
  fromBinary,
  PlaybackSource,
  PlaybackStateSchema,
  type PlaybackState,
  type ServerMessage,
  ServerMessageSchema,
  StudioKind,
  toBinary,
} from "@loft/protocol";
import { expect, type Page, test } from "./hermetic-fixtures";

import { answerPing, gotoWorld, waitForMap } from "./support";

import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

// Hermetic (no server): M5 P8's studio panel at phone width (390×844), where the right
// panel is a drawer. /ws puts me straight into public studio 1 and pushes its PlaybackState; the SoundCloud IFrame API is
// a fake script (a real player needs the network) whose preview reports a 213 s video.
test.use({ viewport: { width: 390, height: 844 } });

const ME = "0190f5a2-7b3c-7def-8000-000000000001";
const studio = { studioId: "public-1", name: "공개 작업실 1", ownerUserId: "", locked: false, floorId: "1", slot: 1, kind: StudioKind.PUBLIC };
const person = (userId: string, displayName: string, x: number) => ({
  userId,
  displayName,
  tag: "1234",
  x,
  y: 144,
  facing: Facing.DOWN,
  appearance: avatarManifest.default,
});
const item = (itemId: string, title: string, addedByUserId: string, addedByName: string, over: object = {}) => ({
  itemId,
  source: PlaybackSource.UPLOAD,
  sourceRef: `up-${itemId}`,
  title,
  durationMs: 185_000,
  addedByUserId,
  addedByName,

  ...over,
});

test.beforeEach(async ({ page }) => {
  await page.route("**/api/me", (route) =>
    route.fulfill({
      json: {
        id: ME,
        email: "luna@example.com",
        role: "USER",
        nickname: { name: "루나", tag: "1234", display: "루나#1234" },
        avatar: avatarManifest.default,
        onboarding: "COMPLETE",
      },
    }),
  );
  await page.route("**/api/me/blocks", (route) => route.fulfill({ json: [] }));
  await page.route("**/api/me/studio", (route) => route.fulfill({ json: { studio: null, application: null } }));
  await page.route("**/api/voice/token", (route) =>
    route.fulfill({ status: 404, json: { code: "COM-404", message: "voice off", timestamp: "2026-11-05T00:00:00Z" } }),
  );
  await page.route("**/api/me/uploads", (route) => route.fulfill({ json: { items: [], usedBytes: 0, limitBytes: 209_715_200 } }));
  await page.route("**/api/playback/items/*/media", (route) =>
    route.fulfill({
      json: {
        audioUrl: "/missing.mp3",
        coverUrl: null,
        expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
      },
    }),
  );
  await mockSoundCloud(page);
});

/**
 * Readiness for the fixed-clock boundary tests: the SoundCloud adapter has the hidden widget for `track` playing
 * (READY → seek → play), not just its iframe mounted — the iframe exists before the fake API's READY, and a widget that
 * starts only after the clock hand-over begins at the wrong position (F21, x-t4: 1467 instead of 500).
 */
async function widgetPlaying(page: Page, track: string) {
  await expect.poll(() => page.evaluate(track => (globalThis as unknown as { __scWidgets?: {
    playing: boolean; frame: HTMLIFrameElement; url: string;
  }[] }).__scWidgets?.some(output => output.playing && output.frame.isConnected && /tracks\/(\d+)/u.exec(output.url)?.[1] === track) ?? false, track),
  { message: `SoundCloud widget for track ${track} playing` }).toBe(true);
}

/**
 * Hands the boot-time `setFixedTime(at)` clock over to paused, explicitly advanced time starting at the same instant.
 * Pause first (the fixed "now" is `at`, so `pauseAt(at)` is never in the past), then unfix `Date.now` at `at`. The old
 * `install(at - 1000)` + `pauseAt(at)` let the clock flow from `at - 1000` between the two calls and threw "Cannot
 * fast-forward to the past" when they were more than 1 s apart (x-t4 playback-panel:468 under 4 cores).
 */
async function pauseFixedClock(page: Page, at: number) {
  await page.clock.pauseAt(at);
  await page.clock.setSystemTime(at);
}

type PlaylistMetadata = Partial<Pick<PlaybackState, "nowPlaying" | "upcoming" | "playlistNext" | "playlistSize" | "playlistIndex">>;

/** /ws: puts me in public studio 1 and pushes its PlaybackState with `nowPlaying` (also on RequestPlayback). */
async function serveStudio(page: Page, nowPlaying: ReturnType<typeof item>, timeline = {
  startedAtServerMs: Date.now() - 30_000, delayMs: 500,
}, metadata: PlaylistMetadata = {}) {
  let push = () => {};
  const state = create(PlaybackStateSchema, {
    channelId: "studio:public-1",
    version: 5n,
    nowPlaying: {
      item: nowPlaying,
      startedAtServerMs: BigInt(timeline.startedAtServerMs),
      delayMs: timeline.delayMs,
    },
    upcoming: [item("a", "내 곡", ME, "루나"), item("b", "남의 곡", "other", "솔", { perform: true })],
    listenerDelayMs: 500,
    ...metadata,
  });
  await page.routeWebSocket(/\/ws$/, (ws) => {
    const send = (message: ServerMessage) => ws.send(Buffer.from(toBinary(ServerMessageSchema, message)));
    const sendState = () =>
      send(create(ServerMessageSchema, { scope: { worldId: "loft", studioId: "public-1" }, body: { case: "playbackState", value: state } }));
    push = sendState;
    ws.onMessage((data) => {
      if (typeof data === "string") return;
      const body = fromBinary(ClientMessageSchema, new Uint8Array(data)).body;
      if (body.case === "joinWorld") {
        send(
          create(ServerMessageSchema, {
            scope: { worldId: "loft", studioId: "public-1" },
            body: {
              case: "studioEntered",
              value: {
                studio,
                snapshot: {
                  seq: 1n,
                  selfUserId: ME,
                  floor: { floorId: "1", number: 1, mapId: "studio" },
                  presences: [person(ME, "루나", 208), person("other", "솔", 80)],
                  studio,
                },
              },
            },
          }),
        );
        sendState();
      } else if (body.case === "requestPlayback") {
        sendState();
      } else if (body.case === "ping") {
        // Match this fixture's browser clock, including page.clock's fixed-time boundary tests.
        send(create(ServerMessageSchema, { body: { case: "pong", value: {
          clientSentAtMs: body.value.clientSentAtMs, serverNowMs: body.value.clientSentAtMs,
        } } }));
      }
    });
  });
  return (np: typeof state.nowPlaying, update: PlaylistMetadata = {}) => {
    state.version += 1n;
    state.nowPlaying = np;
    state.upcoming = create(PlaybackStateSchema, { upcoming: [item("observed", "전환 확인", ME, "루나")] }).upcoming;
    Object.assign(state, update);
    push();
  };
}

for (const [duration, oldD, nextD] of [[2000, 400, 400], [2000, 1500, 1500], [2000, 1500, 400], [1000, 1500, 400]] as const) {
  for (const transition of ["next", "idle"]) {
    test(`natural SoundCloud ${transition}: ${duration} ms, D ${oldD}→${nextD}, preserves actual adapter output/container (R39)`, async ({ page }) => {
      const start = Date.now();
      await page.clock.setFixedTime(new Date(start));
      const startedAt = start - oldD;
      const push = await serveStudio(page, item("old", "끝까지 듣는 곡", ME, "루나", {
        source: PlaybackSource.SOUNDCLOUD, sourceRef: "101", durationMs: duration,
      }), { startedAtServerMs: startedAt, delayMs: oldD });
      await gotoWorld(page, { mapId: "studio" });
      const video = page.locator('iframe[src*="tracks%2F101"]');
      // Start the real SoundCloud adapter, then deliver the server's natural boundary while D remains audible.
      await expect(video).toHaveCount(1);
      await widgetPlaying(page, "101");
      await pauseFixedClock(page, start);
      const boundary = Math.max(100, duration - oldD);
      await page.clock.runFor(boundary);
      await expect(video).toHaveCount(1);
      const original = await video.elementHandle();
      push(transition === "idle" ? undefined : create(PlaybackStateSchema, { nowPlaying: {
        item: item("next", "다음 곡", ME, "루나", { source: PlaybackSource.SOUNDCLOUD, sourceRef: "102" }),
        startedAtServerMs: BigInt(startedAt + duration + 1500 + Math.max(0, oldD - nextD)), delayMs: nextD,
      } }).nowPlaying);
      await expect(page.getByText("전환 확인", { exact: true })).toHaveCount(1);
      const audible = () => page.evaluate(async () => {
        const widgets = (globalThis as unknown as { __scWidgets: {
          playing: boolean; frame: HTMLIFrameElement; url: string; getPosition(cb: (ms: number) => void): void;
        }[] }).__scWidgets.filter(output => output.playing && output.frame.isConnected);
        return Promise.all(widgets.map(async output => ({
          source: /tracks\/(\d+)/u.exec(output.url)?.[1],
          position: await new Promise<number>(resolve => output.getPosition(resolve)),
        })));
      });
      expect(await audible()).toEqual([{ source: "101", position: boundary }]);
      await page.clock.runFor(duration - boundary - 1);
      expect(await audible()).toEqual([{ source: "101", position: duration - 1 }]);
      expect(await original!.evaluate((element) => (element as unknown as { isConnected: boolean }).isConnected)).toBe(true);
      await page.clock.runFor(1);
      expect(await audible()).toEqual([]);
      // R23: idle releases output; the hidden engine host/iframe belongs to the channel.
      expect(await original!.evaluate((element) => (element as unknown as { isConnected: boolean }).isConnected)).toBe(true);
      if (transition === "next") {
        await page.clock.runFor(1500);
        expect(await audible()).toEqual([{ source: "102", position: 0 }]);
        expect(await page.evaluate(() => (globalThis as unknown as { __scWidgets: unknown[] }).__scWidgets.length)).toBe(1);
      }
    });
  }
}

test("the studio drawer: now playing, the queue with my rights, 곡 추가 with a measured SoundCloud preview, 사람", async ({ page }) => {
  await serveStudio(page, item("now", "밤의 노래", "other", "솔"));
  await gotoWorld(page, { mapId: "studio" });
  await page.getByRole("button", { name: panelText("open") }).click();
  const drawer = page.getByRole("dialog", { name: panelText("label") });

  // Now playing: an mp3 with its stage, someone else's song (no skip for me in a public studio), the progress.
  const nowPlaying = drawer.getByRole("region", { name: ko.playback.nowPlaying.region });
  await expect(nowPlaying.getByText("밤의 노래")).toBeVisible();
  await expect(nowPlaying.getByTestId("visualizer")).toBeVisible();
  await expect(nowPlaying.getByTestId("lp-art")).toBeVisible();
  await expect(nowPlaying.getByText(/^0:(29|3\d) \/ 3:05$/u)).toBeVisible();
  await expect(nowPlaying.getByRole("button", { name: /건너뛰기/u })).toHaveCount(0);
  const volume = nowPlaying.getByRole("slider", { name: ko.playback.nowPlaying.volume });
  await expect(volume).toHaveValue("80");

  // 큐 first: my item has 아래로 and 삭제 (touch-sized), the other person's has none but shows PERFORM.
  await expect(drawer.getByRole("tab", { name: new RegExp(ko.playback.queue.tab, "u") })).toHaveAttribute("aria-selected", "true");
  const queue = drawer.getByRole("list", { name: ko.playback.queue.listLabel });
  const mine = queue.getByRole("listitem").filter({ hasText: "내 곡" });
  const theirs = queue.getByRole("listitem").filter({ hasText: "남의 곡" });
  await expect(theirs.getByText(ko.playback.perform)).toBeVisible();
  await expect(theirs.getByRole("button")).toHaveCount(0);
  for (const button of await mine.getByRole("button").all()) {
    const box = (await button.boundingBox())!;
    expect(box.height).toBeGreaterThanOrEqual(44);
    expect(box.width).toBeGreaterThanOrEqual(44);
  }
  await expect(mine.getByRole("button")).toHaveCount(2);

  // 곡 추가: paste a link, the preview (≥ 200 px high) measures 3:33, 추가 sends it with durationMs.
  let posted: unknown = null;
  await page.route("**/api/studios/public-1/queue", async (route) => {
    posted = route.request().postDataJSON();
    await route.fulfill({ status: 201, json: { id: "new" } });
  });
  const add = drawer.getByRole("button", { name: ko.playback.queue.add });
  expect((await add.boundingBox())!.height).toBeGreaterThanOrEqual(44);
  await add.click();
  const dialog = page.getByRole("dialog", { name: ko.playback.add.title });
  await dialog.getByRole("tab", { name: ko.playback.add.linkTab }).click();
  await dialog.getByRole("textbox", { name: ko.playback.soundcloud.label }).fill("https://soundcloud.com/artist/dQw4w9WgXcQ");
  await expect(dialog.getByText("길이 3:33")).toBeVisible();
  await dialog.getByRole("button", { name: ko.playback.add.submit, exact: true }).click();
  await expect(dialog).toHaveCount(0);
  expect(posted).toEqual({ source: "SOUNDCLOUD", url: "https://soundcloud.com/artist/dQw4w9WgXcQ", durationMs: 213_000 });

  // 사람: the room's people.
  await drawer.getByRole("tab", { name: new RegExp(ko.world.people.tab, "u") }).click();
  await expect(drawer.getByRole("list", { name: ko.world.people.listLabelStudio })).toContainText("솔");

  // Nothing overflows the phone's width.
  expect(await page.evaluate(() => (globalThis as unknown as { document: { documentElement: { scrollWidth: number } } }).document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
});

test("a studio SoundCloud song stays mounted while the panel is collapsed", async ({ page }) => {
  await serveStudio(page, item("yt", "영상 곡", "other", "솔", { source: PlaybackSource.SOUNDCLOUD, sourceRef: "104", durationMs: 213_000 }));
  await gotoWorld(page, { mapId: "studio" });
  const toggle = page.getByRole("button", { name: panelText("open") });
  await expect(toggle).toHaveAttribute("aria-expanded", "false");
  // The collapsed panel hides the player while preserving its output and instance.
  const player = page.locator('iframe[src*="w.soundcloud.com"]');
  await expect(player).toHaveCount(1);
  await expect(player).toHaveCSS("opacity", "0");
  const box = (await player.boundingBox())!;
  expect(box.height).toBeGreaterThanOrEqual(166);
  // Closed drawer: hidden from assistive tech; opening and closing it keeps the same player.
  await expect(page.getByRole("complementary", { name: panelText("label") })).toHaveCount(0);
  await toggle.click();
  await expect(page.getByRole("region", { name: ko.playback.nowPlaying.region })).toBeVisible();
  await expect(player).toHaveCSS("opacity", "0");
  await page.getByRole("button", { name: panelText("close") }).click();
  await expect(player).toHaveCount(1);
  await expect(player).toHaveCSS("opacity", "0");
  expect(await page.evaluate(() => (globalThis as unknown as { __scWidgets: unknown[] }).__scWidgets.length)).toBe(1);
  expect(await page.evaluate(() => (globalThis as unknown as { document: { documentElement: { scrollWidth: number } } }).document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
});

test("hall SoundCloud keeps playing across panel disclosure and stops when entering a studio", async ({ page }) => {
  const hallState = create(PlaybackStateSchema, {
    channelId: "hall", version: 1n, listenerDelayMs: 500,
    nowPlaying: { item: item("hall-yt", "홀 영상", ME, "루나", {
      source: PlaybackSource.SOUNDCLOUD, sourceRef: "103",
    }), startedAtServerMs: BigInt(Date.now() - 10_000), delayMs: 500 },
  });
  let enterStudio = () => {};
  await page.routeWebSocket(/\/ws$/, (ws) => {
    const send = (message: ServerMessage) => ws.send(Buffer.from(toBinary(ServerMessageSchema, message)));
    let inside = false;
    const pushState = () => send(create(ServerMessageSchema, {
      scope: { worldId: "loft", floorId: inside ? "" : "1", studioId: inside ? "public-1" : "" },
      body: { case: "playbackState", value: inside ? create(PlaybackStateSchema, {
        channelId: "studio:public-1", version: 2n, listenerDelayMs: 500,
      }) : hallState },
    }));
    const snapshot = {
      seq: 1n, selfUserId: ME, floor: { floorId: "1", number: 1, mapId: "hall-1f" },
      presences: [person(ME, "루나", 208)],
    };
    enterStudio = () => {
      inside = true;
      send(create(ServerMessageSchema, { scope: { worldId: "loft", studioId: "public-1" }, body: {
        case: "studioEntered", value: { studio, snapshot: { ...snapshot, studio,
          floor: { floorId: "1", number: 1, mapId: "studio" } } },
      } }));
      pushState();
    };
    ws.onMessage((data) => {
      if (typeof data === "string") return;
      const body = fromBinary(ClientMessageSchema, new Uint8Array(data)).body;
      if (body.case === "joinWorld") {
        send(create(ServerMessageSchema, { scope: { worldId: "loft", floorId: "1" }, body: { case: "snapshot", value: snapshot } }));
        pushState();
      } else if (body.case === "requestPlayback") pushState();
      else answerPing(ws, data);
    });
  });
  await gotoWorld(page, { mapId: "hall-1f" });
  await page.getByRole("button", { name: panelText("open") }).click();
  const stage = page.locator("[data-now-playing] [data-soundcloud-card]");
  await expect(stage).toBeVisible();
  await expect(stage).toContainText("홀 영상");
  const video = page.locator('iframe[src*="tracks%2F103"]');
  await expect(video).toHaveCSS("opacity", "0");
  {
    await page.getByRole("button", { name: panelText("close") }).click();
    await expect(video).toHaveCSS("opacity", "0");
    await expect.poll(() => page.evaluate(() => (globalThis as unknown as { __scWidgets: { playing: boolean }[] }).__scWidgets.at(-1)?.playing)).toBe(true);
    await page.getByRole("button", { name: panelText("open") }).click();
    await expect(video).toHaveCSS("opacity", "0");
    expect(await page.evaluate(() => (globalThis as unknown as { __scWidgets: unknown[] }).__scWidgets.length)).toBe(1);
  }
  for (const event of ["PAUSE", "SEEK"]) {
    // Local budget (unchanged, stricter than the default): part of the product claim — an external PAUSE/SEEK is
    // corrected back onto the hall timeline within 2 s.
    await page.evaluate(event => {
      const output = (window as unknown as { __scWidgets: { emit(name: string, data?: { currentPosition: number }): void }[] }).__scWidgets[0]!;
      output.emit(event, event === "SEEK" ? { currentPosition: 100_000 } : undefined);
    }, event);
    await expect.poll(() => page.evaluate(startedAt => {
      const output = (window as unknown as { __scWidgets: { playing: boolean; getPosition(cb: (ms: number) => void): void }[] }).__scWidgets[0]!;
      let position = 0;
      output.getPosition(ms => { position = ms; });
      return output.playing ? Math.abs(position - (Date.now() - startedAt - 500)) : Infinity;
    }, Number(hallState.nowPlaying!.startedAtServerMs)), { timeout: 2000 }).toBeLessThanOrEqual(200);
  }
  enterStudio();
  await waitForMap(page, "studio");
  await expect(video).toHaveCount(0);
  await expect(page.getByText(ko.playback.hall.label.replace("{{title}}", "홀 영상"))).toHaveCount(0);
});

for (const viewport of [{ width: 1920, height: 1080 }, { width: 412, height: 915 }]) {
  test(`SoundCloud Loft card, hidden engine, listener lock, collapse and add at ${viewport.width}`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await mockSoundCloud(page);
    await serveStudio(page, item("sc", "Artist - Track", ME, "루나", {
      source: PlaybackSource.SOUNDCLOUD, sourceRef: "293", sourceUrl: "https://soundcloud.com/forss/flickermood",
    }));
    await gotoWorld(page, { mapId: "studio" });
    await expect(page.locator('iframe[src*="w.soundcloud.com"]')).toHaveCount(1);
    const open = page.getByRole("button", { name: panelText("open") });
    if (await open.isVisible()) await open.click();
    const credit = page.getByRole("link", { name: ko.playback.soundcloud.listen });
    await expect(credit).toBeVisible();
    await expect(credit).toHaveAttribute("href", "https://soundcloud.com/forss/flickermood");
    await expect(credit).toHaveAttribute("rel", "noopener noreferrer");
    const frame = page.locator('iframe[src*="w.soundcloud.com"]');
    await expect(frame).toHaveCount(1);
    const original = await frame.elementHandle();
    if (viewport.width === 412) {
      // The hidden audio engine remains mounted while either list scrolls.
      {
        const queueTitle = page.getByRole("list", { name: ko.playback.queue.listLabel }).getByText("내 곡", { exact: true });
        await queueTitle.scrollIntoViewIfNeeded();
        await expect(queueTitle).toBeInViewport();
        await expect(frame).toHaveCSS("opacity", "0");
        await page.getByRole("button", { name: ko.playback.queue.add }).scrollIntoViewIfNeeded();
        await expect(frame).toHaveCSS("opacity", "0");
        expect((await frame.boundingBox())!.height).toBeGreaterThan(0);
        await page.getByRole("tab", { name: /사람/ }).click();
        await page.locator("[data-person-name]").last().scrollIntoViewIfNeeded();
        await expect(frame).toHaveCSS("opacity", "0");
        await page.getByRole("tab", { name: /큐/ }).click();
      }
    }
    await expect.poll(() => page.evaluate(() => (window as unknown as { __scWidgets: { playing: boolean }[] }).__scWidgets?.[0]?.playing)).toBe(true);
    await page.evaluate(() => (window as unknown as { __scWidgets: { pause(): void }[] }).__scWidgets[0]!.pause());
    await expect.poll(() => page.evaluate(() => (window as unknown as { __scWidgets: { playing: boolean }[] }).__scWidgets[0]!.playing)).toBe(true);
    await page.getByRole("button", { name: panelText("close") }).click();
    expect(await original!.evaluate(el => el.isConnected)).toBe(true);
    await open.click();
    expect(await original!.evaluate(el => el.isConnected)).toBe(true);
    if (process.env.LOFT_EVIDENCE_DIR) await expect(page.locator("canvas")).toBeVisible();
    if (process.env.LOFT_EVIDENCE_DIR) await expect.poll(() => page.evaluate(() => (globalThis as unknown as { __LOFT_E2E__?: { mapStats?(): { frames: number } } }).__LOFT_E2E__?.mapStats?.().frames ?? 0)).toBeGreaterThan(5);
    if (process.env.LOFT_EVIDENCE_DIR) await page.screenshot({ path: `${process.env.LOFT_EVIDENCE_DIR}/studio-${viewport.width}.png` });
    let posted: unknown;
    await page.route("**/api/studios/public-1/queue", route => { posted = route.request().postDataJSON(); return route.fulfill({ status: 201, json: { id: "new-sc" } }); });
    await page.getByRole("button", { name: ko.playback.queue.add }).click();
    const dialog = page.getByTestId("modal-backdrop").getByRole("dialog");
    await dialog.getByRole("tab", { name: ko.playback.add.linkTab }).click();
    await page.context().grantPermissions(["clipboard-read", "clipboard-write"]);
    await page.evaluate((text) => navigator.clipboard.writeText(text),
      "Listen to 산책 by 최강성윤 on #SoundCloud\r\nhttps://soundcloud.com/forss/flickermood。\r\n뒤의 설명");
    await dialog.getByRole("textbox", { name: ko.playback.soundcloud.label }).focus();
    await page.keyboard.press("Control+V");
    await expect(dialog.getByRole("textbox")).toHaveValue("https://soundcloud.com/forss/flickermood");
    const linkInput = dialog.getByRole("textbox", { name: ko.playback.soundcloud.label });
    await page.evaluate(() => navigator.clipboard.writeText("flickermood"));
    await linkInput.fill("https://soundcloud.com/forss/");
    await page.keyboard.press("End");
    await page.keyboard.press("Control+V");
    await expect(linkInput).toHaveValue("https://soundcloud.com/forss/flickermood");
    await linkInput.fill("https://soundcloud.com/forss/old");
    await page.keyboard.press("End");
    for (let i = 0; i < 3; i++) await page.keyboard.press("Shift+ArrowLeft");
    await page.keyboard.press("Control+V");
    await expect(linkInput).toHaveValue("https://soundcloud.com/forss/flickermood");
    await expect(dialog.getByText("Hermetic SoundCloud")).toBeVisible();
    await linkInput.fill("https://on.soundcloud.com/short");
    await expect(dialog.getByText("Hermetic SoundCloud")).toBeVisible();
    const preview = dialog.locator('iframe[src*="w.soundcloud.com"]');
    await expect(preview).toHaveCount(1);
    expect(new URL(await preview.getAttribute("src") ?? "").searchParams.get("url")).toBe("https://soundcloud.com/forss/flickermood");
    if (process.env.LOFT_EVIDENCE_DIR) await page.screenshot({ path: `${process.env.LOFT_EVIDENCE_DIR}/add-${viewport.width}.png` });
    await dialog.getByRole("button", { name: ko.playback.add.submit, exact: true }).click();
    await expect(dialog).toHaveCount(0);
    expect(posted).toEqual({ source: "SOUNDCLOUD", url: "https://soundcloud.com/forss/flickermood", durationMs: 213000 });
  });
}

for (const viewport of [{ width: 1920, height: 1080 }, { width: 412, height: 915 }]) {
  test(`SoundCloud hall strip and widget at ${viewport.width}`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await mockSoundCloud(page);
    const hallState = create(PlaybackStateSchema, {
      channelId: "hall", version: 1n, listenerDelayMs: 500,
      nowPlaying: { item: item("hall-sc", "Artist - Hall track", ME, "루나", {
        source: PlaybackSource.SOUNDCLOUD, sourceRef: "293", sourceUrl: "https://soundcloud.com/forss/flickermood",
      }), startedAtServerMs: BigInt(Date.now() - 10000), delayMs: 500 },
    });
    await page.routeWebSocket(/\/ws$/, ws => {
      const send = (message: ServerMessage) => ws.send(Buffer.from(toBinary(ServerMessageSchema, message)));
      const push = () => send(create(ServerMessageSchema, { scope: { worldId: "loft", floorId: "1" }, body: { case: "playbackState", value: hallState } }));
      ws.onMessage(data => {
        if (typeof data === "string") return;
        const body = fromBinary(ClientMessageSchema, new Uint8Array(data)).body;
        if (body.case === "joinWorld") {
          send(create(ServerMessageSchema, { scope: { worldId: "loft", floorId: "1" }, body: { case: "snapshot", value: {
            seq: 1n, selfUserId: ME, floor: { floorId: "1", number: 1, mapId: "hall-1f" }, presences: [person(ME, "루나", 208)],
          } } }));
          push();
        } else if (body.case === "requestPlayback") push();
        else answerPing(ws, data);
      });
    });
    await gotoWorld(page, { mapId: "hall-1f" });
    await expect(page.locator('iframe[src*="w.soundcloud.com"]')).toHaveCount(1);
    const open = page.getByRole("button", { name: panelText("open") });
    if (await open.isVisible()) await open.click();
    await expect(page.getByRole("link", { name: ko.playback.soundcloud.listen })).toBeVisible();
    await expect(page.getByText(ko.playback.hall.label.replace("{{title}}", "Artist - Hall track"), { exact: true }).first()).toBeVisible();
    await expect.poll(() => page.evaluate(() => (globalThis as unknown as { __scWidgets?: { playing: boolean }[] }).__scWidgets?.[0]?.playing)).toBe(true);
    if (process.env.LOFT_EVIDENCE_DIR) await expect.poll(() => page.evaluate(() => (globalThis as unknown as { __LOFT_E2E__?: { mapStats?(): { frames: number } } }).__LOFT_E2E__?.mapStats?.().frames ?? 0)).toBeGreaterThan(5);
    if (process.env.LOFT_EVIDENCE_DIR) await page.screenshot({ path: `${process.env.LOFT_EVIDENCE_DIR}/hall-${viewport.width}.png` });
  });
}

for (const width of [1920, 412]) {
  test.describe(`presented playlist panel ${width}px`, () => {
    test.use({ viewport: { width, height: width === 1920 ? 1080 : 915 } });
    for (const handoff of ["P→Q", "Q→P", "P→P"] as const) {
      test(`${handoff} keeps copy, preview and add placement with the audible song`, async ({ page }) => {
        const start = Date.now();
        await page.clock.setFixedTime(new Date(start));
        const queue = item("q", "큐 다음 곡", ME, "루나");
        const old = item("old", "이전 곡", ME, "루나", { source: PlaybackSource.SOUNDCLOUD, sourceRef: "101", durationMs: 2000 });
        const upcoming = create(PlaybackStateSchema, { upcoming: handoff === "P→Q" ? [queue] : [] }).upcoming;
        const preview = create(PlaybackStateSchema, { playlistNext: [item("preview", "Forss - Flickermood", ME, "루나", { source: PlaybackSource.SOUNDCLOUD })] }).playlistNext;
        const push = await serveStudio(page, old, { startedAtServerMs: start - 500, delayMs: 500 }, {
          nowPlaying: create(PlaybackStateSchema, { nowPlaying: { item: old, startedAtServerMs: BigInt(start - 500), delayMs: 500, fromPlaylist: handoff !== "Q→P" } }).nowPlaying,
          upcoming, playlistNext: preview, playlistSize: 6, playlistIndex: 2,
        });
        await gotoWorld(page, { mapId: "studio" });
        await expect(page.locator('iframe[src*="tracks%2F101"]')).toHaveCount(1);
        await widgetPlaying(page, "101");
        if (width === 412) {
          await page.getByRole("button", { name: panelText("open") }).click();
          await expect(page.locator(".game-shell")).toHaveAttribute("data-sheet-state", "full");
        }
        const panel = page.locator("[data-play-queue]");
        const chip = page.locator("[data-now-playing] [data-playlist-lane]");
        const before = handoff === "P→Q" ? "B" : handoff === "Q→P" ? "C" : "A";
        const after = handoff === "P→Q" ? "C" : "A";
        const check = async (mode: "A" | "B" | "C", nextTitle: string) => {
          await expect(panel.getByText(ko.studioPlaylist[mode], { exact: true })).toBeVisible();
          await expect(chip).toContainText(mode === "C" ? ko.studioPlaylist.queue : ko.studioPlaylist.title);
          expect(await panel.getByRole("button", { name: ko.playback.queue.add }).evaluate(el => el.parentElement!.classList.contains("border-t"))).toBe(mode !== "A");
          if (mode === "A") await expect(panel.locator("section li").filter({ hasText: nextTitle })).toBeVisible();
          else await expect(panel.getByText(ko.studioPlaylist.nextHeading, { exact: true })).toHaveCount(0);
        };
        await check(before, "Flickermood");
        await pauseFixedClock(page, start);
        await page.clock.runFor(1500);
        push(create(PlaybackStateSchema, { nowPlaying: {
          item: item(handoff === "P→P" ? "old" : "next", "새 곡", ME, "루나", { source: PlaybackSource.SOUNDCLOUD, sourceRef: "102" }),
          startedAtServerMs: BigInt(start + 3000), delayMs: 500, fromPlaylist: handoff !== "P→Q",
        } }).nowPlaying, {
          upcoming: [], playlistIndex: 3,
          playlistNext: create(PlaybackStateSchema, { playlistNext: [item("new-preview", "새 다음 곡", ME, "루나")] }).playlistNext,
        });
        await expect(panel.getByRole("list", { name: ko.playback.queue.listLabel })).toHaveCount(0);
        await page.clock.runFor(499);
        await check(before, "Flickermood");
        // At completion the session presents the incoming occurrence (including its start wait).
        await page.clock.runFor(1);
        await check(after, "새 다음 곡");
        await expect(chip).toContainText(after === "A" ? "3 / 6" : ko.studioPlaylist.queue);
        await expect(panel.locator("section li").filter({ hasText: "Flickermood" })).toHaveCount(0);
      });
    }
  });
}
