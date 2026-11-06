import { ClientMessageSchema, StudioKind, create, EmoteKind, Facing, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { expect, type Page, test } from "./hermetic-fixtures";

import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

import { answerPing } from "./pong";

type Bounds = { x: number; y: number; width: number; height: number };
type View = {
  avatars: { userId: string; frame: string; labelBounds: Bounds; bubbleBounds: Bounds | null; emoteBounds: Bounds | null }[];
  camera: { zoom: number; viewport: { x: number; y: number; width: number; height: number } } | null;
  prompt: { text: string; bounds: { x: number; y: number; width: number; height: number } } | null;
};
const view = (page: Page) => page.evaluate(() =>
  (globalThis as { __LOFT_E2E__?: { mapView?: () => View } }).__LOFT_E2E__?.mapView?.() ?? null);

async function start(page: Page, x: number, y: number, mapId = "hall-1f", initialSeat = "") {
  let decorate = () => {};
  await page.route("**/api/notices", route => route.fulfill({ json: { notices: [], unread: false } }));
  await page.route("**/api/notices/seen", route => route.fulfill({ status: 204 }));
  await page.route("**/api/me", (route) => route.fulfill({ json: {
    id: "me", email: "luna@example.com", role: "USER", onboarding: "COMPLETE",
    nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatarManifest.default,
  } }));
  await page.route("**/api/voice/token", (route) => route.fulfill({ status: 404, json: { code: "VOC-001" } }));
  await page.route("**/api/studios/public-1", (route) => route.fulfill({ json: { id: "public-1", kind: "PUBLIC", name: "공개 작업실 1", owner: null, floorNumber: 1, slot: 1, locked: false } }));
  await page.route("**/api/me/studio", (route) => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.routeWebSocket(/\/ws$/, (ws) => {
    const sendSnapshot = (seatedOn = "") => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, {
      scope: { worldId: "loft", ...(mapId === "studio" ? { studioId: "public-1" } : { floorId: "1" }) }, body: { case: "snapshot", value: {
        seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId },
        ...(mapId === "studio" ? { studio: { studioId: "public-1", name: "공개 작업실 1", kind: StudioKind.PUBLIC, floorId: "1", slot: 1 } } : {}),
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
      if (body.case === "joinWorld") sendSnapshot(initialSeat);
      if (body.case === "sit") sendSnapshot(body.value.seatId);
      if (body.case === "stand") sendSnapshot();
    });
  });
  await page.goto("/");
  return () => decorate();
}

for (const [zoom, width, height] of [[2, 390, 844], [3, 1900, 950], [4, 3000, 1500]] as const) {
  test(`complete prompt stays inside canvas and camera at zoom ${zoom}, at the map edge`, async ({ page }, testInfo) => {
    await page.setViewportSize({ width, height: zoom === 3 ? 1100 : height });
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
        width: bounds.width, height: bounds.height } })).toMatchSnapshot(`prompt-text-v2-zoom-${zoom}.png`);
    }
  });
}

for (const phone of [false, true]) test(`seat and stand share the in-world prompt (${phone ? "phone" : "desktop"})`, async ({ page }, testInfo) => {
  await page.setViewportSize(phone ? { width: 412, height: 915 } : { width: 1920, height: 1080 });
  await start(page, 272, 165);
  await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.map.seatPrompt);
  await page.screenshot({ path: testInfo.outputPath("seat-prompt.png") });
  await page.keyboard.press("e");
  await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.map.standPrompt);
  await page.screenshot({ path: testInfo.outputPath("stand-prompt.png") });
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

