import { ClientMessageSchema, create, Facing, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import { answerPing } from "./pong";
import { devices, expect, waitForFirstMap, test } from "./hermetic-fixtures";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

test.use({ ...devices["Pixel 7"], deviceScaleFactor: 1 });
test.beforeEach(async ({ page }) => {
  await page.route("**/api/me", r => r.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatarManifest.default, onboarding: "COMPLETE" } }));
  await page.route("**/api/me/blocks", r => r.fulfill({ json: [] }));
  await page.route("**/api/me/studio", r => r.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.route("**/api/voice/token", r => r.fulfill({ status: 404 }));
  await page.routeWebSocket(/\/ws$/, ws => {
    const person = { userId: "me", displayName: "루나", tag: "1234", x: 144, y: 144, facing: Facing.DOWN, appearance: avatarManifest.default };
    ws.onMessage(data => {
      if (typeof data === "string" || answerPing(ws, data)) return;
      const body = fromBinary(ClientMessageSchema, new Uint8Array(data)).body;

      if (body.case === "joinWorld") ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, { scope: { worldId: "loft", floorId: "1" }, body: { case: "snapshot", value: { seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "hall-1f" }, presences: [person] } } }))));

    });
  });
  await page.goto("/");
  await waitForFirstMap(page, "hall-1f");
  await expect(page.locator("canvas")).toBeVisible();
  await expect.poll(() => page.evaluate(() => (window as unknown as { __LOFT_E2E__?: { mapView?: () => { avatars: unknown[] } } }).__LOFT_E2E__?.mapView?.()?.avatars.length ?? 0), { timeout: 15000 }).toBe(1);
});

test("settings tabs and close leave no orphan entry for Back", async ({ page }) => {
  const initial = await page.evaluate(() => history.length);
  await page.getByRole("link", { name: ko.settingsWindow.title }).tap();
  await expect(page.locator(".game-window")).toBeVisible();
  await page.getByRole("tab", { name: ko.settingsWindow.phone.account, exact: true }).tap();
  await expect(page).toHaveURL(/settings\?tab=account$/);
  await page.getByRole("button", { name: ko.common.close, exact: true }).tap();
  await expect(page.locator(".game-window")).toHaveCount(0);
  await expect(page).toHaveURL(/\/$/);
  await page.goBack();
  await expect(page).toHaveURL(/\/$/);
  await expect(page.locator(".game-window")).toHaveCount(0);
  expect(await page.evaluate(() => history.length)).toBe(initial + 1);
});

for (const changeTab of [false, true]) test(`Back closes route settings (tab replacement: ${changeTab})`, async ({ page }) => {
  await page.getByRole("link", { name: ko.settingsWindow.title }).tap();
  await expect(page.locator(".game-window")).toBeVisible();
  if (changeTab) await page.getByRole("tab", { name: ko.settingsWindow.phone.account, exact: true }).tap();
  await page.goBack();
  await expect(page).toHaveURL(/\/$/);
  await expect(page.locator(".game-window")).toHaveCount(0);
});

test("inventory Back and nested Modal Back keep separate ownership", async ({ page }) => {
  await page.route("**/api/me/uploads", r => r.fulfill({ json: { items: [{ id: "song", title: "Test", durationMs: 8000, sizeBytes: 1000, hasCover: false }], usedBytes: 1000, limitBytes: 209715200 } }));
  await page.route("**/api/library", r => r.fulfill({ json: { folders: [], items: [{ id: "bag-song", source: "UPLOAD", uploadId: "song", trackId: null, url: null, title: "Test", artist: null, durationMs: 8000, artworkUrl: null, hasCover: false, playable: true, folderIds: [], folderAddedAt: {}, addedAt: "2026-11-07T00:00:00Z" }], limits: { maxItems: 1000, maxFolders: 200, maxDepth: 10, folderNameMax: 40 } } }));
  await page.getByRole("button", { name: ko.inventory.title, exact: true }).tap();
  await expect(page.locator(".game-window")).toBeVisible();
  await page.getByRole("button", { name: "Test 더보기", exact: true }).tap();
  await page.getByRole("button", { name: ko.inventory.edit, exact: true }).tap();
  await expect(page.locator("[data-phone-modal]")).toHaveCount(2);
  await page.goBack();
  await expect(page.locator("[data-phone-modal]")).toHaveCount(1);
  await page.goBack();
  await expect(page.locator("[data-phone-modal]")).toHaveCount(0);
  await expect(page.locator(".game-window")).toBeVisible();
  await page.goBack();
  await expect(page.locator(".game-window")).toHaveCount(0);
  await expect(page).toHaveURL(/\/$/);
});

test("full sheet Back returns to mini bar", async ({ page }) => {
  await page.getByRole("button", { name: ko.shell.panelOpen }).tap();
  await expect(page.locator(".game-shell")).toHaveAttribute("data-sheet-state", "full");
  await page.goBack();
  await expect(page.locator(".game-shell")).toHaveAttribute("data-sheet-state", "collapsed");
});
