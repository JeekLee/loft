import { test, type Page } from "@playwright/test";
import ko from "../../../src/shared/lib/i18n/ko.json" with { type: "json" };
// Config metadata and the webServer env come from the same resolved flag.
const uiV2 = () => test.info().config.metadata.uiV2 === true;

export async function openStudioSettings(page: Page) {
  await page.goto(uiV2() ? "/settings?tab=studio" : "/settings");
}
export async function openAccountDelete(page: Page) {
  await page.goto(uiV2() ? "/settings?tab=account" : "/settings");
}
export async function openAvatarEditor(page: Page) {
  if (uiV2()) {
    await page.goto("/#my-uploads");
    await page.getByRole("tab", { name: ko.inventory.avatar, exact: true }).click();
    return page.getByRole("dialog", { name: ko.inventory.title });
  }
  return page.getByRole("region", { name: ko.settings.avatar.heading });
}
export async function openProfileSettings(page: Page) {
  if (uiV2()) await page.goto("/settings?tab=profile");
}
export async function openUploads(page: Page) {
  await page.goto(uiV2() ? "/#my-uploads" : "/settings");
}
export function uploadList(page: Page) {
  return page.getByRole(uiV2() ? "listbox" : "list", { name: ko.upload.listLabel });
}
export async function openLogout(page: Page) {
  if (uiV2()) await openAccountDelete(page);
}


export function settingsEntry(page: Page, display: string) {
  return page.getByRole("link", { name: uiV2() ? ko.settingsWindow.title : ko.home.openSettings.replace("{{display}}", display) });
}
export async function expectHomeIdentity(page: Page, display: string) {
  if (uiV2()) await page.locator("[data-shell-hud]").getByText(display, { exact: true }).waitFor();
}

export function worldLocation(page: Page) {
  return uiV2() ? page.locator("[data-shell-location]") : page.getByRole("region", { name: ko.world.map.region });
}
