import { expect, test } from "./support/diagnostics";

import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };

import { devLogin, fetchViewer, uniqueEmail } from "./dev-login";
import { openAvatarEditor, openProfileSettings, openAccountDelete, openLogout, settingsEntry, expectHomeIdentity } from "./support/settings";

// Live: the real server (Spring profile `e2e`, PostgreSQL) behind the Vite proxy, started by
// playwright.live.config.ts (`corepack pnpm e2e:live` from the repo root). Google is replaced by
// POST /api/dev/login; everything after the login is the production code path.


test("first login → nickname → avatar → connected home → rename keeps the tag → logout", async ({ page }) => {
  await devLogin(page, uniqueEmail("flow"));

  // No nickname yet: every screen sends the viewer to onboarding.
  await page.goto("/");
  await expect(page).toHaveURL(/\/onboarding$/u);
  await page.getByRole("textbox", { name: ko.nickname.label }).fill("루나");
  await page.getByRole("button", { name: ko.onboarding.submit }).click();
  await expect(page.getByText(ko.onboarding.saved.lead)).toBeVisible();
  await page.getByRole("button", { name: ko.onboarding.saved.next }).click();

  // Avatar step (M2): the server still refuses /ws until the avatar is set; a reload stays on this step.
  await expect(page.getByRole("heading", { level: 1, name: ko.onboarding.avatar.title })).toBeVisible();
  expect((await fetchViewer(page)).onboarding).toBe("AVATAR");
  await page.reload();
  await expect(page.getByRole("heading", { level: 1, name: ko.onboarding.avatar.title })).toBeVisible();
  await page.getByText(ko.avatar.hair.color.mint, { exact: true }).click();
  await page.getByText(ko.avatar.accessory.headphones, { exact: true }).click();
  await page.getByRole("button", { name: ko.onboarding.avatar.submit }).click();

  // Home: the socket is open and the top-right corner shows the full display name.
  await expect(page).toHaveURL(/\/$/u);
  const indicator = page.getByTestId("connection-indicator");
  await expect(indicator).toHaveAttribute("data-status", "open", { timeout: 15_000 });
  // M2b: the pill shows only the connection state; the clock offset stays internal.
  await expect(indicator).toHaveText(ko.connection.status.open);
  const viewer = await fetchViewer(page);
  expect(viewer.onboarding).toBe("COMPLETE");
  expect(viewer.avatar).toMatchObject({ hairColor: "mint", accessory: "headphones" });
  const tag = viewer.nickname?.tag ?? "";
  expect(tag).toMatch(/^\d{4}$/u);
  const settingsLink = settingsEntry(page);
  await expect(settingsLink).toBeVisible();
  await expectHomeIdentity(page, `루나#${tag}`);

  // Settings: change the avatar, then rename (keeps the tag).
  await settingsLink.click();
  await expect(page).toHaveURL(/\/settings$/u);
  const avatarSection = await openAvatarEditor(page);
  await avatarSection.getByText(ko.avatar.outfit.puffer, { exact: true }).click();
  await avatarSection.getByRole("button", { name: ko.settings.avatar.submit }).click();
  await expect(avatarSection.getByRole("status")).toHaveText(ko.settings.avatar.saved);
  expect((await fetchViewer(page)).avatar?.outfit).toBe("puffer");

  await openProfileSettings(page);
  await page.getByRole("textbox", { name: ko.settings.nickname.newName }).fill("별빛");
  await page.getByRole("button", { name: ko.settings.nickname.submit }).click();
  await expect(page.getByRole("status").filter({ hasText: "별빛" })).toHaveText(
    ko.settings.nickname.renamed.replace("{{display}}", `별빛#${tag}`),
  );
  expect((await fetchViewer(page)).nickname?.tag).toBe(tag);

  // Logout ends the session: /login, and the API is anonymous again.
  await openLogout(page);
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
  await page.getByRole("button", { name: ko.onboarding.saved.next }).click();
  await page.getByRole("button", { name: ko.onboarding.avatar.submit }).click();
  await expect(page.getByTestId("connection-indicator")).toHaveAttribute("data-status", "open", { timeout: 15_000 });
  const before = await fetchViewer(page);

  await openAccountDelete(page);
  await page.getByRole("button", { name: ko.deleteAccount.button }).click();
  const dialog = page.getByRole("alertdialog", { name: ko.deleteAccount.dialog.title });
  // The app can reach /login before the DELETE response arrives: once the delete commits, its socket
  // closes 4401 and its in-flight GET /api/me gets 401, while the server is still running the
  // AFTER_COMMIT cleanups on the DELETE request. That late response expires XSRF-TOKEN, so wait for it
  // before logging in again, or it wipes the cookie the next login reads (FX3, #575).
  const deleted = page.waitForResponse(
    (response) => response.request().method() === "DELETE" && new URL(response.url()).pathname === "/api/me",
  );
  await dialog.getByRole("button", { name: ko.deleteAccount.dialog.confirm }).click();
  const deleteResponse = await deleted;
  expect(deleteResponse.status()).toBe(204);
  await deleteResponse.finished();
  await expect(page).toHaveURL(/\/login$/u);
  expect((await page.request.get("/api/me")).status()).toBe(401);

  // Same Google account again: a brand-new account that has to pick a nickname.
  await devLogin(page, email);
  const after = await fetchViewer(page);
  expect(after.id).not.toBe(before.id);
  expect(after.nickname).toBeNull();
  expect(after.avatar).toBeNull();
  await page.goto("/");
  await expect(page).toHaveURL(/\/onboarding$/u);
});