async function clickMap(page: Page, x: number, y: number) {
  const point = await page.evaluate(({ x, y }) =>
    (globalThis as { __LOFT_E2E__?: { mapToClient?: (x: number, y: number) => { x: number; y: number } } }).__LOFT_E2E__?.mapToClient?.(x, y), { x, y });
  expect(point).toBeDefined();
  await page.mouse.click(point!.x, point!.y);
}
async function unread(page: Page, value: boolean) {
  await page.evaluate((value) => (globalThis as { __LOFT_E2E__?: { setBoardUnread?: (value: boolean) => void } }).__LOFT_E2E__?.setBoardUnread?.(value), value);
}
async function dots(page: Page) {
  return page.evaluate(() => {
    const drawn = (globalThis as { __LOFT_E2E__?: { mapView?: () => { boardUnreadDot: boolean; boardPromptDot: boolean } } }).__LOFT_E2E__?.mapView?.();
    return { sprite: drawn?.boardUnreadDot, prompt: drawn?.boardPromptDot };
  });
}
for (const phone of [false, true]) {
  test(`board click walks to prompt, opens tabs, E/Esc/Back dismiss (${phone ? "phone" : "desktop"})`, async ({ page }, testInfo) => {
    await page.setViewportSize(phone ? { width: 412, height: 915 } : { width: 1920, height: 1080 });
    await start(page, 176, 176);
    await expect.poll(async () => (await view(page))?.camera ?? null).not.toBeNull();
    await unread(page, true);
    await expect.poll(() => dots(page)).toEqual({ sprite: true, prompt: false });
    await page.screenshot({ path: testInfo.outputPath("board-unread-far.png") });
    await clickMap(page, 176, 40);
    const board = page.getByRole("dialog", { name: ko.board.title });
    await expect(board).toBeVisible();
    for (const name of [ko.board.notices, ko.board.studios, ko.board.apply]) await expect(board.getByRole("tab", { name })).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(board).toHaveCount(0);
    await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.map.boardPrompt);
    await expect.poll(() => dots(page)).toEqual({ sprite: false, prompt: false });
    await page.screenshot({ path: testInfo.outputPath("board-prompt-after-reading.png") });
    await unread(page, false);
    await expect.poll(() => dots(page)).toEqual({ sprite: false, prompt: false });
    await page.screenshot({ path: testInfo.outputPath("board-prompt-read.png") });
    await page.keyboard.press("e"); await expect(board).toBeVisible();
    await page.keyboard.press("e"); await expect(board).toHaveCount(0);
    if (phone) {
      await page.keyboard.press("e"); await expect(board).toBeVisible();
      await page.goBack(); await expect(board).toHaveCount(0);
    }
  });
  test(`laptop click walks to computer prompt and opens shell (${phone ? "phone" : "desktop"})`, async ({ page }, testInfo) => {
    await page.setViewportSize(phone ? { width: 412, height: 915 } : { width: 1920, height: 1080 });
    await start(page, 80, 176, "studio");
    await expect.poll(async () => (await view(page))?.camera ?? null).not.toBeNull();
    await unread(page, true);
    await expect.poll(() => dots(page)).toEqual({ sprite: false, prompt: false });
    await clickMap(page, 126, 65);
    const computer = page.getByRole("dialog", { name: ko.computer.infoTitle });
    await expect(computer).toBeVisible();
    await page.keyboard.press("Escape"); await expect(computer).toHaveCount(0);
    await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.map.computerPrompt);
    await page.screenshot({ path: testInfo.outputPath("computer-prompt.png") });
    await page.keyboard.press("e"); await expect(computer).toBeVisible();
    await page.keyboard.press("e"); await expect(computer).toHaveCount(0);
    if (phone) {
      await page.keyboard.press("e"); await expect(computer).toBeVisible();
      await page.goBack(); await expect(computer).toHaveCount(0);
    }
  });
}


