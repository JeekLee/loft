import { expect, test } from "@playwright/test";

import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

// Hermetic: no server runs here, so answer /api/me with an onboarded viewer (screens are guarded client-side).
test.beforeEach(async ({ page }) => {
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

test("home shows the localized title", async ({ page }) => {
  await page.goto("/");

  await expect(page).toHaveTitle(ko.app.name);
  await expect(page.getByRole("heading", { level: 1, name: ko.app.shortName })).toBeVisible();
});
