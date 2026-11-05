import { panelText } from "../shell";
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
for (const [width, height] of [[1920,1080], [1366,768], [1024,768], [390,844]] as const) {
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
    if (width < 900 && uiV2 && await page.getByRole("button", { name: panelText("open") }).count()) await page.getByRole("button", { name: panelText("open") }).click();
    if (scene === "studio") {
      const talkback = page.getByRole("button", { name: ko.perform.talkback.button });
      await talkback.scrollIntoViewIfNeeded();
      await expect(talkback).toBeVisible();
    }
    if (scene === "perform") await expect(page.getByRole("complementary").getByRole("region", { name: ko.perform.lyrics.region })).toBeVisible();
    if (uiV2 && (scene === "studio" || scene === "perform")) {
      const panel = page.locator("[data-shell-panel]");
      const controls = panel.locator("button");
      const measured = [];
      for (const control of await controls.all()) {
        if (!await control.isVisible()) continue;
        const box = await control.boundingBox();
        expect(box!.height).toBeGreaterThanOrEqual(44);
        expect(box!.width).toBeGreaterThanOrEqual(44);
        measured.push({ name: await control.getAttribute("aria-label") ?? await control.textContent(), width: box!.width, height: box!.height });
      }
      console.log("A2 panel targets", JSON.stringify({ scene, width, controls: measured }));
    }
    await page.screenshot({ path: `${evidence}/${uiV2 ? "on" : "off"}-${scene}-open-${width}.png` });
    if (uiV2) {
      await page.getByRole("button", { name: panelText("close") }).click();
      await expect(page.getByRole("complementary")).toHaveCount(0);
      await page.screenshot({ path: `${evidence}/on-${scene}-collapsed-${width}.png` });
    }
  });
}

for (const [width, height] of [[390,844],[900,768],[1024,768],[1366,768],[1920,1080]] as const) for (const scene of ["hall", "studio"]) test(`safe boundary ${scene} ${width}`, async ({ page }) => {
  test.skip(!test.info().config.metadata.uiV2, "v2 geometry");
  await page.setViewportSize({ width, height });
  await page.route("**/api/me", route => route.fulfill({ status: 401 }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.goto(`/e2e/fixtures/perform.html?shell=${scene}`);
  await expect(page.locator("canvas")).toBeVisible();
  if (width < 900) await page.getByRole("button", { name: panelText("open") }).click();
  for (const open of [true, false]) {
    if (!open) await page.getByRole("button", { name: panelText("close") }).click();
    for (const [x,y, prompt] of (scene === "hall" ? [[400,165,true], [400,240,false], [400,184,true]] : [[240,96,false],[208,80,true],[48,232,true]]) as [number,number,boolean][]) {
      await page.evaluate(([x,y]) => (globalThis as unknown as { __performFixture: { boundary(x: number,y: number): void } }).__performFixture.boundary(x!,y!), [x,y]);
      await expect.poll(() => page.evaluate(([x,y]) => {
        const h = (globalThis as unknown as { __LOFT_E2E__?: { mapToClient(x: number,y: number): {x:number;y:number}; mapView(): {camera:{zoom:number;viewport:{x:number;y:number;width:number;height:number}};prompt: {bounds:{x:number;y:number;width:number;height:number}}|null;avatars:{x:number;y:number}[]} } }).__LOFT_E2E__;
        if (!h) return false;
        const v=h.mapView(), p=h.mapToClient(x!,y!), r=v.camera?.viewport, z=v.camera?.zoom;
        if (!r || !z || !v.avatars.some(a=>Math.abs(a.x-x!)<1 && Math.abs(a.y-y!)<1)) return false;
        return p.x-12*z>=r.x && p.x+12*z<=r.x+r.width && p.y-24*z>=r.y && p.y<=r.y+r.height;
      },[x,y])).toBe(true);
      if (prompt) await expect.poll(() => page.evaluate(() => {
        const v=(globalThis as unknown as {__LOFT_E2E__?:{mapView():{camera:{viewport:{x:number;y:number;width:number;height:number}};prompt:{bounds:{x:number;y:number;width:number;height:number}}|null}}}).__LOFT_E2E__?.mapView();
        const b=v?.prompt?.bounds,r=v?.camera.viewport;
        return !!b && !!r && b.x>=r.x && b.y>=r.y && b.x+b.width<=r.x+r.width && b.y+b.height<=r.y+r.height;
      })).toBe(true);
    }
    const panel = open ? await page.locator("[data-shell-panel]").boundingBox() : null;
    const bar = await page.locator("[data-shell-controls]").boundingBox();
    if (panel) expect(width < 900 ? panel.y + panel.height : bar!.x+bar!.width).toBeLessThanOrEqual(width < 900 ? bar!.y : panel.x);
    for (const button of await page.locator(".quick-bar-row button").all()) {
      await button.focus();
      const target = (await button.boundingBox())!;
      expect(target.x).toBeGreaterThanOrEqual(bar!.x);
      expect(target.x + target.width, await button.getAttribute("aria-label") ?? await button.textContent() ?? undefined).toBeLessThanOrEqual(bar!.x + bar!.width);
    }
  }
});
