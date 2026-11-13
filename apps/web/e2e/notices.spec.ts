import { ClientMessageSchema, create, Facing, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { mkdir } from "node:fs/promises";
import { expect, type Page, test } from "./hermetic-fixtures";
import { answerPing } from "./pong";
import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

type Bounds = { x: number; y: number; width: number; height: number };
type View = { camera: { zoom: number; scrollX: number; scrollY: number }; prompt: { x: number; y: number; text: string; bounds: Bounds } | null; avatars: { userId: string; x: number; y: number; labelBounds: Bounds }[] };
const view = (page: Page) => page.evaluate(() => (window as unknown as { __LOFT_E2E__: { mapView(): View } }).__LOFT_E2E__?.mapView?.());
// Evidence screenshots stay in the test output dir unless LOFT_E2E_SCREENS_DIR asks for a ledger (M21 T12).
const screens = () => process.env.LOFT_E2E_SCREENS_DIR ?? test.info().outputPath("screens");

async function start(page: Page, withOther = false) {
  let moveOther = () => {};
  let error: (code: string) => void = () => {};
  await page.route("**/api/me", route => route.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", onboarding: "COMPLETE", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatarManifest.default } }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404, json: { code: "VOC-001" } }));
  await page.routeWebSocket(/\/ws$/, ws => {
    moveOther = () => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, {
      seq: 2n, scope: { worldId: "loft", floorId: "2" }, body: { case: "positionsBatch", value: {
        positions: [{ userId: "other", x: 336, y: 152, facing: Facing.DOWN, moving: true }],
      } },
    }))));
    error = code => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, { body: { case: "error", value: { code } } }))));
    ws.onMessage(data => {
      if (typeof data === "string" || answerPing(ws, data)) return;
      const body = fromBinary(ClientMessageSchema, new Uint8Array(data)).body;
      if (body.case === "joinWorld") ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, {
        scope: { worldId: "loft", floorId: "2" }, body: { case: "snapshot", value: {
          seq: 1n, selfUserId: "me", floor: { floorId: "2", number: 2, mapId: "floor-template" },
          presences: [{ userId: "me", displayName: "루나", tag: "1234", appearance: avatarManifest.default, x: 336, y: 112, facing: Facing.DOWN }, ...(withOther ? [{ userId: "other", displayName: "가람", tag: "5678", appearance: avatarManifest.default, x: 336, y: 192, facing: Facing.DOWN }] : [])],
        } },
      }))));
    });
  });
  await page.goto("/");
  await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.map.openPrompt);
  return { error: (code: string) => error(code), moveOther: () => moveOther() };
}

for (const [name, width, height] of [["desktop", 1920, 1080], ["phone", 412, 915]] as const) {
  test(`${name}: interaction and global notices never move the map`, async ({ page }) => {
    await page.setViewportSize({ width, height });
    await page.emulateMedia({ reducedMotion: "reduce" });
    const { error } = await start(page);
    await mkdir(screens(), { recursive: true });
    const canvas = page.locator("canvas");
    const before = { canvas: await canvas.boundingBox(), camera: (await view(page)).camera };
    expect(Number.isFinite(before.camera.scrollX)).toBe(true);
    expect(Number.isFinite(before.camera.scrollY)).toBe(true);
    await page.screenshot({ path: `${screens()}/${name}-before-notice.png` });
    await page.keyboard.press("e");
    await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.studio.error.empty);
    expect({ canvas: await canvas.boundingBox(), camera: (await view(page)).camera }).toEqual(before);
    const drawn = await view(page);
    const label = drawn.avatars.find(a => a.userId === "me")!.labelBounds;
    expect(drawn.prompt!.bounds.y).toBeGreaterThanOrEqual(label.y + label.height);
    expect(drawn.prompt!.bounds.y - (label.y + label.height)).toBeLessThan(160);
    await page.screenshot({ path: `${screens()}/${name}-after-empty-door-pill.png` });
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
    await expect(global).toHaveCount(0, { timeout: 4000 });
    await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.map.openPrompt);
  });
}

for (const [zoom, width, height] of [[2, 412, 915], [3, 1920, 1080], [4, 3000, 1500]] as const) {
  for (const actor of ["self", "other"] as const) test(`feedback avoids moving ${actor} names at zoom ${zoom}`, async ({ page }) => {
    await page.setViewportSize({ width, height });
    const { moveOther } = await start(page, actor === "other");
    await expect.poll(async () => (await view(page))?.camera?.zoom).toBe(zoom);
    await page.keyboard.press("e");
    await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.studio.error.empty);
    if (actor === "self") await page.keyboard.down("ArrowDown");
    else moveOther();
    const samples = await page.evaluate(async ({ text, actor }) => {
      const hook = (window as unknown as { __LOFT_E2E__: { mapView(): View } }).__LOFT_E2E__;
      const started = performance.now();
      let frames = 0;
      let overlaps = 0;
      let maxDistance = 0;
      let minY = Infinity;
      let maxY = -Infinity;
      while (performance.now() - started < 650) {
        await new Promise<void>(resolve => requestAnimationFrame(() => resolve()));
        const v = hook.mapView();
        if (v.prompt?.text !== text) continue;
        frames++;
        const moving = v.avatars.find(a => a.userId === (actor === "self" ? "me" : "other"))!;
        minY = Math.min(minY, moving.y);
        maxY = Math.max(maxY, moving.y);
        const p = v.prompt.bounds;
        for (const a of v.avatars) {
          const b = a.labelBounds;
          if (p.x < b.x + b.width && p.x + p.width > b.x && p.y < b.y + b.height && p.y + p.height > b.y) overlaps++;
        }
        maxDistance = Math.max(maxDistance, Math.hypot(v.prompt.x + p.width / v.camera.zoom / 2 - 336, v.prompt.y - 112));
      }
      return { frames, overlaps, maxDistance, travel: maxY - minY };
    }, { text: ko.world.studio.error.empty, actor });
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
