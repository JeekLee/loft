import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import vm from "node:vm";

import { expect, test } from "./hermetic-fixtures";
import { gotoWorld } from "./support";

import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

// Real F5/F6/F7/F8 integration; external SFU port is fake (real RTP is measured separately).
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
test.skip(process.env.VITE_FEATURE_PERFORM !== "true", "F9 is opt-in until the M6 rollout");
test.use({ viewport: { width: 390, height: 844 }, launchOptions: { args: ["--use-fake-ui-for-media-stream", "--use-fake-device-for-media-stream", "--autoplay-policy=no-user-gesture-required"] } });
for (const width of [390, 1280]) test(`right-panel performer/listener talkback at ${width}px`, async ({
  page,
}) => {
  await page.setViewportSize({ width, height: 844 });
  await page.route("**/api/me", (route) => route.fulfill({ status: 401 }));
  await page.route("**/api/me/uploads", (route) =>
    route.fulfill({
      json: {
        items: [
          {
            id: "plain",
            title: "Test song",
            durationMs: 8000,
            sizeBytes: 1000,
            hasCover: false,
          },
        ],
        usedBytes: 1000,
        limitBytes: 200000000,
      },
    }),
  );
  let posted: unknown;
  await page.route("**/api/library/items/plain/enqueue", async (route) => {
    posted = route.request().postDataJSON();
    await route.fulfill({ status: 201, json: { id: "song" } });
  });
  await page.route("**/api/playback/items/song/media", (route) =>
    route.fulfill({
      json: {
        audioUrl: "/test.mp3",
        coverUrl: null,
        expiresAt: new Date(Date.now() + 3600000).toISOString(),
      },
    }),
  );
  const mp3 = accompaniment();
  await page.route("**/test.mp3", (route) => route.fulfill({ contentType: "audio/mpeg", body: mp3 }));
  await page.route("**/api/library", r => r.fulfill({ json: { folders: [], items: [{ id: "plain", source: "UPLOAD", uploadId: "plain", title: "Test song", artist: null, durationMs: 8000, artworkUrl: null, hasCover: false, playable: true, folderIds: [], folderAddedAt: {}, addedAt: "2026-11-07" }], limits: { maxItems: 1000 } } }));
  // The plain fixture also mounts the studio map (canvas, H2b prompt asserted below): wait for it, not just the dialog.
  await gotoWorld(page, { url: "/e2e/fixtures/perform.html", mapId: "studio" });
  await page.getByRole("tab", { name: ko.playback.add.bagTab }).click();
  await page.getByRole("button", { name: ko.playback.multiAdd.perform }).click();
  const calibration = page.getByRole("dialog", {
    name: ko.performCalibration.title,
  });
  await expect(calibration).toBeVisible();
  await calibration.getByRole("button", { name: ko.performCalibration.skip }).click();
  await expect(calibration.getByText(ko.performCalibration.estimate)).toBeVisible();
  await calibration.getByRole("button", { name: ko.common.close }).click();
  await expect.poll(() => posted).toEqual({ studioId: "room", perform: true });
  await expect(page.getByRole("dialog", { name: ko.playback.add.title })).toHaveCount(0);
  await page.evaluate(() => (globalThis as unknown as { __performFixture: { next(): void } }).__performFixture.next());
  await expect(page.getByText(ko.perform.turn)).toBeVisible();
  const beforeCanvas = (await page.locator("canvas").boundingBox())!;
  await page.evaluate(() =>
    (globalThis as unknown as { __performFixture: { stage(): void } }).__performFixture.stage(),
  );
  await expect(page.getByRole("region", { name: ko.perform.talkback.region })).toBeVisible();
  await expect(page.getByRole("switch")).toBeVisible();
  await expect
    .poll(() =>
      page.evaluate(() =>
        (globalThis as unknown as { __performFixture: { aligned(): boolean } }).__performFixture.aligned(),
      ),
    )
    .toBe(true);
  await expect.poll(() => page.evaluate(() =>
    (window as unknown as { __performFixture: { transport(): { published: number } } }).__performFixture.transport().published,
  )).toBe(1);
  expect((await page.getByRole("switch").locator("..").boundingBox())!.height).toBeGreaterThanOrEqual(40);
  // Stage controls live entirely in the panel; H2b retains its full canvas viewport.
  await expect
    .poll(() =>
      page.evaluate(
        () =>
          (globalThis as { __LOFT_E2E__?: { mapView?: () => { prompt: unknown } } }).__LOFT_E2E__?.mapView?.().prompt !=
          null,
      ),
    )
    .toBe(true);
  const talkbackBlock = (await page.getByRole("region", { name: ko.perform.talkback.region }).boundingBox())!;
  const singingCanvas = (await page.locator("canvas").boundingBox())!;
  expect(singingCanvas).toEqual(beforeCanvas);
  const panel = page.getByRole(width < 900 ? "dialog" : "complementary", { name: ko.shell.panelRegion });
  await expect(panel).toHaveRole(width < 900 ? "dialog" : "complementary");
  await expect(panel.getByRole("region", { name: ko.perform.talkback.region })).toBeVisible();
  expect(talkbackBlock.width).toBeLessThan(singingCanvas.width);

  await page.evaluate(() =>
    (globalThis as unknown as { __performFixture: { stage(id: string): void } }).__performFixture.stage("other"),
  );
  await expect.poll(() => page.evaluate(() =>
    (window as unknown as { __performFixture: { transport(): { unpublished: number } } }).__performFixture.transport().unpublished,
  )).toBe(1);
  // The performer turn opens the panel; switching to listener preserves disclosure.
  await expect(page.getByRole("button", { name: ko.shell.panelClose })).toBeVisible();
  await expect(panel.getByTestId("visualizer")).toBeVisible();
  await expect(panel.getByRole("switch")).toHaveCount(0);
  await expect(panel.getByText(ko.perform.status.singing.replace("{{name}}", "Me"))).toBeVisible();
  if (width < 900) await page.getByRole("button", { name: ko.shell.panelClose }).click();
  const talkback = page.getByRole("button", {
    name: ko.perform.talkback.button,
  });
  await expect(talkback).toBeVisible();
  await expect
    .poll(async () => (await page.locator("canvas").boundingBox())!.height)
    .toBe(singingCanvas.height);
  const box = (await talkback.boundingBox())!;
  expect(box.height).toBeGreaterThanOrEqual(40);
  await page.keyboard.down("t");
  await expect(talkback).toHaveAttribute("aria-pressed", "true");
  await page.keyboard.up("t");
  await expect(talkback).toHaveAttribute("aria-pressed", "false");
  await talkback.dispatchEvent("pointerdown", { button: 0 });
  await talkback.dispatchEvent("pointerup", { button: 0 });
  await expect
    .poll(() =>
      page.evaluate(() => (globalThis as unknown as { __performFixture: { sent: string[] } }).__performFixture.sent),
    )
    .toEqual(["talkbackHold", "talkbackHold", "talkbackHold", "talkbackHold"]);
  expect(await page.evaluate("document.documentElement.scrollWidth <= window.innerWidth")).toBe(true);
});

