import { ClientMessageSchema, create, Facing, fromBinary, PlaybackSource, PlaybackStateSchema, ServerMessageSchema, StudioKind, toBinary } from "@loft/protocol";
import { devices, expect, test, type Page } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { mockSoundCloud } from "./soundcloud";
import { silentMp3 } from "./live/mp3";
import { answerPing, gotoWorld } from "./support";

const title = "A late night session with friends — a very long track title that only scrolls when it overflows";
const artist = "Loft session artist with a very long overflowing name";
test.use({ ...devices["Pixel 7"], viewport: { width: 412, height: 915 }, deviceScaleFactor: 1 });
async function capture(page: Page, name: string) {
  if (process.env.LOFT_616_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_616_EVIDENCE}/${name}.png` });
}
async function setup(page: Page, variant: string) {
  const studio = variant !== "hall";
  const playing = variant !== "empty";
  const upload = variant.startsWith("upload") || variant === "perform";
  const lane = ["A", "B", "C"].includes(variant);
  await page.route("**/api/me", r => r.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatar.default, onboarding: "COMPLETE" } }));
  await page.route("**/api/me/blocks", r => r.fulfill({ json: [] }));
  await page.route("**/api/me/studio", r => r.fulfill({ json: { studio: null, application: null } }));
  await page.route("**/api/voice/token", r => r.fulfill({ status: 404 }));
  await mockSoundCloud(page);
  await page.route("**/api/playback/items/*/media", r => r.fulfill({ json: { audioUrl: "/layout.mp3", coverUrl: variant === "upload-cover" ? "/assets/art/fixtures/album-frame-violet.png" : null, expiresAt: new Date(Date.now() + 3600000).toISOString() } }));
  if (upload) await page.route("**/layout.mp3", r => r.fulfill({ contentType: "audio/mpeg", body: silentMp3(60) }));
  const room = { studioId: "room", name: "공개 작업실 1", ownerUserId: "", locked: false, floorId: "1", slot: 1, kind: StudioKind.PUBLIC };
  const scope = { worldId: "loft", floorId: studio ? "" : "1", studioId: studio ? "room" : "" };
  const state = create(PlaybackStateSchema, { channelId: studio ? "studio:room" : "hall", version: 1n,
    nowPlaying: playing ? { item: { itemId: "song", source: upload ? PlaybackSource.UPLOAD : PlaybackSource.SOUNDCLOUD, hasCover: variant === "upload-cover", perform: variant === "perform", sourceRef: "579996300", sourceUrl: "https://api.soundcloud.com/tracks/579996300", title: `${artist} - ${title}`, thumbnailUrl: "", durationMs: upload ? 60000 : 213000, addedByName: "루나", addedByUserId: "me" }, startedAtServerMs: BigInt(Date.now() - 30000), delayMs: 500, fromPlaylist: variant === "A" || variant === "B" } : undefined, playlistSize: lane ? 6 : 0, playlistIndex: lane ? 2 : 0, upcoming: variant === "B" ? [{ itemId: "queued", title: "다음 큐 곡", source: PlaybackSource.SOUNDCLOUD, sourceRef: "123", durationMs: 213000 }] : [], playlistNext: lane ? [{ itemId: "next", title: "다음 기본 재생목록 곡", source: PlaybackSource.SOUNDCLOUD, sourceRef: "124", durationMs: 213000 }] : [] });
  await page.routeWebSocket(/\/ws$/, ws => {
    const send = (body: Parameters<typeof create<typeof ServerMessageSchema>>[1]) => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, body))));
    ws.onMessage(data => {
      if (typeof data === "string" || answerPing(ws, data)) return;
      const body = fromBinary(ClientMessageSchema, new Uint8Array(data)).body;
      const snapshot = { seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: studio ? "studio" : "hall-1f" }, studio: studio ? room : undefined,
        presences: [{ userId: "me", displayName: "루나", tag: "1234", x: 208, y: 200, facing: Facing.DOWN, appearance: avatar.default, away: false }, { userId: "friend", displayName: "솔", tag: "5678", x: 144, y: 144, facing: Facing.DOWN, appearance: avatar.default }] };
      if (body.case === "joinWorld") send({ scope, body: studio ? { case: "studioEntered", value: { studio: room, snapshot } } : { case: "snapshot", value: snapshot } });
      // A resync gets the (static) current state instead of silence.
      if (body.case === "requestSnapshot") send({ scope, body: { case: "snapshot", value: snapshot } });
      if (body.case === "joinWorld" || body.case === "requestPlayback") send({ scope, body: { case: "playbackState", value: state } });
    });
  });
  // Map, camera and own avatar on the shared first-boot budget (M21 F22: the canvas had 5 s after a cold goto).
  await gotoWorld(page, { mapId: studio ? "studio" : "hall-1f" });
  await expect(page.locator("canvas")).toBeVisible();
  await expect(page.locator("[data-mini-player]")).toBeVisible();
  await expect(page.locator(".mini-labels")).toContainText(playing ? title : "재생 중인 곡 없음");
}

// Exercise the actual phone sheet with and without a preceding playlist lane.
for (const variant of ["queue", "A", "B", "C", "upload-cover", "upload-lp", "perform", "hall", "empty"]) {
  test(`now-playing full-width rows: ${variant}`, async ({ page }) => {
    await setup(page, variant);
    await page.emulateMedia({ reducedMotion: "reduce" });
    await page.getByRole("button", { name: ko.shell.panelOpen }).tap();
    const panel = page.locator("[data-now-playing]");
    if (variant === "empty") {
      // The studio hides NowPlaying when idle; its empty queue stays usable.
      await expect(panel).toHaveCount(0);
      await expect(page.getByText(ko.playback.queue.empty)).toBeVisible();
      await capture(page, `${variant}-412`);
      return;
    }
    await expect(panel).toBeVisible();
    const lane = panel.locator("[data-playlist-lane]");
    await expect(lane).toHaveCount(["A", "B", "C"].includes(variant) ? 1 : 0);
    if (variant === "upload-cover") await expect.poll(() => panel.locator("img").evaluate(el => (el as HTMLImageElement).naturalWidth)).toBeGreaterThan(0);
    if (variant.startsWith("upload") || variant === "perform") {
      await expect(panel.getByTestId("lp-art")).toHaveCount(variant === "upload-cover" ? 0 : 1);
      await expect(panel.getByText(ko.playback.nowPlaying.unplayable, { exact: true })).toHaveCount(0);
    }
    // Evidence-only comparison with the original positional grid rule.
    if (process.env.LOFT_616_BASELINE) await page.addStyleTag({ content: `
      .game-shell[data-phone="portrait"] [data-studio-panel] [data-now-playing] > :is([data-playlist-lane], [data-now-stage], [data-now-controls]) { grid-column: auto; }
      .game-shell[data-phone="portrait"] [data-studio-panel] [data-now-playing] > :first-child,
      .game-shell[data-phone="portrait"] [data-studio-panel] [data-now-playing] > :last-child { grid-column: 1 / -1; }
    ` });
    await page.evaluate(() => document.fonts.ready);
    await capture(page, `${variant}-412`);
    if (process.env.LOFT_616_BASELINE) return;
    const rows = panel.locator(":scope > :is([data-playlist-lane], [data-now-stage], [data-now-controls])");
    await expect(panel.locator("[data-now-stage]")).toHaveCount(1);
    for (const row of await rows.all()) {
      if (variant !== "hall") await expect(row).toHaveCSS("grid-column", "1 / -1");
      const bounds = (await row.boundingBox())!;
      const content = await panel.evaluate(el => {
        const rect = el.getBoundingClientRect(), css = getComputedStyle(el);
        return { left: rect.left + parseFloat(css.paddingLeft), width: el.clientWidth - parseFloat(css.paddingLeft) - parseFloat(css.paddingRight) };
      });
      expect(Math.abs(bounds.x - content.left)).toBeLessThanOrEqual(1);
      expect(Math.abs(bounds.width - content.width)).toBeLessThanOrEqual(1);
    }
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(412);
    // This fix must leave the existing flex layout outside portrait unchanged.
    for (const viewport of [{ width: 915, height: 412 }, { width: 1440, height: 900 }]) {
      await page.setViewportSize(viewport);
      await expect(panel).toHaveCSS("display", "flex");
      await expect(panel.locator("[data-now-stage]")).toHaveCSS("grid-column", "auto");
    }
  });
}
