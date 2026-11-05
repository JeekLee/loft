import { mockSoundCloud } from "./soundcloud";
import { panelText } from "./shell";
import {
  ClientMessageSchema,
  create,
  Facing,
  fromBinary,
  LyricsKind,
  PlaybackSource,
  PlaybackStateSchema,
  type ServerMessage,
  ServerMessageSchema,
  StudioKind,
  toBinary,
} from "@loft/protocol";
import { expect, type Page, test } from "@playwright/test";

import { answerPing } from "./pong";

import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

// Hermetic (no server, VITE_FEATURE_PLAYBACK=true): M5 P8's studio panel at phone width (390×844), where the right
// panel is a drawer. /ws puts me straight into public studio 1 and pushes its PlaybackState; the YouTube IFrame API is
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
  lyrics: LyricsKind.NONE,
  ...over,
});

const FAKE_YT = `
window.YT = {
  Player: class {
    constructor(el, options) {
      window.__ytPlayers = (window.__ytPlayers || 0) + 1;
      this.options = options;
      this.playing = false;
      this.loadedAt = 0;
      this.position = 0;
      const frame = document.createElement("div");
      frame.dataset.fakeYt = options.videoId || "";
      this.frame = frame;
      window.__ytOutputs = window.__ytOutputs || [];
      window.__ytOutputs.push(this);
      frame.style.width = "100%";
      frame.style.height = "100%";
      el.replaceWith(frame);
      setTimeout(() => options.events.onReady && options.events.onReady(), 50);
    }
    getDuration() { return 213; }
    getPlayerState() { return this.playing ? 1 : 2; }
    getCurrentTime() { return this.position + (this.playing ? (Date.now() - this.loadedAt) / 1000 : 0); }
    cueVideoById(value) { this.frame.dataset.fakeYt = value.videoId; this.position = value.startSeconds; this.playing = false; }
    playVideo() { this.loadedAt = Date.now(); this.playing = true; this.options.events.onStateChange?.({data:1}); }
    seekTo(value) { this.position = value; this.loadedAt = Date.now(); }
    setVolume() {}
    stopVideo() { this.playing = false; }
    destroy() { this.frame.remove(); this.playing = false; }
  },
};
window.onYouTubeIframeAPIReady && window.onYouTubeIframeAPIReady();
`;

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
  await page.route("**/api/me/studio", (route) => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.route("**/api/voice/token", (route) =>
    route.fulfill({ status: 404, json: { code: "COM-404", message: "voice off", timestamp: "2026-11-05T00:00:00Z" } }),
  );
  await page.route("**/api/me/uploads", (route) => route.fulfill({ json: { items: [], usedBytes: 0, limitBytes: 209_715_200 } }));
  await page.route("**/api/playback/items/*/media", (route) =>
    route.fulfill({
      json: {
        audioUrl: "/missing.mp3",
        coverUrl: null,
        lyrics: "[00:00]첫 줄\n[10:00]나중 줄",
        lyricsKind: "LRC",
        expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
      },
    }),
  );
  await page.route("https://www.youtube.com/iframe_api", (route) => route.fulfill({ contentType: "text/javascript", body: FAKE_YT }));
});

/** /ws: puts me in public studio 1 and pushes its PlaybackState with `nowPlaying` (also on RequestPlayback). */
async function serveStudio(page: Page, nowPlaying: ReturnType<typeof item>, timeline = {
  startedAtServerMs: Date.now() - 30_000, delayMs: 500,
}) {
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
  return (np: typeof state.nowPlaying) => {
    state.version += 1n;
    state.nowPlaying = np;
    state.upcoming = create(PlaybackStateSchema, { upcoming: [item("observed", "전환 확인", ME, "루나")] }).upcoming;
    push();
  };
}

