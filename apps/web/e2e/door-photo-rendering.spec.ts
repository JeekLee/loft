import { readFile } from "node:fs/promises";
import { expect, test } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { Facing, StudioSlotState } from "@loft/protocol";
import { fakeWorld, gotoWorld, mapView, walkTo, waitForPrompt } from "./support";

for (const size of [20, 96]) {
  test(`corridor door renders ${size}px photo`, async ({ page }, info) => {
    await page.setViewportSize({ width: 1440, height: 1000 });
    const photo = await readFile(new URL(`./fixtures/door-photo-${size === 20 ? "legacy" : "96"}.png`, import.meta.url));
    await page.route("**/api/me", r => r.fulfill({ json: { id: "me", email: "me@example.com", role: "USER", nickname: { name: "하늘", tag: "0001", display: "하늘#0001" }, avatar: avatar.default, onboarding: "COMPLETE" } }));
    await page.route("**/api/me/studio", r => r.fulfill({ json: { studio: null, application: null } }));
    await page.route("**/api/me/blocks", r => r.fulfill({ json: [] }));
    await page.route("**/api/voice/token", r => r.fulfill({ status: 404, json: { code: "COM-404" } }));
    await page.route("**/api/studios/room", r => r.fulfill({ json: { id: "room", kind: "ALLOCATED", name: "새벽작업실", floorNumber: 2, slot: 1, owner: { name: "루나", tag: "1234" }, locked: false, viewerIsRegular: false, plateColor: "SKY", doorIntro: "문 사진", doorPhotoVersion: 7 } }));
    await page.route("**/api/studios/room/door-photo?*", r => r.fulfill({ contentType: "image/png", body: photo }));
    await fakeWorld(page, {
      snapshot: () => ({ seq: 1n, selfUserId: "me", floor: { floorId: "2", number: 2, mapId: "floor-template" }, presences: [{ userId: "me", displayName: "하늘", tag: "0001", x: 144, y: 144, facing: Facing.UP, appearance: avatar.default }], slots: [{ slot: 1, studioId: "room", name: "새벽작업실", state: StudioSlotState.OCCUPIED, plateColor: "SKY", intro: "문 사진", photoVersion: 7n }] }),
    });
    await page.route("**/api/studios/room/easel", r => r.fulfill({ json: { studioId: "room", name: "새벽작업실", floor: 2, slot: 1, intro: "문 사진", owner: { userId: "owner", displayName: "루나", tag: "1234" }, photoVersion: 7, announcements: [], nextChangeAt: null, serverNow: new Date().toISOString() } }));
    await page.route("**/api/studios/room/gatherings*", r => r.fulfill({ json: { items: [], nextChangeAt: null, serverNow: new Date().toISOString() } }));
    await gotoWorld(page, { mapId: "floor-template" });
    await expect.poll(async () => (await mapView(page))?.easels.length).toBeGreaterThan(0);
    await walkTo(page, { x: 176, y: 112 });
    await waitForPrompt(page, ko.world.map.boardPrompt);
    await page.keyboard.press("e");
    const report = page.getByRole("button", { name: ko.easel.report, exact: true });
    await expect(report).toBeVisible();
    await expect.poll(async () => (await mapView(page))?.slots.find(slot => slot.slot === 1)?.photoFilter)
      .toBe(size === 20 ? "nearest" : "linear");
    await page.evaluate(() => document.fonts.ready);
    const evidence = process.env.LOFT_K4_EVIDENCE_DIR;
    await page.screenshot({ path: evidence ? `${evidence}/corridor-photo-${size}.png` : info.outputPath(`corridor-photo-${size}.png`), animations: "disabled" });
    await report.click();
    const image = page.getByRole("dialog", { name: ko.report.photoTitle }).getByRole("img");
    await expect(image).toHaveJSProperty("naturalWidth", size);
    await expect(image).toHaveCSS("image-rendering", size === 20 ? "pixelated" : "auto");
  });
}
