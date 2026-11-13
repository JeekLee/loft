import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import vm from "node:vm";
import { expect, test } from "./hermetic-fixtures";
import { capabilityEvidence } from "./capability-evidence";
import { gotoFixture, gotoWorld } from "./support";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

type Fixture = { stage(id: string): void; aligned(): boolean; player(): string };
function mp3() {
  const sandbox = vm.createContext({});
  vm.runInContext(readFileSync(createRequire(import.meta.url).resolve("lamejs/lame.all.js"), "utf8"), sandbox);
  const encoder = vm.runInContext("new lamejs.Mp3Encoder(1, 48000, 128)", sandbox) as { encodeBuffer(pcm: Int16Array): Int8Array; flush(): Int8Array };
  const chunks: Buffer[] = [];
  for (let i = 0; i < 48000 * 30; i += 1152) chunks.push(Buffer.from(encoder.encodeBuffer(new Int16Array(1152))));
  chunks.push(Buffer.from(encoder.flush()));
  return Buffer.concat(chunks);
}

test("phone shell keeps composer and panel reachable", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.route("**/api/me", route => route.fulfill({ status: 401 }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  await gotoWorld(page, { url: "/e2e/fixtures/perform.html?shell=studio", mapId: "studio" });
  await expect(page.locator(".game-shell")).toHaveAttribute("data-phone", "portrait");
  await page.getByRole("button", { name: ko.world.bubble.open }).click();
  await expect(page.getByRole("textbox", { name: ko.world.bubble.label })).toBeVisible();
  await page.getByRole("button", { name: ko.shell.panelOpen }).click();
  await expect(page.getByRole("button", { name: ko.shell.panelClose })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});

test.describe("touch-primary perform capability", () => {
  test.use({ hasTouch: true });
  test("perform capability notice disables the per-row action while ordinary upload remains available", async ({ page }, info) => {
    await page.addInitScript(() => { if (globalThis.RTCRtpSender) Reflect.deleteProperty(globalThis.RTCRtpSender.prototype, "createEncodedStreams"); });
    await page.route("**/api/me", route => route.fulfill({ status: 401 }));
    await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
    await page.route("**/api/me/uploads", route => route.fulfill({ json: { items: [{ id: "plain", title: "Test song", durationMs: 30000, sizeBytes: 1000, hasCover: false }], usedBytes: 1000, limitBytes: 200000000 } }));
    await page.route("**/api/library", route => route.fulfill({ json: { folders: [], items: [{ id: "plain", source: "UPLOAD", uploadId: "plain", title: "Test song", artist: null, durationMs: 30000, artworkUrl: null, hasCover: false, playable: true, folderIds: [], folderAddedAt: {}, addedAt: "2026-11-07" }], limits: { maxItems: 1000 } } }));
    let posted: unknown;
    let singleRequests = 0;
    await page.route("**/api/library/items/enqueue-batch", route => {
      posted = route.request().postDataJSON();
      return route.fulfill({ json: { added: [{ itemId: "plain" }], skipped: [] } });
    });
    await page.route("**/api/library/items/plain/enqueue", route => {
      singleRequests++;
      posted = route.request().postDataJSON();
      return route.fulfill({ json: {} });
    });
    await gotoFixture(page, "/e2e/fixtures/perform.html");
    expect(await page.evaluate(() => matchMedia("(pointer: coarse)").matches && !matchMedia("(any-pointer: fine)").matches)).toBe(true);
    await page.getByRole("tab", { name: ko.playback.add.bagTab }).click();
    const row = page.getByRole("list", { name: ko.library.songs }).getByRole("listitem");
    await expect(row.getByText(ko.perform.phoneOnly)).toBeVisible();
      await expect(row.getByRole("button", { name: ko.playback.multiAdd.perform })).toBeDisabled();
      const selection = row.getByRole("checkbox", { name: "Test song", exact: true });
      await expect(selection).toBeEnabled();
      await capabilityEvidence(page, info, "perform-unavailable");
      await selection.check();
      const submit = page.getByRole("button", { name: ko.playback.multiAdd.submit.replace("{{count}}", "1"), exact: true });
      await expect(submit).toBeEnabled();
      await submit.click();
      await expect.poll(() => posted).toEqual({ studioId: "room", target: "QUEUE", itemIds: ["plain"] });
      expect(singleRequests).toBe(0);
      await expect(page.getByRole("dialog")).toHaveCount(0);

  });
});

for (const supported of [false, true]) test(supported
  ? "script-transform-only listener supports aligned playback without a notice"
  : "missing listen transform keeps normal mp3 and voice fallback with a notice", async ({ page }, info) => {
  await page.addInitScript((enabled) => {
    for (const api of [globalThis.RTCRtpSender, globalThis.RTCRtpReceiver])
      if (api) Reflect.deleteProperty(api.prototype, "createEncodedStreams");
    if (enabled) Object.defineProperty(globalThis, "RTCRtpScriptTransform", { configurable: true, value: function () {} });
    else Reflect.deleteProperty(globalThis, "RTCRtpScriptTransform");
  }, supported);
  await page.route("**/api/me", route => route.fulfill({ status: 401 }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/playback/items/song/media", route => route.fulfill({ json: {
    audioUrl: "/capability.mp3", coverUrl: null, expiresAt: new Date(Date.now() + 3600000).toISOString(),
  } }));
  const audio = mp3();
  await page.route("**/capability.mp3", route => route.fulfill({ contentType: "audio/mpeg", body: audio }));
  await gotoWorld(page, { url: "/e2e/fixtures/perform.html?shell=studio", mapId: "studio" });
  // Open the collapsed sheet on phone; the desktop panel is already visible.
  await expect(page.locator(".game-shell")).toBeVisible();
  const open = page.getByRole("button", { name: ko.shell.panelOpen });
  const phone = (page.viewportSize()?.width ?? 1280) < 900;
  if (phone) await open.click();
  await page.evaluate(() => (window as unknown as { __performFixture: Fixture }).__performFixture.stage("other"));
  const notice = page.getByRole("status").filter({ hasText: ko.browserSupport.performListenUnavailable });
  if (supported) await expect(notice).toHaveCount(0);
  else await expect(notice).toBeVisible();
  const player = () => page.evaluate(() => (window as unknown as { __performFixture: Fixture }).__performFixture.player());
  // Default budget: stage → playing/blocked (500 ms start lead + fetching and decoding the 30 s mp3) measured at 4 slow
  // cores (M21 A3 fix1, `player-settle-ms`): n=50 incl. the forced-blocked branch, max 737 ms, so the 5 s default
  // keeps a >6× margin — the former ad-hoc 15 s had no basis.
  const staged = Date.now();
  let settled = "";
  await expect.poll(async () => (settled = await player())).toMatch(/^(playing|blocked)$/);
  info.annotations.push({ type: "player-settle-ms", description: String(Date.now() - staged) }, { type: "player-branch", description: settled });
  if (settled === "blocked") {
    // The panel (phone sheet, desktop side panel) is open here; close it to reach the unlock gesture (the phone
    // sheet makes map controls inert).
    await page.getByRole("button", { name: ko.shell.panelClose }).click();
    // Closing the panel is also an unlock gesture: playback may start on its own and remove the button. Decide from
    // observable state, not a timed click: either the player is playing or the unlock button is there to press.
    const startAudio = page.getByRole("button", { name: ko.voice.startAudio });
    let unlock = "pending";
    await expect.poll(async () => (unlock = await player() === "playing" ? "playing" : await startAudio.isVisible() ? "button" : "pending"), { message: "playing or the start-audio button" }).not.toBe("pending");
    info.annotations.push({ type: "player-unlock", description: unlock });
    // A click that loses the race (playback started and removed the button mid-click) is fine; the poll below judges.
    // No actionTimeout is configured, so bound the click itself: a pill that unmounts before it is actionable would
    // otherwise hold the click until the 30 s test timeout (M21 rereview-A3 N1). 5 s = the default expect budget.
    if (unlock === "button") await startAudio.click({ timeout: 5_000 }).catch(() => {});
    await open.click();
  }
  await expect.poll(player).toBe("playing");
  await expect.poll(() => page.evaluate(() => (window as unknown as { __performFixture: Fixture }).__performFixture.aligned())).toBe(supported);
  const capability = await page.evaluate(async () => {
    const modulePath = "/src/shared/lib/browser-support.ts";
    return (await import(modulePath)).detectBrowserSupport(globalThis).performListen;
  });
  expect(capability.supported).toBe(supported);
  expect(capability.path).toBe(supported ? "script-transform" : null);
  await capabilityEvidence(page, info, supported ? "perform-listen-script" : "perform-listen-fallback");
});

test("missing voice APIs show a notice in the mic controls", async ({ page }, info) => {
  await page.addInitScript(() => { Reflect.deleteProperty(globalThis, "RTCPeerConnection"); });
  await page.route("**/api/me", route => route.fulfill({ status: 401 }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  await gotoWorld(page, { url: "/e2e/fixtures/perform.html?shell=studio", mapId: "studio" });
  await expect(page.getByText(ko.browserSupport.voiceUnavailable)).toBeVisible();
  await expect(page.getByRole("button", { name: ko.voice.mic.label })).toHaveCount(0);
  for (const name of [ko.shell.emoteOpen, ko.world.bubble.open, ko.inventory.title]) {
    const control = page.getByRole("button", { name, exact: true });
    if (await control.count()) await expect(control).toBeInViewport({ ratio: 1 });
  }
  await capabilityEvidence(page, info, "voice-unavailable");
});