test.describe("touch-primary phone listener", () => {
  test.use({ hasTouch: true, isMobile: true });
  test("keeps the stage, disclosure and talkback reachable without publishing", async ({ page }) => {
    await page.route("**/api/me", route => route.fulfill({ status: 401 }));
    await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
    await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
    await page.route("**/api/playback/items/song/media", route => route.fulfill({ json: {
      audioUrl: "/touch.mp3", coverUrl: null, expiresAt: new Date(Date.now() + 3600000).toISOString(),
    } }));
    const mp3 = accompaniment();
    await page.route("**/touch.mp3", route => route.fulfill({ contentType: "audio/mpeg", body: mp3 }));
    await gotoWorld(page, { url: "/e2e/fixtures/perform.html?shell=studio", mapId: "studio" });
    await expect(page.locator(".game-shell")).toHaveAttribute("data-phone", "portrait");
    expect(await page.evaluate(() => matchMedia("(pointer: coarse)").matches)).toBe(true);
    await page.evaluate(() => (window as unknown as { __performFixture: { stage(id: string): void } }).__performFixture.stage("other"));
    await page.getByRole("button", { name: ko.shell.panelOpen }).tap();
    const panel = page.getByRole("dialog", { name: ko.shell.panelRegion });
    await expect(panel).toBeVisible();
    await expect(panel.getByTestId("visualizer")).toBeVisible();
    await expect(panel.getByText(ko.perform.status.singing.replace("{{name}}", "Me"))).toBeVisible();
    await expect(panel.getByRole("switch")).toHaveCount(0);
    await page.getByRole("button", { name: ko.shell.panelClose }).tap();
    await expect(page.getByRole("group", { name: ko.shell.panelRegion })).toBeVisible();
    const talkback = page.getByRole("button", { name: ko.perform.talkback.button });
    await expect(talkback).toBeVisible();
    await talkback.dispatchEvent("pointerdown", { button: 0, pointerType: "touch" });
    await expect(talkback).toHaveAttribute("aria-pressed", "true");
    await talkback.dispatchEvent("pointerup", { button: 0, pointerType: "touch" });
    await expect(talkback).toHaveAttribute("aria-pressed", "false");
    expect(await page.evaluate(() => (window as unknown as { __performFixture: { transport(): { published: number } } }).__performFixture.transport().published)).toBe(0);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  });
});

