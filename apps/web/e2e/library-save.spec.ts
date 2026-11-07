import { mockSoundCloud } from "./soundcloud";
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
import { expect, type Page, test } from "./hermetic-fixtures";


import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

// Hermetic (no server, VITE_FEATURE_PLAYBACK=true): M5 P8's studio panel at phone width (390×844), where the right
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
  lyrics: LyricsKind.NONE,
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
  await mockSoundCloud(page);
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
    upcoming: [item("a", "Rain on Glass", "other", "솔", { source: PlaybackSource.SOUNDCLOUD, sourceRef: "2", sourceUrl: "https://soundcloud.com/hollow-bloom/rain-on-glass" }), item("b", "내 곡", ME, "루나"), item("c", "남의 곡", "other", "솔", { perform: true })],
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

for (const viewport of [{ width: 1920, height: 1080 }, { width: 412, height: 915 }]) {
  test(`save playing and queued SoundCloud tracks at ${viewport.width}`, async ({ page }) => {
    await page.setViewportSize(viewport);
    const folders = [{ id: "lofi", name: "로파이", parentId: null, createdAt: "2026-11-07T00:00:00Z" }];
    await page.route("**/api/library", route => route.fulfill({ json: { folders, items: [] } }));
    const saves: unknown[] = [];
    await page.route("**/api/library/items/soundcloud", route => {
      saves.push(route.request().postDataJSON());
      return route.fulfill({ status: saves.length === 1 ? 201 : 200, json: { id: "saved", title: "server metadata differs" } });
    });
    await serveStudio(page, item("current", "Forss - Flickermood", "other", "가람", { source: PlaybackSource.SOUNDCLOUD, sourceRef: "1", sourceUrl: "https://soundcloud.com/forss/flickermood", durationMs: 252000 }));
    await page.goto("/");
    const phone = viewport.width < 768;
    const first = phone ? page.locator("[data-mini-player]").getByRole("button", { name: /가방에 담기/ }) : page.locator("[data-now-playing]").getByRole("button", { name: ko.librarySave.label });
    await expect.poll(() => page.evaluate(() => (globalThis as unknown as { __LOFT_E2E__?: { mapView?(): { mapId: string | null } } }).__LOFT_E2E__?.mapView?.().mapId)).toBe("studio");
    await first.click();
    const picker = page.getByRole("dialog", { name: ko.librarySave.pickTitle });
    await expect(picker).toBeVisible();
    await expect(picker.getByText("Flickermood · Forss")).toBeVisible();
    const pickerCredit = picker.locator("a[data-soundcloud-credit]");
    await expect(pickerCredit).toHaveAttribute("href", "https://soundcloud.com/forss/flickermood");
    await expect(pickerCredit.locator("[data-soundcloud-mark]")).toBeVisible();
    await expect(pickerCredit).toHaveAccessibleName(ko.playback.soundcloud.listen);
    await expect(pickerCredit).toHaveAttribute("target", "_blank");
    await expect(pickerCredit).toHaveAttribute("rel", "noopener noreferrer");
    if (phone) { const box = (await pickerCredit.boundingBox())!; expect(box.height).toBeGreaterThanOrEqual(44); expect(box.width).toBeGreaterThanOrEqual(44); }
    await expect(picker.getByRole("checkbox", { name: ko.library.all })).toBeChecked();
    await expect(picker.getByRole("checkbox", { name: "로파이" })).not.toBeChecked();
    await picker.getByRole("checkbox", { name: "로파이" }).check();
    if (phone) {
      await expect(picker.locator("[data-sheet-handle]")).toBeVisible();
      const cover = (await picker.locator("[data-save-track-cover]").boundingBox())!; expect(cover.width).toBe(44); expect(cover.height).toBe(44);
      const box = (await picker.boundingBox())!;
      expect(box.x).toBe(0); expect(box.width).toBe(viewport.width); expect(box.y + box.height).toBe(viewport.height);
      expect((await picker.locator(".library-picker-row").first().boundingBox())!.height).toBeGreaterThanOrEqual(48);
    } else {
      const opener = (await first.boundingBox())!, box = (await picker.boundingBox())!;
      expect(box.y).toBeCloseTo(opener.y + opener.height, 0);
    }
    if (process.env.LOFT_B3_EVIDENCE) await page.screenshot({ animations: "disabled", path: `${process.env.LOFT_B3_EVIDENCE}/picker-${viewport.width}.png` });
    await picker.getByRole("button", { name: ko.librarySave.save, exact: true }).click();
    await expect(picker).toHaveCount(0);
    await expect(page.getByText("'Flickermood'를 로파이에 담았어요", { exact: true })).toBeVisible();
    await expect(first).toBeFocused();
    if (process.env.LOFT_B3_EVIDENCE) await page.screenshot({ animations: "disabled", path: `${process.env.LOFT_B3_EVIDENCE}/toast-${viewport.width}.png` });
    expect(saves[0]).toEqual({ url: "https://soundcloud.com/forss/flickermood", durationMs: 252000, folderIds: ["lofi"] });
    if (phone) await page.getByRole("button", { name: ko.shell.panelOpen }).click();
    const rowButton = page.getByRole("button", { name: "Rain on Glass 가방에 담기" });
    const row = page.locator("[data-play-queue] li").filter({ hasText: "Rain on Glass" });
    const credit = row.locator("a[data-soundcloud-credit]");
    await expect(credit).toHaveAttribute("href", "https://soundcloud.com/hollow-bloom/rain-on-glass");
    await expect(credit.locator("[data-soundcloud-mark]")).toBeVisible();
    await expect(credit).toHaveAccessibleName(ko.playback.soundcloud.listen);
    if (phone) { const box = (await credit.boundingBox())!; expect(box.height).toBeGreaterThanOrEqual(44); expect(box.width).toBeGreaterThanOrEqual(44); }
    await expect(page.getByText("'Flickermood'를 로파이에 담았어요", { exact: true })).not.toBeVisible();
    if (process.env.LOFT_B3_EVIDENCE) await page.screenshot({ animations: "disabled", path: `${process.env.LOFT_B3_EVIDENCE}/queue-credit-${viewport.width}.png` });
    await rowButton.click(); await expect(picker).toBeVisible();
    await expect(picker.locator("a[data-soundcloud-credit]")).toHaveAttribute("href", "https://soundcloud.com/hollow-bloom/rain-on-glass");
    await expect(picker.getByRole("checkbox", { name: "로파이" })).not.toBeChecked();
    await picker.getByRole("button", { name: ko.librarySave.save, exact: true }).click();
    await expect(page.getByText("'Rain on Glass'를 가방에 담았어요", { exact: true })).toBeVisible();
    await expect(rowButton).toBeFocused();
    expect(saves[1]).toEqual({ url: "https://soundcloud.com/hollow-bloom/rain-on-glass", durationMs: 185000, folderIds: [] });
    await expect(page.getByText(ko.librarySave.already, { exact: true }).first()).toBeVisible();
    await expect(page.getByText(ko.librarySave.unavailable, { exact: true }).first()).toBeVisible();
    if (phone) {
      await page.locator("[data-now-playing]").getByRole("button", { name: ko.librarySave.label }).click();
      await expect(picker).toBeVisible(); await page.goBack(); await expect(picker).toHaveCount(0);
      await expect(page.locator(".game-shell")).toHaveAttribute("data-sheet-state", "full");
    }
  });
}
