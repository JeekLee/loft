import { expect, test } from "./hermetic-fixtures";
import { gotoFixture } from "./support";

import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

// Hermetic: no server; the visitor is logged out.
test.beforeEach(async ({ page }) => {
  await page.route("**/api/me", (route) =>
    route.fulfill({ status: 401, json: { code: "COM-401", message: "Unauthorized", timestamp: "2026-11-04T00:00:00Z" } }),
  );
});

test("a logged-out visitor sees the wordmark and the Google button", async ({ page }) => {
  const wordmark = page.getByRole("heading", { level: 1, name: ko.app.name });
  await gotoFixture(page, "/", { ready: wordmark });

  await expect(page).toHaveURL(/\/login$/u);
  await expect(wordmark).toBeVisible();
  const google = page.getByRole("link", { name: ko.login.continueWithGoogle });
  await expect(google).toHaveAttribute("href", "/oauth2/authorization/google");
  await expect(page.getByRole("alert")).toHaveCount(0);
});

test("a denied Google sign-in explains why", async ({ page }) => {
  const alert = page.getByRole("alert");
  await gotoFixture(page, "/login?error=access_denied", { ready: alert });

  await expect(alert).toContainText(ko.login.error.accessDenied.title);
  await expect(page.getByRole("link", { name: ko.login.continueWithGoogle })).toBeVisible();
});
