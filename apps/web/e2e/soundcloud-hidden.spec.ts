/// <reference lib="dom" />
import { ClientMessageSchema, create, Facing, fromBinary, PlaybackSource, PlaybackStateSchema, ServerMessageSchema, StudioKind, toBinary } from "@loft/protocol";
import { expect, test, type Page } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { mockSoundCloud } from "./soundcloud";
import { answerPing, gotoFixture, gotoWorld } from "./support";

if (process.env.LOFT_SC_REAL_WIDGET) test.use({ launchOptions: { args: ["--autoplay-policy=no-user-gesture-required"] } });
async function setup(page: Page, studio: boolean, real = false) {
  await page.route("**/api/me", r => r.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatar.default, onboarding: "COMPLETE" } }));
  await page.route("**/api/me/blocks", r => r.fulfill({ json: [] }));
  await page.route("**/api/me/studio", r => r.fulfill({ json: { studio: null, application: null } }));
  await page.route("**/api/voice/token", r => r.fulfill({ status: 404 }));
  await page.route("https://i1.sndcdn.com/loft-fixture.svg", r => r.fulfill({ contentType: "image/svg+xml", body: '<svg xmlns="http://www.w3.org/2000/svg" width="96" height="96"><rect width="96" height="96" fill="#8b5cf6"/><circle cx="48" cy="48" r="30" fill="#22162e"/><circle cx="48" cy="48" r="8" fill="#ee719f"/></svg>' }));
  if (!real) await mockSoundCloud(page);
  else await page.route("https://w.soundcloud.com/player/api.js", async route => {
    const response = await route.fetch({ timeout: 20000 });
    // Observe documented events from the actual SDK before the product binds READY/play.
    await route.fulfill({ response, body: `${await response.text()}\n;(() => {
      window.__scProof = { plays: 0, progress: 0 };
      const original = window.SC.Widget, seen = new WeakSet();
      window.SC.Widget = Object.assign(function(frame) {
        const widget = original(frame);
        if (!seen.has(frame)) {
          seen.add(frame);
          widget.bind(original.Events.PLAY, () => window.__scProof.plays++);
          widget.bind(original.Events.PLAY_PROGRESS, () => window.__scProof.progress++);
        }
        return widget;
      }, original);
    })();` });
  });
  const room = { studioId: "room", name: "공개 작업실 1", ownerUserId: "", locked: false, floorId: "1", slot: 1, kind: StudioKind.PUBLIC };
  const scope = { worldId: "loft", floorId: studio ? "" : "1", studioId: studio ? "room" : "" };
  const state = create(PlaybackStateSchema, { channelId: studio ? "studio:room" : "hall", version: 1n, nowPlaying: {
    item: { itemId: "song", source: PlaybackSource.SOUNDCLOUD, sourceRef: real ? "579996300" : "293", sourceUrl: "https://soundcloud.com/forss/flickermood", title: "Forss - Flickermood", thumbnailUrl: "https://i1.sndcdn.com/loft-fixture.svg", durationMs: 213000, addedByName: "루나", addedByUserId: "me" }, startedAtServerMs: BigInt(Date.now() - 30000), delayMs: 500,
  } });
  await page.routeWebSocket(/\/ws$/, ws => {
    const send = (body: Parameters<typeof create<typeof ServerMessageSchema>>[1]) => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, body))));
    ws.onMessage(data => {
      if (typeof data === "string" || answerPing(ws, data)) return;
      const body = fromBinary(ClientMessageSchema, new Uint8Array(data)).body;
      if (body.case === "joinWorld") {
        const snapshot = { seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: studio ? "studio" : "hall-1f" }, studio: studio ? room : undefined,
          presences: [{ userId: "me", displayName: "루나", tag: "1234", x: 208, y: 200, facing: Facing.DOWN, appearance: avatar.default }] };
        send({ scope, body: studio ? { case: "studioEntered", value: { studio: room, snapshot } } : { case: "snapshot", value: snapshot } });
      }
      if (body.case === "joinWorld" || body.case === "requestPlayback") send({ scope, body: { case: "playbackState", value: state } });
    });
  });
  await gotoWorld(page, { mapId: studio ? "studio" : "hall-1f" });
}
async function hiddenEngine(page: Page) {
  const frame = page.locator('iframe[src*="w.soundcloud.com"]');
  await expect(frame).toHaveCount(1);
  await expect(frame).toHaveAttribute("aria-hidden", "true"); await expect(frame).toHaveAttribute("tabindex", "-1");
  await expect(frame).toHaveCSS("pointer-events", "none"); await expect(frame).toHaveCSS("opacity", "0");
  await expect(frame).not.toHaveCSS("display", "none"); await expect(frame).toHaveCSS("visibility", "visible");
  expect(await frame.evaluate(el => {
    const r = el.getBoundingClientRect(), hit = document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2);
    return { width: r.width, height: r.height, hitIsFrame: hit === el, hitExists: hit !== null };
  })).toEqual({ width: 320, height: 166, hitIsFrame: false, hitExists: true });
  return frame;
}
/**
 * The widget's position in ms, or -1 when the page has no widget yet or the widget did not answer within 1 s (a
 * deadline on one request, not a wait: callers poll). The hermetic fake answers synchronously.
 */