for (const [duration, oldD, nextD] of [[2000, 400, 400], [2000, 1500, 1500], [2000, 1500, 400], [1000, 1500, 400]] as const) {
  for (const transition of ["next", "idle"]) {
    test(`natural YouTube ${transition}: ${duration} ms, D ${oldD}→${nextD}, preserves actual adapter output/container (R39)`, async ({ page }) => {
      const start = Date.now();
      await page.clock.setFixedTime(new Date(start));
      const startedAt = start - oldD;
      const push = await serveStudio(page, item("old", "끝까지 듣는 곡", ME, "루나", {
        source: PlaybackSource.YOUTUBE, sourceRef: "old-video", durationMs: duration,
      }), { startedAtServerMs: startedAt, delayMs: oldD });
      await page.goto("/");
      const video = page.locator('[data-fake-yt="old-video"]');
      // Start the real YouTube adapter, then deliver the server's natural boundary while D remains audible.
      await expect(video).toHaveCount(1);
      await page.clock.install({ time: new Date(start - 1000) });
      await page.clock.pauseAt(new Date(start));
      const boundary = Math.max(100, duration - oldD);
      await page.clock.runFor(boundary);
      await expect(video).toHaveCount(1);
      const original = await video.elementHandle();
      push(transition === "idle" ? undefined : create(PlaybackStateSchema, { nowPlaying: {
        item: item("next", "다음 곡", ME, "루나", { source: PlaybackSource.YOUTUBE, sourceRef: "next-video" }),
        startedAtServerMs: BigInt(startedAt + duration + 1500 + Math.max(0, oldD - nextD)), delayMs: nextD,
      } }).nowPlaying);
      await expect(page.getByText("전환 확인", { exact: true })).toHaveCount(1);
      const audible = () => page.evaluate(() => (globalThis as unknown as { __ytOutputs: {
        playing: boolean; frame: { isConnected: boolean; dataset: { fakeYt: string } }; getCurrentTime(): number;
      }[] }).__ytOutputs.filter((output) => output.playing && output.frame.isConnected)
        .map((output) => ({ source: output.frame.dataset.fakeYt, position: output.getCurrentTime() * 1000 })));
      expect(await audible()).toEqual([{ source: "old-video", position: boundary }]);
      await page.clock.runFor(duration - boundary - 1);
      expect(await audible()).toEqual([{ source: "old-video", position: duration - 1 }]);
      expect(await original!.evaluate((element) => (element as unknown as { isConnected: boolean }).isConnected)).toBe(true);
      await page.clock.runFor(1);
      expect(await audible()).toEqual([]);
      expect(await original!.evaluate((element) => (element as unknown as { isConnected: boolean }).isConnected)).toBe(false);
    });
  }
}

