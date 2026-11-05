import { type Page } from "@playwright/test";
import ko from "../../../src/shared/lib/i18n/ko.json" with { type: "json" };

export async function openStudioSettings(page: Page) {
  await page.goto("/settings?tab=studio");
}
export async function openAccountDelete(page: Page) {
  await page.goto("/settings?tab=account");
}
export async function openAvatarEditor(page: Page) {
  await page.goto("/#my-uploads");
  await page.getByRole("tab", { name: ko.inventory.avatar, exact: true }).click();
  return page.getByRole("dialog", { name: ko.inventory.title });
}
export async function openProfileSettings(page: Page) {
  await page.goto("/settings?tab=profile");
}
export async function openUploads(page: Page) {
  await page.goto("/#my-uploads");
}
export function uploadList(page: Page) {
  return page.getByRole("listbox", { name: ko.upload.listLabel });
}
export async function openLogout(page: Page) {
  await openAccountDelete(page);
}


export function settingsEntry(page: Page) {
  return page.getByRole("link", { name: ko.settingsWindow.title });
}
export async function expectHomeIdentity(page: Page, display: string) {
  await page.locator("[data-shell-hud]").getByText(display, { exact: true }).waitFor();
}

export function worldLocation(page: Page) {
  return page.locator("[data-shell-location]");
}
