import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import vm from "node:vm";
import { expect, test } from "@playwright/test";
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };
function accompaniment() {
  const require = createRequire(import.meta.url);
  const sandbox = vm.createContext({});
  vm.runInContext(readFileSync(require.resolve("lamejs/lame.all.js"), "utf8"), sandbox);
  const encoder = vm.runInContext("new lamejs.Mp3Encoder(1, 48000, 128)", sandbox) as {
    encodeBuffer(samples: Int16Array): Int8Array;
    flush(): Int8Array;
  };
  const samples = new Int16Array(48000 * 8);
  for (let i = 0; i < samples.length; i++) samples[i] = Math.round(1000 * Math.sin((2 * Math.PI * 440 * i) / 48000));
  const chunks: Buffer[] = [];
  for (let i = 0; i < samples.length; i += 1152)
    chunks.push(Buffer.from(encoder.encodeBuffer(samples.subarray(i, i + 1152))));
  chunks.push(Buffer.from(encoder.flush()));
  return Buffer.concat(chunks);
}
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


const evidence = process.env.A2_EVIDENCE_PATH;
test.skip(!evidence, "Manual A2 screenshot matrix");
test.use({ launchOptions: { args: ["--use-fake-ui-for-media-stream", "--use-fake-device-for-media-stream", "--autoplay-policy=no-user-gesture-required"] } });
for (const [width, height] of [[1920,1080], [1366,768], [390,844]] as const) {
  for (const scene of ["hall", "corridor", "studio", "perform"]) test(`${scene} ${width}`, async ({ page }) => {
    test.skip(!test.info().config.metadata.uiV2 && (scene !== "hall" || width !== 1920), "Flag-off hall reference only");
    await page.setViewportSize({ width, height });
    await page.route("**/api/me", route => route.fulfill({ status: 401 }));
    await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
    await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
    await page.route("**/api/playback/items/*/media", route => route.fulfill({ json: { audioUrl: "/test.mp3", coverUrl: null, lyricsKind: "LRC", lyrics: "[00:00]함께 부르는 노래\n[00:05]오늘도 Loft에서\n[00:10]다음 줄", expiresAt: new Date(Date.now()+3600000).toISOString() } }));
    const mp3 = accompaniment();
    await page.route("**/test.mp3", route => route.fulfill({ contentType: "audio/mpeg", body: mp3 }));
    await page.route("https://www.youtube.com/iframe_api", route => route.fulfill({ contentType: "text/javascript", body: FAKE_YT }));
    await page.goto(`/e2e/fixtures/perform.html?shell=${scene}`);
    await expect(page.locator("canvas")).toBeVisible();
    await expect.poll(() => page.evaluate(() => (globalThis as unknown as { __LOFT_E2E__?: { mapStats(): { frames: number } } }).__LOFT_E2E__?.mapStats().frames ?? 0)).toBeGreaterThan(5);
    if (scene === "hall") await page.evaluate(() => (globalThis as unknown as { __performFixture: { playHall(): void } }).__performFixture.playHall());
    if (scene === "perform") await page.evaluate(() => (globalThis as unknown as { __performFixture: { stage(): void } }).__performFixture.stage());
    const uiV2 = test.info().config.metadata.uiV2;
    if (width < 900 && uiV2 && await page.getByRole("button", { name: ko.world.panel.open }).count()) await page.getByRole("button", { name: ko.world.panel.open }).click();
    if (scene === "studio") {
      const talkback = page.getByRole("button", { name: ko.perform.talkback.button });
      await talkback.scrollIntoViewIfNeeded();
      await expect(talkback).toBeVisible();
    }
    if (scene === "perform") await expect(page.getByRole("complementary").getByRole("region", { name: ko.perform.lyrics.region })).toBeVisible();
    await page.screenshot({ path: `${evidence}/${uiV2 ? "on" : "off"}-${scene}-open-${width}.png` });
    if (uiV2 && (scene === "hall" || scene === "corridor")) {
      await page.getByRole("button", { name: ko.world.panel.close }).click();
      await expect(page.getByRole("complementary")).toHaveCount(0);
      await page.screenshot({ path: `${evidence}/on-${scene}-collapsed-${width}.png` });
    }
  });
}
