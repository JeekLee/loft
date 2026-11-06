import { ClientMessageSchema, create, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { expect, test } from "./hermetic-fixtures";

import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

import { answerPing } from "./pong";
import { floorText } from "./shell";

// Hermetic: no server runs here, so answer /api/me with an onboarded viewer (screens are guarded client-side).
test.beforeEach(async ({ page }) => {
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404 }));
  await page.routeWebSocket(/\/ws$/, ws => {
    ws.onMessage(data => {
      if (typeof data === "string" || answerPing(ws, data)) return;
      const message = fromBinary(ClientMessageSchema, new Uint8Array(data));
      if (message.body.case !== "joinWorld") return;
      ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, {
        scope: { worldId: "loft", floorId: "1" },
        body: { case: "snapshot", value: { seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "hall-1f" } } },
      }))));
    });
  });
  await page.route("**/api/me", (route) =>
    route.fulfill({
      json: {
        id: "0190f5a2-7b3c-7def-8000-000000000001",
        email: "luna@example.com",
        role: "USER",
        nickname: { name: "루나", tag: "1234", display: "루나#1234" },
        avatar: avatarManifest.default,
        onboarding: "COMPLETE",
      },
    }),
  );
});

test("home keeps the localized document title and shows identity without a HUD wordmark", async ({ page }) => {
  await page.goto("/");

  await expect(page).toHaveTitle(ko.app.name);
  const hud = page.locator("[data-shell-hud]");
  await expect(hud.locator("[data-display-name]")).toHaveText("루나#1234");
  await expect(hud.getByText(ko.app.shortName, { exact: true })).toHaveCount(0);
  await expect(hud.getByText(ko.app.name, { exact: true })).toHaveCount(0);
  await expect(hud.getByRole("group", { name: floorText(1), exact: true })).toBeVisible();
});