test("the studio drawer: now playing, the queue with my rights, 곡 추가 with a measured YouTube preview, 사람", async ({ page }) => {
  await serveStudio(page, item("now", "밤의 노래", "other", "솔", { lyrics: LyricsKind.LRC }));
  await page.goto("/");
  await page.getByRole("button", { name: panelText("open") }).click();
  const drawer = page.getByRole("complementary", { name: panelText("label") });

  // Now playing: an mp3 with LRC lyrics, someone else's song (no skip for me in a public studio), the progress.
  const nowPlaying = drawer.getByRole("region", { name: ko.playback.nowPlaying.region });
  await expect(nowPlaying.getByText("밤의 노래")).toBeVisible();
  await expect(nowPlaying.getByText(/^0:(29|3\d) \/ 3:05$/u)).toBeVisible();
  await expect(nowPlaying.getByRole("list", { name: ko.playback.nowPlaying.lyrics }).locator('[aria-current="true"]')).toHaveText("첫 줄");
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
    expect(box.height).toBeGreaterThanOrEqual(40);
    expect(box.width).toBeGreaterThanOrEqual(40);
  }
  await expect(mine.getByRole("button")).toHaveCount(2);

  // 곡 추가: paste a link, the preview (≥ 200 px high) measures 3:33, 추가 sends it with durationMs.
  let posted: unknown = null;
  await page.route("**/api/studios/public-1/queue", async (route) => {
    posted = route.request().postDataJSON();
    await route.fulfill({ status: 201, json: { id: "new" } });
  });
  const add = drawer.getByRole("button", { name: ko.playback.queue.add });
  expect((await add.boundingBox())!.height).toBeGreaterThanOrEqual(40);
  await add.click();
  const dialog = page.getByRole("dialog", { name: ko.playback.add.title });
  await dialog.getByRole("textbox", { name: ko.playback.add.urlLabel }).fill("https://youtu.be/dQw4w9WgXcQ");
  const preview = dialog.getByRole("region", { name: ko.playback.add.preview });
  await expect(dialog.getByText("길이 3:33")).toBeVisible();
  expect((await preview.boundingBox())!.height).toBeGreaterThanOrEqual(200);
  await dialog.getByRole("button", { name: ko.playback.add.submit, exact: true }).click();
  await expect(dialog).toHaveCount(0);
  expect(posted).toEqual({ source: "YOUTUBE", url: "https://youtu.be/dQw4w9WgXcQ", durationMs: 213_000 });

  // 사람: the room's people.
  await drawer.getByRole("tab", { name: new RegExp(ko.world.people.tab, "u") }).click();
  await expect(drawer.getByRole("list", { name: ko.world.people.listLabelStudio })).toContainText("솔");

  // Nothing overflows the phone's width.
  expect(await page.evaluate(() => (globalThis as unknown as { document: { documentElement: { scrollWidth: number } } }).document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
});

test("a studio YouTube song stays mounted while the panel is collapsed", async ({ page }) => {
  await serveStudio(page, item("yt", "영상 곡", "other", "솔", { source: PlaybackSource.YOUTUBE, sourceRef: "dQw4w9WgXcQ", durationMs: 213_000 }));
  await page.goto("/");
  const toggle = page.getByRole("button", { name: panelText("open") });
  await expect(toggle).toHaveAttribute("aria-expanded", "false");
  // The collapsed panel hides the player while preserving its output and instance.
  const player = page.locator("[data-fake-yt]");
  await expect(player).toHaveCount(1);
  await expect(player).toBeHidden();
  const box = (await player.boundingBox())!;
  expect(box.height).toBeGreaterThanOrEqual(200);
  // Closed drawer: hidden from assistive tech; opening and closing it keeps the same player.
  await expect(page.getByRole("complementary", { name: panelText("label") })).toHaveCount(0);
  await toggle.click();
  await expect(page.getByRole("region", { name: ko.playback.nowPlaying.region })).toBeVisible();
  await expect(player).toBeVisible();
  await page.getByRole("button", { name: panelText("close") }).click();
  await expect(player).toHaveCount(1);
  await expect(player).toBeHidden();
  expect(await page.evaluate(() => (globalThis as unknown as { __ytPlayers: number }).__ytPlayers)).toBe(1);
  expect(await page.evaluate(() => (globalThis as unknown as { document: { documentElement: { scrollWidth: number } } }).document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
});

test("hall YouTube keeps playing across panel disclosure and stops when entering a studio", async ({ page }) => {
  const hallState = create(PlaybackStateSchema, {
    channelId: "hall", version: 1n, listenerDelayMs: 500,
    nowPlaying: { item: item("hall-yt", "홀 영상", ME, "루나", {
      source: PlaybackSource.YOUTUBE, sourceRef: "hallvideo01",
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
      seq: 1n, selfUserId: ME, floor: { floorId: "1", number: 1, mapId: "floor-1" },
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
  await page.goto("/");
  await page.getByRole("button", { name: panelText("open") }).click();
  const stage = page.getByRole("region", { name: ko.playback.nowPlaying.video.replace("{{title}}", "홀 영상") });
  await expect(stage).toBeVisible();
  expect((await stage.boundingBox())?.height).toBeGreaterThanOrEqual(200);
  const video = page.locator('[data-fake-yt="hallvideo01"]');
  await expect(video).toBeVisible();
  {
    await page.getByRole("button", { name: panelText("close") }).click();
    await expect(video).toBeHidden();
    await expect.poll(() => page.evaluate(() => (globalThis as unknown as { __ytOutputs: { playing: boolean }[] }).__ytOutputs.at(-1)?.playing)).toBe(true);
    await page.getByRole("button", { name: panelText("open") }).click();
    await expect(video).toBeVisible();
    expect(await page.evaluate(() => (globalThis as unknown as { __ytPlayers: number }).__ytPlayers)).toBe(1);
  }
  for (const state of [2, 3]) {
    const errorMs = await page.evaluate(({ state, startedAt }) => {
      const outputs = (globalThis as unknown as { __ytOutputs: {
        playing: boolean; position: number; loadedAt: number; getCurrentTime(): number;
        options: { events: { onStateChange(event: { data: number }): void } };
      }[] }).__ytOutputs;
      const output = outputs.at(-1)!;
      output.position = 100;
      output.loadedAt = Date.now();
      output.playing = false;
      output.options.events.onStateChange({ data: state });
      return Math.abs(output.getCurrentTime() * 1000 - (Date.now() - startedAt - 500));
    }, { state, startedAt: Number(hallState.nowPlaying!.startedAtServerMs) });
    expect(errorMs).toBeLessThanOrEqual(200);
  }
  enterStudio();
  await expect(video).toHaveCount(0);
  await expect(page.getByText(ko.playback.hall.label.replace("{{title}}", "홀 영상"))).toHaveCount(0);
});

for (const viewport of [{ width: 1920, height: 1080 }, { width: 412, height: 915 }]) {
  test(`SoundCloud visible player, listener lock, collapse and add at ${viewport.width}`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await mockSoundCloud(page);
    await serveStudio(page, item("sc", "Artist - Track", ME, "루나", {
      source: PlaybackSource.SOUNDCLOUD, sourceRef: "293", sourceUrl: "https://soundcloud.com/forss/flickermood",
    }));
    await page.goto("/");
    await expect(page.locator('iframe[src*="w.soundcloud.com"]')).toHaveCount(1);
    const open = page.getByRole("button", { name: panelText("open") });
    if (await open.isVisible()) await open.click();
    const credit = page.getByRole("link", { name: "SoundCloud에서 듣기 · Artist - Track" });
    await expect(credit).toBeVisible();
    await expect(credit).toHaveAttribute("href", "https://soundcloud.com/forss/flickermood");
    await expect(credit).toHaveAttribute("rel", "noopener noreferrer");
    const frame = page.locator('iframe[src*="w.soundcloud.com"]');
    await expect(frame).toHaveCount(1);
    const original = await frame.elementHandle();
    await expect.poll(() => page.evaluate(() => (window as unknown as { __scWidgets: { playing: boolean }[] }).__scWidgets?.[0]?.playing)).toBe(true);
    await page.evaluate(() => (window as unknown as { __scWidgets: { pause(): void }[] }).__scWidgets[0]!.pause());
    await expect.poll(() => page.evaluate(() => (window as unknown as { __scWidgets: { playing: boolean }[] }).__scWidgets[0]!.playing)).toBe(true);
    await page.getByRole("button", { name: panelText("close") }).click();
    expect(await original!.evaluate(el => el.isConnected)).toBe(true);
    await open.click();
    expect(await original!.evaluate(el => el.isConnected)).toBe(true);
    if (process.env.LOFT_EVIDENCE_DIR) await page.screenshot({ path: `${process.env.LOFT_EVIDENCE_DIR}/studio-${viewport.width}.png` });
    let posted: unknown;
    await page.route("**/api/studios/public-1/queue", route => { posted = route.request().postDataJSON(); return route.fulfill({ status: 201, json: { id: "new-sc" } }); });
    await page.getByRole("button", { name: ko.playback.queue.add }).click();
    const dialog = page.getByRole("dialog");
    await dialog.getByRole("tab", { name: ko.playback.soundcloud.label }).click();
    await dialog.getByRole("textbox", { name: ko.playback.soundcloud.label }).fill("https://soundcloud.com/forss/flickermood");
    await expect(dialog.getByText("Hermetic SoundCloud")).toBeVisible();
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
            seq: 1n, selfUserId: ME, floor: { floorId: "1", number: 1, mapId: "floor-1" }, presences: [person(ME, "루나", 208)],
          } } }));
          push();
        } else if (body.case === "requestPlayback") push();
        else answerPing(ws, data);
      });
    });
    await page.goto("/");
    await expect(page.locator('iframe[src*="w.soundcloud.com"]')).toHaveCount(1);
    const open = page.getByRole("button", { name: panelText("open") });
    if (await open.isVisible()) await open.click();
    await expect(page.getByRole("link", { name: "SoundCloud에서 듣기 · Artist - Hall track" })).toBeVisible();
    await expect(page.getByText(ko.playback.hall.label.replace("{{title}}", "Artist - Hall track"), { exact: true }).first()).toBeVisible();
    if (process.env.LOFT_EVIDENCE_DIR) await page.screenshot({ path: `${process.env.LOFT_EVIDENCE_DIR}/hall-${viewport.width}.png` });
  });
}
