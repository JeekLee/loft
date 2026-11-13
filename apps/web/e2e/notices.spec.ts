import { Facing } from "@loft/protocol";
import { mkdir } from "node:fs/promises";
import { expect, type Page, test } from "./hermetic-fixtures";
import { fakeWorld, freezeClock, gotoWorld, waitForPrompt } from "./support";
import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

type Bounds = { x: number; y: number; width: number; height: number };
type View = { camera: { zoom: number; scrollX: number; scrollY: number }; prompt: { x: number; y: number; text: string; bounds: Bounds } | null; avatars: { userId: string; x: number; y: number; labelBounds: Bounds }[] };
const view = (page: Page) => page.evaluate(() => (window as unknown as { __LOFT_E2E__: { mapView(): View } }).__LOFT_E2E__?.mapView?.());
// Evidence screenshots stay in the test output dir unless LOFT_E2E_SCREENS_DIR asks for a ledger (M21 T12).
const screens = () => process.env.LOFT_E2E_SCREENS_DIR ?? test.info().outputPath("screens");
/** `Toaster` TOAST_MS (shared/ui/toast): how long a global transient notice stays. */
const TOAST_MS = 2800;

async function start(page: Page, withOther = false) {
  await page.route("**/api/me", route => route.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", onboarding: "COMPLETE", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatarManifest.default } }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404, json: { code: "VOC-001" } }));
  const world = await fakeWorld(page, {
    snapshot: () => ({
      seq: 1n, selfUserId: "me", floor: { floorId: "2", number: 2, mapId: "floor-template" },
      presences: [{ userId: "me", displayName: "루나", tag: "1234", appearance: avatarManifest.default, x: 336, y: 112, facing: Facing.DOWN }, ...(withOther ? [{ userId: "other", displayName: "가람", tag: "5678", appearance: avatarManifest.default, x: 336, y: 192, facing: Facing.DOWN }] : [])],
    }),
  });
  // F03: first map + own avatar on the first-boot budget before the first prompt read.
  await gotoWorld(page, { mapId: "floor-template" });
  await waitForPrompt(page, ko.world.map.openPrompt);
  return {
    error: (code: string) => world.send({ body: { case: "error", value: { code } } }),
    moveOther: () => world.send({
      seq: 2n, scope: { worldId: "loft", floorId: "2" }, body: { case: "positionsBatch", value: {
        positions: [{ userId: "other", x: 336, y: 152, facing: Facing.DOWN, moving: true }],
      } },
    }),
  };
}

for (const [name, width, height] of [["desktop", 1920, 1080], ["phone", 412, 915]] as const) {
  test(`${name}: interaction and global notices never move the map`, async ({ page }) => {
    await page.setViewportSize({ width, height });
    await page.emulateMedia({ reducedMotion: "reduce" });
    // F02: the global notice is a toast on a real 2.8 s timer; its properties are read over several round trips.
    // Time flows normally for boot and the in-world pill, then stops before the toast so it cannot expire mid-read.
    const clock = await freezeClock(page);
    const { error } = await start(page);
    await mkdir(screens(), { recursive: true });
    const canvas = page.locator("canvas");
    const before = { canvas: await canvas.boundingBox(), camera: (await view(page)).camera };
    expect(Number.isFinite(before.camera.scrollX)).toBe(true);
    expect(Number.isFinite(before.camera.scrollY)).toBe(true);
    await page.screenshot({ path: `${screens()}/${name}-before-notice.png` });
    await page.keyboard.press("e");
    await waitForPrompt(page, ko.world.studio.error.empty);
    expect({ canvas: await canvas.boundingBox(), camera: (await view(page)).camera }).toEqual(before);
    const drawn = await view(page);
    const label = drawn.avatars.find(a => a.userId === "me")!.labelBounds;
    expect(drawn.prompt!.bounds.y).toBeGreaterThanOrEqual(label.y + label.height);
    expect(drawn.prompt!.bounds.y - (label.y + label.height)).toBeLessThan(160);
    await page.screenshot({ path: `${screens()}/${name}-after-empty-door-pill.png` });
    await clock.pause();
    error("WLD-004");
    const global = page.locator("[data-centre-notices] [data-global-notice]");
    await expect(global).toContainText(ko.world.error.tooFast);
    expect({ canvas: await canvas.boundingBox(), camera: (await view(page)).camera }).toEqual(before);
    const bounds = await global.boundingBox();
    expect(Math.abs(bounds!.x + bounds!.width / 2 - width / 2)).toBeLessThan(2);
    expect(Math.abs(bounds!.y + bounds!.height / 2 - height / 2)).toBeLessThan(2);
    expect(await global.evaluate(e => getComputedStyle(e).pointerEvents)).toBe("none");
    expect(await global.locator(".centre-notice").evaluate(e => getComputedStyle(e).animationName)).toBe("none");
    expect(await global.evaluate(e => { const b = e.getBoundingClientRect(); return document.elementFromPoint(b.x + 8, b.y + b.height / 2)?.tagName; })).toBe("CANVAS");
    await page.screenshot({ path: `${screens()}/${name}-after-centre-global.png` });
    error("WLD-003");
    await expect(global).toContainText(ko.world.error.chatInvalid);
    await expect(global.locator(".centre-notice")).toHaveCount(1);
    await expect(global).not.toContainText(ko.world.error.tooFast);
    // The replacing notice expires on its own lifetime (was: gone within 4 s of real time).
    await clock.runFor(TOAST_MS);
    await expect(global).toHaveCount(0);
    await page.clock.resume();
    await waitForPrompt(page, ko.world.map.openPrompt);
  });
}

type Samples = { frames: number; overlaps: number; maxDistance: number; travel: number };
for (const [zoom, width, height] of [[2, 412, 915], [3, 1920, 1080], [4, 3000, 1500]] as const) {
  for (const actor of ["self", "other"] as const) test(`feedback avoids moving ${actor} names at zoom ${zoom}`, async ({ page }) => {
    await page.setViewportSize({ width, height });
    const { moveOther } = await start(page, actor === "other");
    await expect.poll(async () => (await view(page))?.camera?.zoom).toBe(zoom);
    await page.keyboard.press("e");
    await waitForPrompt(page, ko.world.studio.error.empty);
    // F01: sample frames until the state under test is reached, not for a fixed 650 ms window (at low fps that window
    // held 3–5 frames and < 20 px of travel). The sampler starts first and records the pre-move position, then the
    // move is triggered (a remote move interpolates in 100 ms and was often over before a late sampler started).
    // It samples at least the old 650 ms and until > 5 prompt frames and > 20 px travel; 5 s (the default expect
    // budget) caps it, and the thresholds below are unchanged.
    await page.evaluate(({ text, actor }) => new Promise<void>(started => {
      const hook = (window as unknown as { __LOFT_E2E__: { mapView(): View } }).__LOFT_E2E__;
      const t0 = performance.now();
      const s = { frames: 0, overlaps: 0, maxDistance: 0, travel: 0 };
      let minY = Infinity;
      let maxY = -Infinity;
      (window as unknown as { __a1Samples: Promise<Samples> }).__a1Samples = new Promise<Samples>(done => {
        const tick = () => {
          const v = hook.mapView();
          if (v.prompt?.text === text) {
            s.frames++;
            const moving = v.avatars.find(a => a.userId === (actor === "self" ? "me" : "other"))!;
            minY = Math.min(minY, moving.y);
            maxY = Math.max(maxY, moving.y);
            s.travel = maxY - minY;
            const p = v.prompt.bounds;
            for (const a of v.avatars) {
              const b = a.labelBounds;
              if (p.x < b.x + b.width && p.x + p.width > b.x && p.y < b.y + b.height && p.y + p.height > b.y) s.overlaps++;
            }
            s.maxDistance = Math.max(s.maxDistance, Math.hypot(v.prompt.x + p.width / v.camera.zoom / 2 - 336, v.prompt.y - 112));
            if (s.frames === 1) started();
          }
          const elapsed = performance.now() - t0;
          if ((elapsed >= 650 && s.frames > 5 && s.travel > 20) || elapsed >= 5_000) { started(); done(s); }
          else requestAnimationFrame(tick);
        };
        requestAnimationFrame(tick);
      });
    }), { text: ko.world.studio.error.empty, actor });
    if (actor === "self") await page.keyboard.down("ArrowDown");
    else moveOther();
    const samples = await page.evaluate(() => (window as unknown as { __a1Samples: Promise<Samples> }).__a1Samples);
    if (actor === "self") await page.keyboard.up("ArrowDown");
    expect(samples.frames).toBeGreaterThan(5);
    expect(samples.travel).toBeGreaterThan(20);
    expect(samples.overlaps).toBe(0);
    expect(samples.maxDistance).toBeLessThan(48);
    if (actor === "other") {
      await mkdir(screens(), { recursive: true });
      await page.screenshot({ path: `${screens()}/fix-round1-moving-other-zoom-${zoom}.png` });
    }
  });
}