// Lock supported camera zoom limits only: keep the real phone viewport, DPR,
// map framing, sprite pipeline, depth and prompt renderer for these snapshots.
for (const dpr of [2.625, 3]) for (const zoom of [2, 3, 4]) {
  test.describe(`sofa phone DPR ${dpr} zoom ${zoom}`, () => {
    test.use({ viewport: { width: 412, height: 915 }, deviceScaleFactor: dpr });
    for (const [seat, x] of [[38, 48], [39, 80]] as const) {
      test(`seat ${seat} faces away behind the sofa backrest with complete stand text`, async ({ page }) => {
        await page.route("**/src/widgets/world-map/model/camera-frame.ts*", async route => {
          const response = await route.fetch();
          const body = (await response.text()).replace("MIN_ZOOM = 2", `MIN_ZOOM = ${zoom}`)
            .replace("MAX_ZOOM = 4", `MAX_ZOOM = ${zoom}`);
          await route.fulfill({ response, body });
        });
        await start(page, x, 208, "studio", String(seat));
        await expect.poll(async () => (await view(page))?.camera?.zoom).toBe(zoom);
        await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.map.standPrompt);
        expect(avatarManifest.frames.up.sit).toEqual({ x: 96, y: 96, w: 32, h: 32 });
        await expect.poll(async () => (await view(page))?.avatars.find(a => a.userId === "me")?.frame).toBe("up-sit");
        // Camera follow and the first WebGL frame settle after mapView exposes
        // its initial prompt; never crop using those transient coordinates.
        let previous = "", stable = 0;
        await expect.poll(async () => {
          const current = JSON.stringify((await view(page))?.prompt?.bounds);
          stable = current === previous ? stable + 1 : 0;
          previous = current;
          return stable;
        }, { intervals: [100] }).toBeGreaterThanOrEqual(3);
        const drawn = (await view(page))!;
        const bounds = drawn.prompt!.bounds;
        const canvas = (await page.locator("canvas").boundingBox())!;
        expect(bounds.x).toBeGreaterThanOrEqual(drawn.camera!.viewport.x);
        expect(bounds.x + bounds.width).toBeLessThanOrEqual(drawn.camera!.viewport.x + drawn.camera!.viewport.width);
        // Native device pixels preserve the leading E's stems and all padding.
        expect(await page.screenshot({ clip: { x: canvas.x + bounds.x, y: canvas.y + bounds.y,
          width: bounds.width, height: bounds.height } })).toMatchSnapshot(`sofa-${seat}-dpr${dpr}-z${zoom}-prompt.png`);
        const point = await page.evaluate(() =>
          (globalThis as { __LOFT_E2E__?: { mapToClient?: (x: number, y: number) => { x: number; y: number } } })
            .__LOFT_E2E__!.mapToClient!(32, 160));
        expect(await page.screenshot({ clip: { x: Math.max(0, point.x), y: Math.max(0, point.y),
          width: 64 * zoom, height: 64 * zoom + 32 } })).toMatchSnapshot(`sofa-${seat}-dpr${dpr}-z${zoom}-seated.png`);
      });
    }
  });
}


test.describe("fractional phone camera tile seam", () => {
  test.use({ viewport: { width: 412, height: 915 }, deviceScaleFactor: 2.625 });
  test("keeps the floor opaque across the old black row at world y128", async ({ page }) => {
    await page.route("**/src/widgets/world-map/model/camera-frame.ts*", async route => {
      const response = await route.fetch();
      await route.fulfill({ response, body: (await response.text()).replace("MIN_ZOOM = 2", "MIN_ZOOM = 3")
        .replace("MAX_ZOOM = 4", "MAX_ZOOM = 3") });
    });
    // Read the actual WebGL framebuffer after rendering, independently of the
    // browser screenshot compositor. This handle exists only in this served test module.
    await page.route("**/src/widgets/world-map/ui/engine.ts*", async route => {
      const response = await route.fetch();
      const body = (await response.text()).replace("const game = new Phaser.Game({",
        "const game = globalThis.__n2ProbeGame = new Phaser.Game({");
      await route.fulfill({ response, body });
    });
    await start(page, 48, 208, "studio", "38");
    await expect.poll(async () => (await view(page))?.prompt?.text).toBe(ko.world.map.standPrompt);
    const reds = await page.evaluate(() => new Promise<number[]>(resolve => {
      const game = (globalThis as unknown as { __n2ProbeGame: {
        scene: { getScene(key: string): { cameras: { main: {
          matrix: { a: number; d: number; e: number; f: number }; scrollX: number; scrollY: number;
        } } } };
        renderer: { snapshot(callback: (image: HTMLImageElement) => void): void };
      } }).__n2ProbeGame;
      game.renderer.snapshot(image => {
        const camera = game.scene.getScene("world").cameras.main;
        const canvas = document.createElement("canvas");
        canvas.width = image.width; canvas.height = image.height;
        const context = canvas.getContext("2d")!;
        context.drawImage(image, 0, 0);
        const y = Math.floor(camera.matrix.f + (128 - camera.scrollY) * camera.matrix.d);
        resolve([48, 64, 72].map(x => context.getImageData(
          Math.floor(camera.matrix.e + (x - camera.scrollX) * camera.matrix.a), y, 1, 1).data[0]!));
      });
    }));
    // The former crack exposed bg + glow (red 41..47); the intact wood is >80.
    for (const red of reds) expect(red).toBeGreaterThan(60);
  });
});