async function position(page: Page) {
  return page.evaluate(() => new Promise<number>(resolve => {
    const api = (window as unknown as { SC?: { Widget(frame: HTMLIFrameElement): { getPosition(cb: (ms: number) => void): void } } }).SC;
    const frame = document.querySelector<HTMLIFrameElement>('iframe[src*="w.soundcloud.com"]');
    if (!api || !frame) { resolve(-1); return; }
    const timer = setTimeout(() => resolve(-1), 1000);
    const fixture = (window as unknown as { __scWidgets?: { frame: HTMLIFrameElement; getPosition(cb: (ms: number) => void): void }[] }).__scWidgets?.find(widget => widget.frame === frame);
    (fixture ?? api.Widget(frame)).getPosition(ms => { clearTimeout(timer); resolve(ms); });
  }));
}
/** A baseline position the widget actually answered (a -1 "no answer" baseline would make `> first + 500` vacuous). */
async function answeredPosition(page: Page) {
  // Return the answer the poll saw: a second call could time out (-1) on the real-network opt-in (review-A4 M2).
  let answered = -1;
  await expect.poll(async () => (answered = await position(page)), { message: "SoundCloud widget answers getPosition" }).toBeGreaterThanOrEqual(0);
  return answered;
}
for (const phone of [false, true]) for (const studio of [false, true]) test(`hidden engine and Loft metadata ${phone ? "phone" : "desktop"} ${studio ? "studio" : "hall"}`, async ({ page }, testInfo) => {
  const engine = testInfo.project.name;
  await page.setViewportSize(phone ? { width: 390, height: 844 } : { width: 1440, height: 1000 });
  await setup(page, studio);
  const frame = await hiddenEngine(page), original = await frame.elementHandle();
  await expect.poll(() => page.evaluate(() => (window as unknown as { __scWidgets: { playing: boolean }[] }).__scWidgets?.[0]?.playing)).toBe(true);
  const first = await answeredPosition(page); await expect.poll(() => position(page)).toBeGreaterThan(first + 500);
  const evidence = process.env.LOFT_I3_EVIDENCE;
  if (phone) {
    const mini = page.locator("[data-mini-player]");
    const credit = mini.getByRole("link", { name: ko.playback.soundcloud.listen });
    await expect(credit).toBeVisible(); await expect(credit.locator("svg")).toHaveCount(1);
    await expect(credit.locator("[data-soundcloud-credit-label]")).toBeHidden();
    await expect(credit).toHaveAttribute("title", ko.playback.soundcloud.listen);
    const target = (await credit.boundingBox())!;
    expect(target.width).toBeGreaterThanOrEqual(44); expect(target.height).toBeGreaterThanOrEqual(44);
    await expect(credit).toHaveAttribute("href", "https://soundcloud.com/forss/flickermood");
    await expect(mini.locator("img")).toHaveCSS("image-rendering", "auto");
    if (evidence) await page.screenshot({ path: `${evidence}/${engine}-phone-${studio ? "studio" : "hall"}-mini.png` });
    await page.getByRole("button", { name: ko.shell.panelOpen, exact: true }).click();
  }
  const card = page.locator("[data-now-playing] [data-soundcloud-card]");
  await expect(card).toBeVisible(); await expect(card).toContainText("Flickermood"); await expect(card).toContainText("Forss");
  const attribution = card.getByRole("link", { name: ko.playback.soundcloud.listen });
  await expect(attribution).toBeVisible();
  if (phone) await expect(attribution.locator("[data-soundcloud-credit-label]")).toBeHidden();
  else await expect(attribution.locator("[data-soundcloud-credit-label]")).toBeVisible();
  await expect(page.locator("[data-now-playing] progress")).toHaveAttribute("value", /[1-9]/);
  await hiddenEngine(page); expect(await original!.evaluate(el => el.isConnected)).toBe(true);
  await expect.poll(() => page.evaluate(() => navigator.mediaSession?.metadata?.artist)).toBe("Forss");
  if (evidence) await page.screenshot({ path: `${evidence}/${engine}-${phone ? "phone" : "desktop"}-${studio ? "studio" : "hall"}-now-playing.png` });
});