test.describe("phone alignment fallback notice", () => {
  test.use({ hasTouch: true, isMobile: true });
  test("shows precise decoder fallback in the collapsed mini player and expanded sheet", async ({ page }) => {
    await page.route("**/api/me", route => route.fulfill({ status: 401 }));
    await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
    await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
    await page.route("**/api/playback/items/song/media", route => route.fulfill({ json: {
      audioUrl: "/broken.mp3", coverUrl: null, expiresAt: new Date(Date.now() + 3600000).toISOString(),
    } }));
    await page.route("**/broken.mp3", route => route.fulfill({ contentType: "audio/mpeg", body: "invalid MP3" }));
    await gotoWorld(page, { url: "/e2e/fixtures/perform.html?shell=studio", mapId: "studio" });
    await expect(page.locator(".game-shell")).toBeVisible();
    expect(await page.evaluate(() => typeof AudioDecoder === "function" && typeof AudioWorkletNode === "function" && typeof (RTCRtpReceiver.prototype as { createEncodedStreams?: unknown }).createEncodedStreams === "function")).toBe(true);
    await page.evaluate(() => (window as unknown as { __performFixture: { stage(id: string): void } }).__performFixture.stage("other"));
    const mini = page.locator("[data-mini-player]");
    const notice = mini.getByRole("status");
    await expect(notice).toHaveText(ko.browserSupport.performListenUnavailable);
    await expect(notice).toBeVisible();
    const noticeBox = (await notice.boundingBox())!, miniBox = (await mini.boundingBox())!;
    expect(noticeBox.y).toBeGreaterThanOrEqual(miniBox.y);
    expect(noticeBox.y + noticeBox.height).toBeLessThanOrEqual(miniBox.y + miniBox.height);
    await page.getByRole("button", { name: ko.shell.panelOpen }).tap();
    await expect(page.getByRole("dialog", { name: ko.shell.panelRegion }).getByRole("status").filter({ hasText: ko.browserSupport.performListenUnavailable })).toBeVisible();
    expect(await page.evaluate(() => (window as unknown as { __performFixture: { transport(): { published: number } } }).__performFixture.transport().published)).toBe(0);
  });
});

for (const width of [1920, 412]) test(`studio performer and listener stage sanity at ${width}px`, async ({ page }) => {
  await page.setViewportSize({ width, height: 1080 });
  await page.route("**/api/me", route => route.fulfill({ status: 401 }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/playback/items/song/media", route => route.fulfill({ json: {
    audioUrl: "/sanity.mp3", coverUrl: null, expiresAt: new Date(Date.now() + 3600000).toISOString(),
  } }));
  const mp3 = accompaniment();
  await page.route("**/sanity.mp3", route => route.fulfill({ contentType: "audio/mpeg", body: mp3 }));
  await gotoWorld(page, { url: "/e2e/fixtures/perform.html?shell=studio", mapId: "studio" });
  await expect(page.locator("canvas")).toBeVisible();
  await page.evaluate(() => (window as unknown as { __performFixture: { stage(id?: string): void } }).__performFixture.stage());
  const panel = page.locator("[data-studio-panel]");
  const stage = panel.locator("[data-now-playing]");
  const talkback = panel.getByRole("region", { name: ko.perform.talkback.region });
  await expect(talkback).toBeVisible();
  await expect(stage.getByTestId("lp-art")).toBeVisible();
  await expect(stage.getByTestId("visualizer")).toBeVisible();
  await expect(panel.getByRole("tablist")).toBeVisible();
  const stageBox = (await stage.boundingBox())!, blockBox = (await talkback.boundingBox())!;
  const tabsBox = (await panel.getByRole("tablist").boundingBox())!;
  expect(blockBox.y).toBeGreaterThanOrEqual(stageBox.y + stageBox.height);
  expect(tabsBox.y).toBeGreaterThanOrEqual(blockBox.y + blockBox.height);
  expect((await talkback.getByRole("switch").locator("..").boundingBox())!.height).toBeGreaterThanOrEqual(44);
  console.log("U1 studio sanity", JSON.stringify({ width, stage: stageBox, talkback: blockBox, tabs: tabsBox }));
  await page.evaluate(() => (window as unknown as { __performFixture: { stage(id: string): void } }).__performFixture.stage("other"));
  await expect(talkback).toHaveCount(0);
  await expect(stage.getByTestId("visualizer")).toBeVisible();
  await expect(stage.getByTestId("lp-art")).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
