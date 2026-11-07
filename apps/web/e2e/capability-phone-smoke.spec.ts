import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import vm from "node:vm";
import { expect, test } from "./hermetic-fixtures";
import { capabilityEvidence } from "./capability-evidence";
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
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.goto("/e2e/fixtures/perform.html?shell=studio");
  await expect(page.locator(".game-shell")).toHaveAttribute("data-phone", "portrait");
  await page.getByRole("button", { name: ko.world.bubble.open }).click();
  await expect(page.getByRole("textbox", { name: ko.world.bubble.label })).toBeVisible();
  await page.getByRole("button", { name: ko.shell.panelOpen }).click();
  await expect(page.getByRole("button", { name: ko.shell.panelClose })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});

test("perform capability notice disables the mark while ordinary upload remains available", async ({ page }, info) => {
  await page.addInitScript(() => { if (globalThis.RTCRtpSender) Reflect.deleteProperty(globalThis.RTCRtpSender.prototype, "createEncodedStreams"); });
  await page.route("**/api/me", route => route.fulfill({ status: 401 }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.route("**/api/me/uploads", route => route.fulfill({ json: { items: [{ id: "lrc", title: "Test song", durationMs: 30000, sizeBytes: 1000, lyricsKind: "LRC", hasCover: false }], usedBytes: 1000, limitBytes: 200000000 } }));
  await page.route("**/api/library", route => route.fulfill({ json: { folders: [], items: [{ id: "lrc", source: "UPLOAD", uploadId: "lrc", title: "Test song", artist: null, durationMs: 30000, artworkUrl: null, hasCover: false, lyricsKind: "LRC", playable: true, folderIds: [], folderAddedAt: {}, addedAt: "2026-11-07" }], limits: { maxItems: 1000 } } }));
  await page.goto("/e2e/fixtures/perform.html");
  await page.getByRole("tab", { name: ko.playback.add.bagTab }).click();
  await expect(page.getByRole("checkbox")).toBeDisabled();
  await expect(page.getByText(ko.perform.phoneOnly)).toBeVisible();
  await expect(page.getByRole("button", { name: ko.playback.add.bagAdd.replace("{{title}}", "Test song") })).toBeEnabled();
  await capabilityEvidence(page, info, "perform-unavailable");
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
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/playback/items/song/media", route => route.fulfill({ json: {
    audioUrl: "/capability.mp3", coverUrl: null, lyricsKind: "LRC", lyrics: "[00:00]Test lyrics", expiresAt: new Date(Date.now() + 3600000).toISOString(),
  } }));
  const audio = mp3();
  await page.route("**/capability.mp3", route => route.fulfill({ contentType: "audio/mpeg", body: audio }));
  await page.goto("/e2e/fixtures/perform.html?shell=studio");
  // Open the collapsed sheet on phone; the desktop panel is already visible.
  await expect(page.locator(".game-shell")).toBeVisible();
  const open = page.getByRole("button", { name: ko.shell.panelOpen });
  if ((page.viewportSize()?.width ?? 1280) < 900) await open.click();
  await page.evaluate(() => (window as unknown as { __performFixture: Fixture }).__performFixture.stage("other"));
  const notice = page.getByRole("status").filter({ hasText: ko.browserSupport.performListenUnavailable });
  if (supported) await expect(notice).toHaveCount(0);
  else await expect(notice).toBeVisible();
  const player = () => page.evaluate(() => (window as unknown as { __performFixture: Fixture }).__performFixture.player());
  await expect.poll(player, { timeout: 15000 }).toMatch(/^(playing|blocked)$/);
  if (await player() === "blocked") {
    // The phone sheet makes map controls inert; close it to reach the unlock gesture.
    const close = page.getByRole("button", { name: ko.shell.panelClose });
    if (await close.isVisible()) await close.click();
    await page.getByRole("button", { name: ko.voice.startAudio }).click();
    if (await open.isVisible()) await open.click();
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
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.goto("/e2e/fixtures/perform.html?shell=studio");
  await expect(page.getByText(ko.browserSupport.voiceUnavailable)).toBeVisible();
  await expect(page.getByRole("button", { name: ko.voice.mic.label })).toHaveCount(0);
  for (const name of [ko.shell.emoteOpen, ko.world.bubble.open, ko.inventory.title]) {
    const control = page.getByRole("button", { name, exact: true });
    if (await control.count()) await expect(control).toBeInViewport({ ratio: 1 });
  }
  await capabilityEvidence(page, info, "voice-unavailable");
});
