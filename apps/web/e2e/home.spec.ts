import { Facing } from "@loft/protocol";
import { expect, test } from "./hermetic-fixtures";

import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

import { fakeWorld, gotoWorld } from "./support";
import { floorText } from "./shell";

// Hermetic: no server runs here, so answer /api/me with an onboarded viewer (screens are guarded client-side).
test.beforeEach(async ({ page }) => {
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404 }));
  await fakeWorld(page, {
    snapshot: () => ({ seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "hall-1f" },
      // The own presence (as the server always sends it) makes the first map observable for gotoWorld.
      presences: [{ userId: "me", displayName: "루나", tag: "1234", x: 144, y: 144, facing: Facing.DOWN, appearance: avatarManifest.default }] }),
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
  await gotoWorld(page, { mapId: "hall-1f" });

  await expect(page).toHaveTitle(ko.app.name);
  const hud = page.locator("[data-shell-hud]");
  await expect(hud.locator("[data-display-name]")).toHaveText("루나#1234");
  await expect(hud.getByText(ko.app.shortName, { exact: true })).toHaveCount(0);
  await expect(hud.getByText(ko.app.name, { exact: true })).toHaveCount(0);
  await expect(hud.getByRole("group", { name: floorText(1), exact: true })).toBeVisible();
});
