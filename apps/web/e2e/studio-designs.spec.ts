import { readFileSync, mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";

import { ClientMessageSchema, create, Facing, fromBinary, ServerMessageSchema, StudioKind, toBinary, type ServerMessage } from "@loft/protocol";

import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { expect, test, type Page } from "./hermetic-fixtures";
import { clickVisibleMap } from "./shell";
import { answerPing } from "./pong";

const evidence = process.env.LOFT_C1_EVIDENCE_DIR ?? resolve("test-results/C1-evidence");
const designIds = ["default", "listening", "recording", "vinyl", "live"] as const;
const studio = { studioId: "design-room", name: "루나의 작업실", ownerUserId: "me", kind: StudioKind.ALLOCATED, floorId: "2", slot: 1 };
const mapFor = (design: string) => design === "default" ? "studio" : `studio-${design}`;
const mapData = (design: string) => JSON.parse(readFileSync(resolve("public/assets/art/maps", `${mapFor(design)}.json`), "utf8")) as { width: number; height: number; tilewidth: number; layers: { objects?: { type?: string; class?: string; x: number; y: number; width: number; height: number }[] }[] };
const spawn = (design: string) => {
  const object = mapData(design).layers.flatMap(layer => layer.objects ?? []).find(object => (object.type ?? object.class) === "spawn")!;
  return { x: object.x + object.width / 2, y: object.y + object.height / 2 };
};
const snapshot = (design: string) => ({
  seq: 90n, selfUserId: "me", studio: { ...studio, design },
  floor: { floorId: "2", number: 2, mapId: mapFor(design) },
  presences: [{ userId: "me", displayName: "루나", tag: "1234", ...spawn(design), facing: Facing.DOWN, appearance: avatarManifest.default }],
});
type View = { mapId: string; camera: { zoom: number; scrollX: number; scrollY: number; viewport: { x: number; y: number; width: number; height: number } }; avatars: { userId: string; x: number; y: number }[] };
const view = (page: Page) => page.evaluate(() => (globalThis as { __LOFT_E2E__?: { mapView(): unknown } }).__LOFT_E2E__?.mapView?.() as View | undefined);

async function setup(page: Page, initial = "default") {
  await page.route("**/api/me", route => route.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatarManifest.default, onboarding: "COMPLETE" } }));
  await page.route("**/api/studios/design-room/playback", route => route.fulfill({ json: { channelId: `studio:${studio.studioId}`, version: 1, nowPlaying: null, upcoming: [], listenerDelayMs: 500 } }));
  await page.route("**/api/studios/design-room/playlist", route => route.fulfill({ json: { studioId: studio.studioId, items: [], max: 50, nowPlayingItemId: null } }));
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404, json: { code: "VOC-001" } }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.route("**/api/studios/design-room", route => route.fulfill({ json: { studioId: studio.studioId, name: studio.name, owner: { userId: "me", name: "루나", tag: "1234" }, kind: "ALLOCATED", floorNumber: 2, slot: 1, locked: false, design: initial, online: 1, capacity: 8, viewerIsRegular: false, queuePolicy: "ANYONE" } }));
  let push: (message: ServerMessage) => void = () => { throw new Error("socket not ready"); };
  const sent: string[] = [];
  await page.routeWebSocket(/\/ws$/, ws => {
    push = message => ws.send(Buffer.from(toBinary(ServerMessageSchema, message)));
    ws.onMessage(data => {
      if (typeof data === "string" || answerPing(ws, data)) return;
      const message = fromBinary(ClientMessageSchema, new Uint8Array(data));
      if (message.body.case) sent.push(message.body.case);
      if (message.body.case === "joinWorld") push(create(ServerMessageSchema, { scope: { worldId: "loft", studioId: studio.studioId }, body: { case: "snapshot", value: snapshot(initial) } }));
    });
  });
  await page.goto("/");
  await expect.poll(async () => (await view(page))?.mapId).toBe(mapFor(initial));
  return { sent, moveTo(x: number, y: number) { push(create(ServerMessageSchema, { body: { case: "stageMove", value: { x, y, facing: Facing.DOWN } } })); }, switchTo(design: string) { push(create(ServerMessageSchema, { scope: { worldId: "loft", studioId: studio.studioId }, body: { case: "studioRedesigned", value: { snapshot: snapshot(design) } } })); } };
}

