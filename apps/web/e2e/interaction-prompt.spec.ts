import { ClientMessageSchema, create, EmoteKind, Facing, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { expect, type Page, test } from "@playwright/test";

import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

import { answerPing } from "./pong";

type Bounds = { x: number; y: number; width: number; height: number };
type View = {
  avatars: { userId: string; labelBounds: Bounds; bubbleBounds: Bounds | null; emoteBounds: Bounds | null }[];
  camera: { zoom: number; viewport: { x: number; y: number; width: number; height: number } } | null;
  prompt: { text: string; bounds: { x: number; y: number; width: number; height: number } } | null;
};
const view = (page: Page) => page.evaluate(() =>
  (globalThis as { __LOFT_E2E__?: { mapView?: () => View } }).__LOFT_E2E__?.mapView?.() ?? null);

async function start(page: Page, x: number, y: number) {
  let decorate = () => {};
  await page.route("**/api/me", (route) => route.fulfill({ json: {
    id: "me", email: "luna@example.com", role: "USER", onboarding: "COMPLETE",
    nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatarManifest.default,
  } }));
  await page.route("**/api/voice/token", (route) => route.fulfill({ status: 404, json: { code: "VOC-001" } }));
  await page.route("**/api/me/studio", (route) => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.routeWebSocket(/\/ws$/, (ws) => {
    const sendSnapshot = (seatedOn = "") => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, {
      scope: { worldId: "loft", floorId: "1" }, body: { case: "snapshot", value: {
        seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "hall-1f" },
        presences: [{ userId: "me", displayName: "루나", tag: "1234", appearance: avatarManifest.default, x, y, facing: Facing.DOWN, seatId: seatedOn }],
      } },
    }))));
    decorate = () => {
      for (const [seq, body] of [
        [2n, { case: "chatBubble", value: { userId: "me", text: "이름 위의 말풍선", sentAtMs: BigInt(Date.now()) } }],
        [3n, { case: "emote", value: { userId: "me", kind: EmoteKind.HEART } }],
      ] as const) ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, {
        seq, scope: { worldId: "loft", floorId: "1" }, body,
      }))));
    };
    ws.onMessage((data) => {
      if (typeof data === "string" || answerPing(ws, data)) return;
      const body = fromBinary(ClientMessageSchema, new Uint8Array(data)).body;
      if (body.case === "joinWorld") sendSnapshot();
      if (body.case === "sit") sendSnapshot(body.value.seatId);
      if (body.case === "stand") sendSnapshot();
    });
  });
  await page.goto("/");
  return () => decorate();
}

for (const [zoom, width, height] of [[2, 390, 844], [3, 1900, 950], [4, 3000, 1500]] as const) {
  test(`complete prompt stays inside canvas and camera at zoom ${zoom}, at the map edge`, async ({ page }, testInfo) => {
    await page.setViewportSize({ width, height: test.info().config.metadata.uiV2 && zoom === 3 ? 1100 : height });
    const decorate = await start(page, 1, 112); // Within elevator reach, against the left edge of the map.
    await expect.poll(async () => (await view(page))?.camera?.zoom).toBe(zoom);
    await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.map.openPrompt);
    decorate();
    await expect.poll(async () => {
      const avatar = (await view(page))?.avatars.find((a) => a.userId === "me");
      return !!avatar?.bubbleBounds && !!avatar.emoteBounds;
    }).toBe(true);
    const drawn = (await view(page))!;
    const bounds = drawn.prompt!.bounds;
    const viewport = drawn.camera!.viewport;
    const avatar = drawn.avatars.find((a) => a.userId === "me")!;
    for (const above of [avatar.labelBounds, avatar.bubbleBounds, avatar.emoteBounds]) {
      if (above) expect(bounds.y).toBeGreaterThanOrEqual(above.y + above.height);
    }
    const canvas = await page.locator("canvas").boundingBox();
    expect(canvas).not.toBeNull();
    expect(bounds.x).toBeGreaterThanOrEqual(viewport.x);
    expect(bounds.y).toBeGreaterThanOrEqual(viewport.y);
    expect(bounds.x + bounds.width).toBeLessThanOrEqual(viewport.x + viewport.width);
    expect(bounds.y + bounds.height).toBeLessThanOrEqual(viewport.y + viewport.height);
    expect(bounds.x + bounds.width).toBeLessThanOrEqual(canvas!.width);
    expect(bounds.y + bounds.height).toBeLessThanOrEqual(canvas!.height);
    for (const name of [ko.world.map.openPrompt, ko.world.map.seatPrompt, ko.world.map.standPrompt]) {
      await expect(page.getByRole("region", { name: ko.world.map.region }).getByRole("button", { name })).toHaveCount(0);
    }
    await page.locator("canvas").screenshot({ path: testInfo.outputPath(`prompt-zoom-${zoom}.png`) });
    if (zoom === 2 || zoom === 4) {
      // Raster assertion, not merely a string/bounds check: catches a cropped leading E.
      expect(await page.screenshot({ clip: { x: canvas!.x + bounds.x, y: canvas!.y + bounds.y,
        width: bounds.width, height: bounds.height } })).toMatchSnapshot(`prompt-text-${test.info().config.metadata.uiV2 ? "v2-" : ""}zoom-${zoom}.png`);
    }
  });
}

test("seat and stand share the in-world prompt, with no interaction chip", async ({ page }) => {
  await start(page, 272, 165);
  await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.map.seatPrompt);
  await page.keyboard.press("e");
  await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.map.standPrompt);
  const seat = await page.evaluate(() =>
    (globalThis as { __LOFT_E2E__?: { mapToClient?: (x: number, y: number) => { x: number; y: number } } })
      .__LOFT_E2E__?.mapToClient?.(272, 144));
  expect(seat).toBeDefined();
  await page.mouse.click(seat!.x, seat!.y);
  await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.map.seatPrompt);
  for (const name of [ko.world.map.openPrompt, ko.world.map.seatPrompt, ko.world.map.standPrompt]) {
    await expect(page.getByRole("region", { name: ko.world.map.region }).getByRole("button", { name })).toHaveCount(0);
  }
});
