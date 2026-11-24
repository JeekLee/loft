import { readFile } from "node:fs/promises";
import { expect, test } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { Facing, StudioSlotState } from "@loft/protocol";
import { fakeWorld, gotoFixture, gotoWorld, mapView, walkTo, waitForPrompt } from "./support";

test.use({ hasTouch: true });

for (const width of [1920, 412]) {
  test(`door photo report and admin removal at ${width}px`, async ({ page }) => {
    await page.setViewportSize({ width, height: width === 412 ? 915 : 1080 });
    let version = 7;
    const photo = await readFile(new URL("./fixtures/door-photo.png", import.meta.url));
    const evidence = process.env.LOFT_K5_EVIDENCE;
    const capture = async (name: string) => {
      if (evidence) await page.screenshot({ path: `${evidence}/${name}-${width}.png`, animations: "disabled", fullPage: true });
    };
    await page.route("**/api/me", r => r.fulfill({ json: { id: "me", email: "me@example.com", role: "ADMIN", nickname: { name: "하늘", tag: "0001", display: "하늘#0001" }, avatar: avatar.default, onboarding: "COMPLETE" } }));
    await page.route("**/api/me/studio", r => r.fulfill({ json: { studio: null, application: null } }));
    await page.route("**/api/me/blocks", r => r.fulfill({ json: [] }));
    await page.route("**/api/voice/token", r => r.fulfill({ status: 404, json: { code: "COM-404" } }));
    await page.route("**/api/studios/room", r => r.fulfill({ json: { id: "room", kind: "ALLOCATED", name: "새벽작업실", floorNumber: 2, slot: 1, owner: { name: "루나", tag: "1234" }, locked: false, viewerIsRegular: false, plateColor: null, doorIntro: "", doorPhotoVersion: version } }));
    await page.route("**/api/studios/room/door-photo?*", r => r.fulfill({ contentType: "image/png", body: photo }));
    let payload: unknown;
    await page.route("**/api/reports", r => { payload = r.request().postDataJSON(); return r.fulfill({ status: 201, json: { id: "reported" } }); });
    await page.route("**/api/admin/studio-applications", r => r.fulfill({ json: [] }));
    await page.route("**/api/admin/studios", r => r.fulfill({ json: [{ id: "room", name: "새벽작업실", kind: "ALLOCATED", floor: 2, slot: 1, owner: { userId: "owner", name: "루나", tag: "1234" }, locked: false, allocatedAt: "2026-11-06T09:00:00Z", doorPhotoVersion: version }, { id: "other-room", name: "LOFT 7", kind: "ALLOCATED", floor: 2, slot: 2, owner: { userId: "other", name: "솔", tag: "1111" }, locked: false, allocatedAt: "2026-11-05T09:00:00Z", doorPhotoVersion: 0 }] }));
    await page.route("**/api/admin/studios/room/door-photo", r => { version = 0; return r.fulfill({ status: 204 }); });
    await page.route("**/api/admin/reports?*", r => r.fulfill({ json: { items: [{ id: "reported", reporterId: "me", reporterName: "하늘", targetId: "owner", targetName: "루나#1234", reason: "SPAM", detail: "문 사진에 광고가 있어요.", context: { targetNickname: "루나#1234", capturedAt: "2026-11-06T10:00:00Z", floorId: null, targetPosition: null, reporterPosition: null }, createdAt: "2026-11-06T10:00:00Z", subject: { kind: "DOOR_PHOTO", studioId: "room", studioName: "새벽작업실", floor: 2, slot: 1, photoVersion: 3, currentPhotoVersion: version, message: null } }, { id: "member-report", reporterId: "spring", reporterName: "봄", targetId: "garam", targetName: "가람", reason: "HARASSMENT", detail: null, context: { targetNickname: "가람", capturedAt: "2026-11-06T09:00:00Z", floorId: null, targetPosition: null, reporterPosition: null }, createdAt: "2026-11-06T09:00:00Z", subject: { kind: "MEMBER", studioId: null, studioName: null, floor: null, slot: null, photoVersion: null, currentPhotoVersion: 0, message: null } }], nextCursor: null } }));
    await fakeWorld(page, {
      snapshot: () => ({ seq: 1n, selfUserId: "me", floor: { floorId: "2", number: 2, mapId: "floor-template" }, presences: [{ userId: "me", displayName: "하늘", tag: "0001", x: 144, y: 144, facing: Facing.UP, appearance: avatar.default }], slots: [{ slot: 1, studioId: "room", name: "새벽작업실", state: StudioSlotState.OCCUPIED, plateColor: "SKY", intro: "새벽까지 천천히, 같이 곡을 만들어요.", photoVersion: 7n }] }),
    });
    await page.route("**/api/studios/room/easel", r => r.fulfill({ json: { studioId: "room", name: "새벽작업실", floor: 2, slot: 1, intro: "문 사진", owner: { userId: "owner", displayName: "루나", tag: "1234" }, photoVersion: 7, announcements: [], nextChangeAt: null, serverNow: new Date().toISOString() } }));
    await page.route("**/api/studios/room/gatherings*", r => r.fulfill({ json: { items: [], nextChangeAt: null, serverNow: new Date().toISOString() } }));
    await gotoWorld(page, { mapId: "floor-template" });
    await expect.poll(async () => (await mapView(page))?.easels.length).toBeGreaterThan(0);
    await walkTo(page, { x: 176, y: 112 });
    await waitForPrompt(page, ko.world.map.boardPrompt);
    await page.keyboard.press("e");
    await expect(page.locator("canvas")).toBeVisible();
    await page.evaluate(async () => {
      const doc = (globalThis as unknown as { document: { fonts: { ready: Promise<unknown> } } }).document;
      await doc.fonts.ready;
    });
    // Stand at the photographed door and use its accessible DOM action.
    const reportAction = page.getByRole("button", { name: ko.easel.report, exact: true });
    await expect(reportAction).toBeVisible();
    if (width === 1920) {
      await reportAction.focus();
      await page.keyboard.press("Enter");
    } else await reportAction.tap();
    const dialog = page.getByRole("dialog", { name: ko.report.photoTitle });
    await expect(dialog.getByText("새벽작업실")).toBeVisible();
    await expect(dialog.getByRole("img")).toHaveJSProperty("naturalWidth", 20);
    await dialog.getByRole("radio", { name: ko.report.reasons.SPAM }).check();
    await dialog.getByRole("textbox").fill("문 사진에 광고가 있어요.");
    await capture("report-photo");
    await dialog.getByRole("radio", { name: ko.report.reasons.OTHER }).check();
    await dialog.getByRole("textbox").fill("");
    await dialog.getByRole("button", { name: ko.report.submit }).click();
    await expect(dialog.getByRole("alert")).toHaveText(ko.report.needDetail);
    await capture("report-photo-other-error");
    await dialog.getByRole("radio", { name: ko.report.reasons.SPAM }).check();
    await dialog.getByRole("textbox").fill("문 사진에 광고가 있어요.");
    await dialog.getByRole("button", { name: ko.report.submit }).click();
    await expect(page.getByText(ko.report.done, { exact: true })).toBeVisible();
    await capture("report-photo-sent");
    expect(payload).toEqual({ subject: { kind: "DOOR_PHOTO", studioId: "room" }, reason: "SPAM", detail: "문 사진에 광고가 있어요." });
    // /admin is a DOM page (no map): its reports tab is the page's readiness, on the first-boot budget.
    await gotoFixture(page, "/admin", { ready: page.getByRole("tab", { name: ko.admin.tabs.reports }) });
    await page.getByRole("tab", { name: ko.admin.tabs.reports }).click();
    await expect(page.getByText(ko.admin.doorPhoto.changed)).toBeVisible();
    await capture("admin-reports-photo");
    await page.getByRole("button", { name: ko.admin.doorPhoto.remove, exact: true }).click();
    await expect(page.getByRole("dialog")).toBeVisible();
    await capture("admin-reports-remove-confirm");
    await page.getByRole("dialog").getByRole("button", { name: ko.common.cancel }).click();
    await page.getByRole("tab", { name: ko.admin.tabs.studios, exact: true }).click();
    await expect(page.getByRole("img")).toBeVisible();
    await capture("admin-studios-photo");
    await page.getByRole("button", { name: ko.admin.doorPhoto.removeShort, exact: true }).click();
    await capture("admin-studios-remove-confirm");
    await page.getByRole("dialog").getByRole("button", { name: ko.admin.doorPhoto.confirm, exact: true }).click();
    await expect(page.getByRole("img")).toHaveCount(0);
    await page.getByRole("tab", { name: ko.admin.tabs.reports }).click();
    await expect(page.getByText(ko.admin.doorPhoto.empty)).toBeVisible();
    await expect(page.getByRole("button", { name: ko.admin.doorPhoto.remove, exact: true })).toHaveCount(0);
    expect(await page.evaluate(() => (globalThis as unknown as { document: { documentElement: { scrollWidth: number } }; innerWidth: number }).document.documentElement.scrollWidth <= (globalThis as unknown as { innerWidth: number }).innerWidth)).toBe(true);
  });
}
