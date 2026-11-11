import { create, toBinary, fromBinary, ServerMessageSchema, ClientMessageSchema, StudioKind } from "@loft/protocol";
import { expect, test, type Page, type TestInfo } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { answerPing } from "./pong";
const evidencePath = (info: TestInfo, name: string) => process.env.LOFT_N4_EVIDENCE_DIR
  ? `${process.env.LOFT_N4_EVIDENCE_DIR}/${name}` : info.outputPath(name);
async function start(page: Page, owner: boolean, publicStudio = false, deleted = false) {
  const studio = { id: publicStudio ? "public-1" : "studio-1", name: publicStudio ? "공개 작업실 1" : "달빛 믹스룸", floor: publicStudio ? 1 : 2, slot: publicStudio ? 1 : 3, locked: !publicStudio, intro: "" };
  let push = () => {};
  await page.route("**/api/studios/*/playlist", (route) => route.fulfill({ json: { studioId: studio.id, items: [], max: 50, nowPlayingItemId: null } }));
  await page.route("**/api/me", (route) => route.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", onboarding: "COMPLETE", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatar.default } }));
  await page.route("**/api/voice/token", (route) => route.fulfill({ status: 404, json: { code: "VOC-001" } }));
  await page.route("**/api/me/studio", (route) => route.fulfill({ json: { studio: owner ? studio : null, application: null, notices: [] } }));
  await page.route("**/api/studios/*/playback", (route) => route.fulfill({ json: { channelId: `studio:${studio.id}`, version: 1, nowPlaying: null, upcoming: [], listenerDelayMs: 800 } }));
  await page.route("**/api/studios/*", (route) => route.fulfill({ json: { ...studio, kind: publicStudio ? "PUBLIC" : "ALLOCATED", floorNumber: studio.floor, owner: publicStudio ? null : { name: deleted ? null : "루나", tag: deleted ? null : "1234" } } }));
  await page.route("**/api/me/studio/name", async (route) => { studio.name = (route.request().postDataJSON() as { name: string }).name; await route.fulfill({ json: studio }); push(); });
  await page.route("**/api/me/studio/lock", async (route) => { studio.locked = route.request().method() !== "DELETE"; await route.fulfill({ status: 204 }); push(); });
  await page.routeWebSocket(/\/ws$/, (ws) => {
    let seq = 1n;
    const room = () => ({ studioId: studio.id, name: studio.name, ownerUserId: owner ? "me" : "other", kind: publicStudio ? StudioKind.PUBLIC : StudioKind.ALLOCATED, locked: studio.locked, floorId: String(studio.floor), slot: studio.slot });
    const scope = { worldId: "loft", studioId: studio.id };
    const send = (message: Parameters<typeof create<typeof ServerMessageSchema>>[1]) => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, message))));
    push = () => send({ seq: ++seq, scope, body: { case: "studioUpdated", value: { studio: room() } } });
    ws.onMessage((data) => {
      if (typeof data === "string" || answerPing(ws, data)) return;
      if (fromBinary(ClientMessageSchema, new Uint8Array(data)).body.case === "joinWorld") send({ scope, body: { case: "snapshot", value: { seq, selfUserId: "me", floor: { floorId: String(studio.floor), number: studio.floor, mapId: "studio" }, studio: room(), presences: ["루나", "솔", "가람"].map((name, i) => ({ userId: i === 0 ? "me" : `guest${i}`, displayName: name, tag: "1234", appearance: avatar.default, x: 126 + i * 32, y: 80, facing: 1 })) } } });
    });
  });
  await page.goto("/");
  await expect.poll(() => page.evaluate(() => (globalThis as unknown as { __LOFT_E2E__?: { mapView?(): { prompt?: { text: string } } } }).__LOFT_E2E__?.mapView?.().prompt?.text)).toBe(ko.world.map.computerPrompt);
  await page.keyboard.press("e");
}
for (const phone of [false, true]) {
  const size = phone ? 412 : 1920;
  test(`computer management rename and lock states ${size}`, async ({ page }, testInfo) => {
    await page.setViewportSize({ width: size, height: phone ? 915 : 1080 });
    await start(page, true);
    const dialog = page.getByRole("dialog", { name: ko.computer.manageTitle });
    await expect(dialog).toBeVisible();
    await expect(dialog.getByRole("slider")).toBeVisible();
    await page.screenshot({ path: evidencePath(testInfo, `computer-owner-${size}.png`) });
    await dialog.getByRole("button", { name: ko.computer.giveBack }).scrollIntoViewIfNeeded();
    await page.screenshot({ path: evidencePath(testInfo, `computer-owner-scrolled-${size}.png`) });
    await dialog.getByRole("button", { name: ko.computer.giveBack }).click();
    await expect(page.getByRole("button", { name: ko.computer.cancel })).toBeFocused();
    await page.screenshot({ path: evidencePath(testInfo, `computer-owner-return-${size}.png`) });
    await page.getByRole("button", { name: ko.computer.cancel }).click();
    await dialog.getByRole("button", { name: ko.computer.unlock }).click();
    await expect(dialog.getByRole("button", { name: ko.computer.lockSet })).toBeVisible();
    await page.screenshot({ path: evidencePath(testInfo, `computer-owner-unlocked-${size}.png`) });
    await dialog.getByRole("button", { name: ko.computer.giveBack }).scrollIntoViewIfNeeded();
    await page.screenshot({ path: evidencePath(testInfo, `computer-owner-unlocked-scrolled-${size}.png`) });
    await dialog.getByLabel(ko.computer.renameLabel).fill("새 믹스룸");
    await dialog.getByRole("button", { name: ko.studio.owner.rename.submit }).click();
    await expect(dialog.getByText(ko.studio.owner.rename.done.replace("{{name}}", "새 믹스룸"))).toBeVisible();
    await expect(dialog.getByRole("heading", { name: "새 믹스룸" })).toHaveCount(0);
    await expect(dialog.getByLabel(ko.computer.renameLabel)).toHaveValue("새 믹스룸");
    await page.keyboard.press("Escape");
    await expect(dialog).toHaveCount(0);
  });
  for (const kind of ["private", "public", "deleted"] as const) test(`computer info ${kind} ${size}`, async ({ page }, testInfo) => {
    await page.setViewportSize({ width: size, height: phone ? 915 : 1080 });
    await start(page, false, kind === "public", kind === "deleted");
    const dialog = page.getByRole("dialog", { name: ko.computer.infoTitle });
    await expect(dialog.getByText(kind === "public" ? ko.computer.publicOwner : kind === "deleted" ? ko.computer.deletedOwner : "루나#1234", { exact: true })).toBeVisible();
    await expect(dialog.getByRole("listitem")).toHaveCount(3);
    await expect(dialog.getByRole("textbox")).toHaveCount(0);
    await page.screenshot({ path: evidencePath(testInfo, `computer-info-${kind}-${size}.png`) });
  });
}
