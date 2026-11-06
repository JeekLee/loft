import { expect, test } from "./hermetic-fixtures";

import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

// Hermetic: no server; the visitor is logged out.
test.beforeEach(async ({ page }) => {
  await page.route("**/api/me", (route) =>
    route.fulfill({ status: 401, json: { code: "COM-401", message: "Unauthorized", timestamp: "2026-11-04T00:00:00Z" } }),
  );
});

test("a logged-out visitor sees the wordmark and the Google button", async ({ page }) => {
  await page.goto("/");

  await expect(page).toHaveURL(/\/login$/u);
  await expect(page.getByRole("heading", { level: 1, name: ko.app.name })).toBeVisible();
  const google = page.getByRole("link", { name: ko.login.continueWithGoogle });
  await expect(google).toHaveAttribute("href", "/oauth2/authorization/google");
  await expect(page.getByRole("alert")).toHaveCount(0);
});

test("a denied Google sign-in explains why", async ({ page }) => {
  await page.goto("/login?error=access_denied");

  await expect(page.getByRole("alert")).toContainText(ko.login.error.accessDenied.title);
  await expect(page.getByRole("link", { name: ko.login.continueWithGoogle })).toBeVisible();
});
