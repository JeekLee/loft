import { expect, test } from "@playwright/test";

import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };

import { devLogin, fetchViewer, uniqueEmail } from "./dev-login";

// Live: the real server (Spring profile `e2e`, PostgreSQL) behind the Vite proxy, started by
// playwright.live.config.ts (`corepack pnpm e2e:live` from the repo root). Google is replaced by
// POST /api/dev/login; everything after the login is the production code path.

const displayPattern = (name: string) => new RegExp(`^${name}#(\\d{4})$`, "u");

test("first login → onboarding → connected home → rename keeps the tag → logout", async ({ page }) => {
  await devLogin(page, uniqueEmail("flow"));

  // No nickname yet: every screen sends the viewer to onboarding.
  await page.goto("/");
  await expect(page).toHaveURL(/\/onboarding$/u);
  await page.getByRole("textbox", { name: ko.nickname.label }).fill("루나");
  await page.getByRole("button", { name: ko.onboarding.submit }).click();
  await expect(page.getByText(ko.onboarding.saved.lead)).toBeVisible();
  await page.getByRole("button", { name: ko.onboarding.saved.enter }).click();

  // Home: the socket is open and the top-right corner shows the full display name.
  await expect(page).toHaveURL(/\/$/u);
  const indicator = page.getByTestId("connection-indicator");
  await expect(indicator).toHaveAttribute("data-status", "open", { timeout: 15_000 });
  await expect(indicator).toContainText(ko.connection.status.open);
  await expect(indicator).toContainText(/-?\d+ms/u, { timeout: 15_000 });
  const viewer = await fetchViewer(page);
  const tag = viewer.nickname?.tag ?? "";
  expect(tag).toMatch(/^\d{4}$/u);
  const settingsLink = page.getByRole("link", { name: ko.home.openSettings.replace("{{display}}", `루나#${tag}`) });
  await expect(settingsLink).toBeVisible();
  await expect(settingsLink).toHaveText(displayPattern("루나"));

  // Settings: rename keeps the tag.
  await settingsLink.click();
  await expect(page).toHaveURL(/\/settings$/u);
  await page.getByRole("textbox", { name: ko.settings.nickname.newName }).fill("별빛");
  await page.getByRole("button", { name: ko.settings.nickname.submit }).click();
  await expect(page.getByRole("status").filter({ hasText: "별빛" })).toHaveText(
    ko.settings.nickname.renamed.replace("{{display}}", `별빛#${tag}`),
  );
  expect((await fetchViewer(page)).nickname?.tag).toBe(tag);

  // Logout ends the session: /login, and the API is anonymous again.
  await page.getByRole("button", { name: ko.logout.button }).click();
  await expect(page).toHaveURL(/\/login$/u);
  expect((await page.request.get("/api/me")).status()).toBe(401);
  await page.goto("/settings");
  await expect(page).toHaveURL(/\/login$/u);
});

test("deleting the account then logging in again starts a new account", async ({ page }) => {
  const email = uniqueEmail("delete");
  await devLogin(page, email);
  await page.goto("/onboarding");
  await page.getByRole("textbox", { name: ko.nickname.label }).fill("솔라");
  await page.getByRole("button", { name: ko.onboarding.submit }).click();
  await page.getByRole("button", { name: ko.onboarding.saved.enter }).click();
  await expect(page.getByTestId("connection-indicator")).toHaveAttribute("data-status", "open", { timeout: 15_000 });
  const before = await fetchViewer(page);

  await page.goto("/settings");
  await page.getByRole("button", { name: ko.deleteAccount.button }).click();
  const dialog = page.getByRole("alertdialog", { name: ko.deleteAccount.dialog.title });
  await dialog.getByRole("button", { name: ko.deleteAccount.dialog.confirm }).click();
  await expect(page).toHaveURL(/\/login$/u);
  expect((await page.request.get("/api/me")).status()).toBe(401);

  // Same Google account again: a brand-new account that has to pick a nickname.
  await devLogin(page, email);
  const after = await fetchViewer(page);
  expect(after.id).not.toBe(before.id);
  expect(after.nickname).toBeNull();
  await page.goto("/");
  await expect(page).toHaveURL(/\/onboarding$/u);
});
