import { expect, test } from "@playwright/test";

import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

test("home shows the localized title", async ({ page }) => {
  await page.goto("/");

  await expect(page.getByRole("heading", { level: 1, name: ko.home.title })).toBeVisible();
});
