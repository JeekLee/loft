import { ClientMessageSchema, create, Facing, fromBinary, PlaybackSource, PlaybackStateSchema, ServerMessageSchema, StudioKind, toBinary } from "@loft/protocol";
import { devices, expect, test, type Page } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { mockSoundCloud } from "./soundcloud";
import { answerPing, gotoWorld } from "./support";

const title = process.env.LOFT_MF_REAL_WIDGET ? "WHATISMA HAPPINESS (Prod. by Add Blessed)" : "A late night session with friends — a very long track title that only scrolls when it overflows";
const artist = process.env.LOFT_MF_REAL_WIDGET ? "Small Kidd" : "Loft session artist with a very long overflowing name";
test.use({ ...devices["Pixel 7"], viewport: { width: 412, height: 915 }, deviceScaleFactor: 1 });
async function capture(page: Page, name: string) {
  if (process.env.LOFT_MF_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_MF_EVIDENCE}/${name}.png` });
}
async function setup(page: Page, studio: boolean, playing = true, mini = true) {
  await page.route("**/api/me", r => r.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatar.default, onboarding: "COMPLETE" } }));
  await page.route("**/api/me/blocks", r => r.fulfill({ json: [] }));
  await page.route("**/api/me/studio", r => r.fulfill({ json: { studio: null, application: null } }));
  await page.route("**/api/voice/token", r => r.fulfill({ status: 404 }));
  if (!process.env.LOFT_MF_REAL_WIDGET) await mockSoundCloud(page);
  const sent: string[] = [];
  const room = { studioId: "room", name: "공개 작업실 1", ownerUserId: "", locked: false, floorId: "1", slot: 1, kind: StudioKind.PUBLIC };
  const scope = { worldId: "loft", floorId: studio ? "" : "1", studioId: studio ? "room" : "" };
  const state = create(PlaybackStateSchema, { channelId: studio ? "studio:room" : "hall", version: 1n,
    nowPlaying: playing ? { item: { itemId: "song", source: PlaybackSource.SOUNDCLOUD, sourceRef: "579996300", sourceUrl: "https://api.soundcloud.com/tracks/579996300", title: `${artist} - ${title}`, thumbnailUrl: process.env.LOFT_MF_ARTWORK ?? "", durationMs: process.env.LOFT_MF_REAL_WIDGET ? 160000 : 213000, addedByName: "루나", addedByUserId: "me" }, startedAtServerMs: BigInt(Date.now() - 30000), delayMs: 500 } : undefined });
  await page.routeWebSocket(/\/ws$/, ws => {
    const send = (body: Parameters<typeof create<typeof ServerMessageSchema>>[1]) => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, body))));
    ws.onMessage(data => {
      if (typeof data === "string" || answerPing(ws, data)) return;
      const body = fromBinary(ClientMessageSchema, new Uint8Array(data)).body;
      if (body.case) sent.push(body.case);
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
  if (mini) {
    await expect(page.locator("[data-mini-player]")).toBeVisible();
    await expect(page.locator(".mini-labels")).toContainText(playing ? title : "재생 중인 곡 없음");
  }
  if (process.env.LOFT_MF_REAL_WIDGET && playing) {
    // Opt-in real widget (network): ask the widget for its sound on every poll and read the last answer, instead of
    // racing each answer against an in-page 1 s timer. 30 s is the real SoundCloud load budget (opt-in only).
    await expect.poll(() => page.evaluate(() => {
      const w = window as unknown as { SC?: { Widget(frame: HTMLIFrameElement): { getCurrentSound(callback: (sound: { id: number } | null) => void): void } }; __mfSoundId?: number };
      const frame = document.querySelector<HTMLIFrameElement>('iframe[src*="w.soundcloud.com"]');
      if (w.SC && frame) w.SC.Widget(frame).getCurrentSound(sound => { if (sound) w.__mfSoundId = sound.id; });
      return w.__mfSoundId ?? 0;
    }), { timeout: 30000 }).toBe(579996300);
  }
  return sent;
}

for (const studio of [false, true]) test(`mini player and full sheet ${studio ? "studio" : "hall"}`, async ({ page }) => {
  const sent = await setup(page, studio);
  const bar = page.locator("[data-mini-player]");
  await expect(bar.locator(".mini-labels > :first-child")).toHaveText(title);
  await expect(bar.locator(".mini-labels > :last-child")).toHaveText(artist);
  await expect(bar.locator("progress")).toHaveAttribute("value", /[1-9]/);
  const barBounds = (await bar.boundingBox())!;
  const progressBounds = (await bar.locator("progress").boundingBox())!;
  expect(Math.abs(barBounds.y + barBounds.height - progressBounds.y - progressBounds.height)).toBeLessThanOrEqual(1);
  const frame = page.locator('iframe[src*="w.soundcloud.com"]');
  await expect(frame).toHaveCount(1);
  const original = await frame.elementHandle();
  await capture(page, `mini-${studio ? "studio" : "hall"}`);
  const before = [...sent];
  const mute = bar.getByRole("button", { name: ko.playback.mini.mute });
  await mute.tap();
  await expect(bar.getByRole("button", { name: ko.playback.mini.unmute })).toHaveAttribute("aria-pressed", "true");
  expect(sent.filter(s => s !== "ping")).toEqual(before.filter(s => s !== "ping"));
  await bar.getByRole("button", { name: ko.playback.mini.unmute }).tap();
  await page.getByRole("button", { name: ko.shell.panelOpen }).tap();
  await expect(page.locator(".game-shell")).toHaveAttribute("data-sheet-state", "full");
  await expect(frame).toHaveCSS("opacity", "0");
  await capture(page, `full-${studio ? "studio-queue" : "hall-people"}`);
  await page.getByRole("tab", { name: /사람/ }).tap();
  for (const name of ["루나", "솔"]) await expect(page.locator("[data-person-name]").filter({ hasText: name })).toBeInViewport();
  await capture(page, `full-${studio ? "studio-people" : "hall-people"}`);
  await page.getByRole("button", { name: ko.shell.emoteOpen, exact: true }).tap();
  const emoji = page.getByTestId("modal-backdrop");
  await expect(emoji).toBeVisible();
  const happy = emoji.getByRole("toolbar").getByRole("button").first();
  const box = (await happy.boundingBox())!;
  expect(box.width).toBeGreaterThanOrEqual(44); expect(box.height).toBeGreaterThanOrEqual(44);
  expect(await happy.evaluate(el => { const r = el.getBoundingClientRect(); return el.contains(document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2)); })).toBe(true);
  await capture(page, "emoji-above-sheet");
  await happy.tap();
  await expect(emoji).toHaveCount(0);
  expect(sent).toContain("sendEmote");
  await expect(page.locator(".game-shell")).toHaveAttribute("data-sheet-state", "full");
  await page.goBack();
  await expect(page.locator(".game-shell")).toHaveAttribute("data-sheet-state", "collapsed");
  expect(await original!.evaluate(el => el.isConnected)).toBe(true);
});

for (const studio of [false, true]) test(`empty mini bar, touch gestures, emoji dismissal and reduced motion ${studio ? "studio" : "hall"}`, async ({ page }) => {
  await setup(page, studio, false);
  await expect(page.locator(".mini-labels > :first-child")).toHaveText("재생 중인 곡 없음");
  await expect(page.locator(".mini-labels")).toContainText("2");
  await expect(page.locator("[data-marquee]")).toHaveCount(0);
  await capture(page, studio ? "mini-empty-studio" : "mini-empty");
  const bar = page.locator("[data-mini-player]");
  const bounds = (await bar.boundingBox())!;
  await bar.dispatchEvent("pointerdown", { clientY: bounds.y + 50 });
  await bar.dispatchEvent("pointerup", { clientY: bounds.y - 20 });
  await expect(page.locator(".game-shell")).toHaveAttribute("data-sheet-state", "full");
  for (const dismiss of ["Escape", "back", "outside"]) {
    await page.getByRole("button", { name: ko.shell.emoteOpen, exact: true }).tap();
    const overlay = page.getByTestId("modal-backdrop");
    await expect(overlay).toBeVisible();
    if (dismiss === "back") await page.goBack();
    else if (dismiss === "outside") await overlay.tap({ position: { x: 2, y: 2 } });
    else await page.keyboard.press(dismiss);
    await expect(overlay).toHaveCount(0);
    await expect(page.locator(".game-shell")).toHaveAttribute("data-sheet-state", "full");
  }
  const heading = page.locator("[data-sheet-heading]");
  await heading.dispatchEvent("pointerdown", { clientY: 30 });
  await heading.dispatchEvent("pointerup", { clientY: 100 });
  await expect(page.locator(".game-shell")).toHaveAttribute("data-sheet-state", "collapsed");
  await expect(page.getByRole("button", { name: ko.shell.panelOpen })).toBeFocused();
});

test("overflow-only marquee and quick bar share icon and label baselines", async ({ page }) => {
  await setup(page, true);
  const lines = page.locator("[data-marquee]");
  await expect(lines).toHaveCount(process.env.LOFT_MF_REAL_WIDGET ? 1 : 2);
  await expect.poll(() => lines.first().locator("span").evaluate(el => getComputedStyle(el).transform)).not.toBe("none");
  if (process.env.LOFT_MF_EVIDENCE) {
    // Evidence only, deterministic: seek the marquee animation to the middle of its 12 s cycle (mini-player.css) and
    // hold it there for the capture instead of waiting real time, then let it run again.
    const marquee = lines.first().locator("span");
    await marquee.evaluate(el => { const animation = el.getAnimations()[0]!; animation.pause(); animation.currentTime = 6_000; });
    await expect.poll(() => marquee.evaluate(el => Math.abs(new DOMMatrix(getComputedStyle(el).transform).m41) > 0)).toBe(true);
    await capture(page, "marquee-mid-scroll");
    await marquee.evaluate(el => el.getAnimations()[0]!.play());
  }
  const buttons = [ko.voice.mic.label, ko.shell.emoteOpen, ko.world.bubble.open, ko.inventory.title].map(name => page.getByRole("button", { name, exact: true }));
  const icons = await Promise.all(buttons.map(b => b.locator("svg").boundingBox()));
  expect(Math.max(...icons.map(b => b!.y)) - Math.min(...icons.map(b => b!.y))).toBeLessThanOrEqual(1);
  const labels = await Promise.all(buttons.map(b => b.locator("span").last().boundingBox()));
  expect(Math.max(...labels.map(b => b!.y)) - Math.min(...labels.map(b => b!.y))).toBeLessThanOrEqual(1);
  if (process.env.LOFT_MF_EVIDENCE) await page.locator(".quick-bar").screenshot({ path: `${process.env.LOFT_MF_EVIDENCE}/quick-alignment.png` });
  await page.emulateMedia({ reducedMotion: "reduce" });
  expect(await lines.first().locator("span").evaluate(el => getComputedStyle(el).animationName)).toBe("none");
});

test("desktop quick icons and labels use the same baseline", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  const sent = await setup(page, true, true, false);
  await expect(page.locator(".game-shell")).not.toHaveAttribute("data-phone");
  const emotes = page.getByRole("toolbar", { name: ko.world.emote.bar, exact: true });
  await expect(emotes.getByRole("button")).toHaveCount(6);
  await expect(page.getByRole("button", { name: ko.shell.emoteOpen, exact: true })).toHaveCount(0);
  const history = await page.evaluate(() => ({ length: window.history.length, state: window.history.state }));
  await emotes.getByRole("button").first().click();
  await expect.poll(() => sent.filter(s => s === "sendEmote").length).toBe(1);
  await expect(page.getByTestId("modal-backdrop")).toHaveCount(0);
  await expect(page.locator("main")).not.toHaveAttribute("inert");
  expect(await page.evaluate(() => ({ length: window.history.length, state: window.history.state }))).toEqual(history);
  await page.keyboard.press("Escape");
  await expect(emotes).toBeVisible();
  const targets = await Promise.all([emotes.getByRole("button").first(), page.getByRole("button", { name: ko.inventory.title, exact: true })].map(button => button.boundingBox()));
  expect(Math.abs((targets[0]!.y + targets[0]!.height / 2) - (targets[1]!.y + targets[1]!.height / 2))).toBeLessThanOrEqual(1);
  await expect.poll(() => page.evaluate(() => {
    const view = (window as unknown as { __LOFT_E2E__?: { mapView?(): { camera: { viewport: { x: number; width: number } } | null } } }).__LOFT_E2E__?.mapView?.();
    return view?.camera ? view.camera.viewport.x + view.camera.viewport.width / 2 : 0;
  })).toBe(960);
  await page.evaluate(() => new Promise<void>(resolve => requestAnimationFrame(() => requestAnimationFrame(() => resolve()))));
  await capture(page, "desktop-emoji-inline-1920");
  const buttons = [ko.voice.mic.label, ko.world.bubble.open, ko.inventory.title].map(name => page.getByRole("button", { name, exact: true }));
  const icons = await Promise.all(buttons.map(b => b.locator("svg").boundingBox()));
  expect(Math.max(...icons.map(b => b!.y)) - Math.min(...icons.map(b => b!.y))).toBeLessThanOrEqual(1);
  const labels = await Promise.all(buttons.map(b => b.locator("span").last().boundingBox()));
  expect(Math.max(...labels.map(b => b!.y)) - Math.min(...labels.map(b => b!.y))).toBeLessThanOrEqual(1);
});


test("a hall with its volume at zero can turn local sound back on", async ({ page }) => {
  await page.addInitScript(() => localStorage.setItem("loft.playback.hall.volume", "0"));
  await setup(page, false);
  const bar = page.locator("[data-mini-player]");
  await bar.getByRole("button", { name: ko.playback.mini.unmute }).tap();
  await expect(bar.getByRole("button", { name: ko.playback.mini.mute })).toHaveAttribute("aria-pressed", "false");
});