for (const width of [1920, 412]) {
  test(`all five designs fit at ${width}px and switch without room subscriptions`, async ({ page }) => {
    await page.setViewportSize({ width, height: width === 412 ? 915 : 1080 });
    const socket = await setup(page);
    if (width === 1920) await page.getByRole("tab", { name: "사람 1명", exact: true }).click();
    const mic = page.getByRole("button", { name: ko.voice.mic.label, exact: true });
    const micDisabled = await mic.isDisabled();
    mkdirSync(evidence, { recursive: true });
    const before = socket.sent.filter(kind => ["requestPlayback", "joinWorld", "enterStudio", "leaveStudio"].includes(kind));
    const measurements: { design: string; bytes: number; swapMs: number }[] = [];
    for (const design of designIds) {
      const started = performance.now();
      if (design !== "default") socket.switchTo(design);
      await expect.poll(async () => (await view(page))?.mapId).toBe(mapFor(design));
      await expect.poll(async () => (await view(page))?.avatars.find(avatar => avatar.userId === "me")).toMatchObject(spawn(design));
      measurements.push({ design, bytes: Buffer.byteLength(readFileSync(resolve("public/assets/art/maps", `${mapFor(design)}.json`))), swapMs: performance.now() - started });
      if (design !== "default") await expect(page.getByText(ko.studio.design.changed.replace("{{name}}", ko.studio.design.name[design]), { exact: true })).toBeVisible();
      if (width === 1920) {
        const rendered = (await view(page))!;
        const map = mapData(design);
        expect(map.width * map.tilewidth * rendered.camera.zoom).toBeLessThanOrEqual(rendered.camera.viewport.width + 1);
        expect(map.height * map.tilewidth * rendered.camera.zoom).toBeLessThanOrEqual(rendered.camera.viewport.height + 1);
      }
      if (width === 1920) await expect(page.getByRole("tab", { name: "사람 1명", exact: true })).toHaveAttribute("aria-selected", "true");
      expect(await mic.isDisabled()).toBe(micDisabled);
      const camera = (await view(page))!.camera;
      expect(Number.isInteger(camera.zoom)).toBe(true);
      expect(camera.zoom).toBeGreaterThanOrEqual(2);
      await page.screenshot({ path: `${evidence}/${design}-${width}.png` });
    }
    if (width === 412) {
      const map = mapData("live");
      const mapW = map.width * map.tilewidth;
      const mapH = map.height * map.tilewidth;
      for (const [x, y] of [[map.tilewidth * 1.5, map.tilewidth * 1.5], [mapW - map.tilewidth * 1.5, mapH - map.tilewidth * 1.5]]) {
        socket.moveTo(x!, y!);
        await expect.poll(async () => (await view(page))?.avatars.find(avatar => avatar.userId === "me")?.x).toBe(x);
        await expect.poll(async () => page.evaluate(({ mapW, mapH }) => {
          const hook = (globalThis as { __LOFT_E2E__?: { mapToClient(x: number, y: number): { x: number; y: number }; mapView(): View } }).__LOFT_E2E__!;
          const left = hook.mapToClient(0, 0).x;
          const right = hook.mapToClient(mapW, 0).x;
          const top = hook.mapToClient(0, 0).y;
          const bottom = hook.mapToClient(0, mapH).y;
          const viewport = hook.mapView().camera.viewport;
          return left <= viewport.x + 1 && right >= viewport.x + viewport.width - 1 &&
            top <= viewport.y + 1 && bottom >= viewport.y + viewport.height - 1;
        }, { mapW, mapH })).toBe(true);
      }
    }
    writeFileSync(`${evidence}/measurements-${width}.json`, JSON.stringify(measurements, null, 2));
    expect(socket.sent.filter(kind => ["requestPlayback", "joinWorld", "enterStudio", "leaveStudio"].includes(kind))).toEqual(before);
  });
}

test("an open computer and its draft survive a redesign", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  const socket = await setup(page);
  const computer = mapData("default").layers.flatMap(layer => layer.objects ?? []).find(object => (object.type ?? object.class) === "computer")!;
  await clickVisibleMap(page, computer.x + computer.width / 2, computer.y + computer.height / 2);
  const dialog = page.getByRole("dialog", { name: ko.computer.manageTitle });
  await expect(dialog).toBeVisible();
  await dialog.getByLabel(ko.computer.renameLabel).fill("새 이름 초안");
  socket.switchTo("live");
  await expect.poll(async () => (await view(page))?.mapId).toBe("studio-live");
  await expect(dialog).toBeVisible();
  await expect(dialog.getByLabel(ko.computer.renameLabel)).toHaveValue("새 이름 초안");
});
