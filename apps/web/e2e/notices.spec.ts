import { ClientMessageSchema, create, Facing, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { mkdir } from "node:fs/promises";
import { expect, type Page, test } from "./hermetic-fixtures";
import { answerPing } from "./pong";
import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

type Bounds = { x: number; y: number; width: number; height: number };
type View = { camera: unknown; prompt: { text: string; bounds: Bounds } | null; avatars: { userId: string; labelBounds: Bounds }[] };
const view = (page: Page) => page.evaluate(() => (window as unknown as { __LOFT_E2E__: { mapView(): View } }).__LOFT_E2E__?.mapView?.());
const screens = "/home/jeek_lee/work/personal/loft/.superpowers/sdd/2026-11-06-m11b-notices/screens";

async function start(page: Page) {
  let error: (code: string) => void = () => {};
  await page.route("**/api/me", route => route.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", onboarding: "COMPLETE", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatarManifest.default } }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404, json: { code: "VOC-001" } }));
  await page.routeWebSocket(/\/ws$/, ws => {
    error = code => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, { body: { case: "error", value: { code } } }))));
    ws.onMessage(data => {
      if (typeof data === "string" || answerPing(ws, data)) return;
      const body = fromBinary(ClientMessageSchema, new Uint8Array(data)).body;
      if (body.case === "joinWorld") ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, {
        scope: { worldId: "loft", floorId: "2" }, body: { case: "snapshot", value: {
          seq: 1n, selfUserId: "me", floor: { floorId: "2", number: 2, mapId: "floor-template" },
          presences: [{ userId: "me", displayName: "루나", tag: "1234", appearance: avatarManifest.default, x: 336, y: 112, facing: Facing.DOWN }],
        } },
      }))));
    });
  });
  await page.goto("/");
  await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.map.openPrompt);
  return (code: string) => error(code);
}

for (const [name, width, height] of [["desktop", 1920, 1080], ["phone", 412, 915]] as const) {
  test(`${name}: interaction and global notices never move the map`, async ({ page }) => {
    await page.setViewportSize({ width, height });
    await page.emulateMedia({ reducedMotion: "reduce" });
    const error = await start(page);
    await mkdir(screens, { recursive: true });
    const canvas = page.locator("canvas");
    const before = { canvas: await canvas.boundingBox(), camera: (await view(page)).camera };
    await page.screenshot({ path: `${screens}/${name}-before-notice.png` });
    await page.keyboard.press("e");
    await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.studio.error.empty);
    expect({ canvas: await canvas.boundingBox(), camera: (await view(page)).camera }).toEqual(before);
    const drawn = await view(page);
    const label = drawn.avatars.find(a => a.userId === "me")!.labelBounds;
    expect(drawn.prompt!.bounds.y).toBeGreaterThanOrEqual(label.y + label.height);
    expect(drawn.prompt!.bounds.y - (label.y + label.height)).toBeLessThan(160);
    await page.screenshot({ path: `${screens}/${name}-after-empty-door-pill.png` });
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
    await page.screenshot({ path: `${screens}/${name}-after-centre-global.png` });
    error("WLD-003");
    await expect(global).toContainText(ko.world.error.chatInvalid);
    await expect(global.locator(".centre-notice")).toHaveCount(1);
    await expect(global).not.toContainText(ko.world.error.tooFast);
    await expect(global).toHaveCount(0, { timeout: 4000 });
    await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.map.openPrompt);
  });
}