test("external Chromium: real SoundCloud PLAY and progress survive a clipped full-size iframe", async ({ page, browserName }) => {
  test.skip(!process.env.LOFT_SC_REAL_WIDGET || browserName !== "chromium", "opt-in actual SoundCloud network check");
  // Local budgets (unchanged): this opt-in check loads and plays the real SoundCloud widget over the network, so its
  // waits track real CDN/streaming time, not hermetic readiness.
  test.setTimeout(90000);
  await setup(page, true, true); await hiddenEngine(page);
  await expect.poll(() => page.evaluate(() => (window as unknown as { __scProof?: { plays: number; progress: number } }).__scProof), { timeout: 60000 }).toMatchObject({ plays: expect.any(Number), progress: expect.any(Number) });
  await expect.poll(() => page.evaluate(() => (window as unknown as { __scProof: { plays: number; progress: number } }).__scProof.plays), { timeout: 60000 }).toBeGreaterThan(0);
  await expect.poll(() => page.evaluate(() => (window as unknown as { __scProof: { plays: number; progress: number } }).__scProof.progress), { timeout: 60000 }).toBeGreaterThan(2);
  const first = await answeredPosition(page); await expect.poll(() => position(page), { timeout: 15000 }).toBeGreaterThan(first + 500);
  await page.getByRole("button", { name: ko.shell.panelClose, exact: true }).click();
  await hiddenEngine(page);
  const collapsed = await answeredPosition(page);
  await expect.poll(() => position(page), { timeout: 15000 }).toBeGreaterThan(collapsed + 500);
  console.log("actual hidden SoundCloud proof", await page.evaluate(() => (window as unknown as { __scProof: unknown }).__scProof));
});

for (const width of [375, 390, 430]) test(`compact attribution fits mini, expanded and preview at ${width}px`, async ({ page }) => {
  await page.setViewportSize({ width, height: 844 });
  await setup(page, true);
  const assertCompact = async (container: ReturnType<Page["locator"]>) => {
    const credit = container.getByRole("link", { name: ko.playback.soundcloud.listen });
    await expect(credit).toBeVisible();
    await expect(credit.locator("[data-soundcloud-credit-label]")).toBeHidden();
    await expect(credit).toHaveAttribute("title", ko.playback.soundcloud.listen);
    await expect(credit).toHaveAttribute("target", "_blank");
    await expect(credit).toHaveAttribute("rel", "noopener noreferrer");
    const box = (await credit.boundingBox())!;
    expect(box.width).toBeGreaterThanOrEqual(44); expect(box.height).toBeGreaterThanOrEqual(44);
    expect(box.x).toBeGreaterThanOrEqual(0); expect(box.x + box.width).toBeLessThanOrEqual(width);
    expect(await credit.evaluate(el => { const r = el.getBoundingClientRect(); return el.contains(document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2)); })).toBe(true);
  };
  await assertCompact(page.locator("[data-mini-player]"));
  await page.getByRole("button", { name: ko.shell.panelOpen, exact: true }).click();
  await assertCompact(page.locator("[data-now-playing] [data-soundcloud-card]"));
  await gotoFixture(page, "/e2e/fixtures/perform.html");
  await page.getByRole("tab", { name: ko.playback.add.linkTab }).click();
  await page.getByRole("textbox", { name: ko.playback.soundcloud.label }).fill("https://soundcloud.com/forss/flickermood");
  await assertCompact(page.locator("[data-soundcloud-card]"));
});
