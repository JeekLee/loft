import { ClientMessageSchema, create, Facing, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { answerPing } from "./pong";
import { expect, test, type TestInfo } from "./hermetic-fixtures";
import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

const evidencePath = (info: TestInfo, name: string) => process.env.LOFT_N5_EVIDENCE_DIR
  ? `${process.env.LOFT_N5_EVIDENCE_DIR}/${name}` : info.outputPath(name);

for (const width of [1920, 412]) test(`legacy settings redirect and Perform at ${width}`, async ({ page }, info) => {
  await page.setViewportSize({ width, height: width === 412 ? 915 : 1080 });
  await page.route("**/api/me", route => route.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatarManifest.default, onboarding: "COMPLETE" } }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404 }));
  await page.routeWebSocket(/\/ws$/, socket => {
    socket.onMessage(data => {
      if (typeof data === "string" || answerPing(socket, data)) return;
      const body = fromBinary(ClientMessageSchema, new Uint8Array(data)).body;
      if (body.case === "joinWorld") socket.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, {
        scope: { worldId: "loft", floorId: "1" },
        body: { case: "snapshot", value: { seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "hall-1f" }, presences: [{ userId: "me", displayName: "루나", tag: "1234", x: 144, y: 144, facing: Facing.DOWN, appearance: avatarManifest.default }] } },
      }))));
    });
  });
  await page.goto("/");
  const initialHistory = await page.evaluate(() => history.length);
  // A real arrival adds one entry; the legacy redirect must only replace that entry.
  await page.goto("/settings?tab=studio");
  await expect(page).toHaveURL(/\/settings\?tab=perform$/);
  const dialog = page.getByRole("dialog", { name: ko.settingsWindow.title });
  await expect(dialog.getByRole("tab", { name: "Perform", exact: true })).toHaveAttribute("aria-selected", "true");
  await expect(dialog.getByText(ko.settingsWindow.studioMoved)).toBeVisible();
  await expect(dialog.getByRole("slider")).toHaveCount(0);
  await expect(dialog.getByRole("textbox")).toHaveCount(0);
  await expect(dialog.getByRole("button", { name: ko.performCalibration.recalibrate })).toBeVisible();
  expect(await page.evaluate(() => history.length)).toBe(initialHistory + 1);
  await expect(page.locator("canvas")).toBeVisible();
  await expect(page.getByTestId("connection-indicator")).toHaveAttribute("data-status", "open");
  await expect.poll(() => page.evaluate(() => {
    const view = (window as unknown as { __LOFT_E2E__?: { mapView(): { camera: unknown; avatars: unknown[] } } }).__LOFT_E2E__?.mapView();
    return Boolean(view?.camera && view.avatars.length === 1);
  }), { timeout: 15_000 }).toBe(true);
  await expect.poll(() => page.evaluate(() => document.fonts.status)).toBe("loaded");
  await page.screenshot({ path: evidencePath(info, `settings-redirect-${width}.png`) });
  await dialog.getByRole("tab", { name: width === 412 ? ko.settingsWindow.phone.account : ko.settingsWindow.account, exact: true }).click();
  await dialog.getByRole("tab", { name: "Perform", exact: true }).click();
  await expect(dialog.getByText(ko.settingsWindow.studioMoved)).toHaveCount(0);
  await page.screenshot({ path: evidencePath(info, `settings-perform-${width}.png`) });
  await page.goBack();
  await expect(page).toHaveURL(/\/$/);
  await expect(dialog).toHaveCount(0);
});
