import { expect, type Page, type Locator } from "@playwright/test";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

type Item = keyof typeof ko.management.tabs;
const category: Record<Item, keyof typeof ko.management.groups> = {
  basic: "studio", design: "studio", door: "studio",
  playlist: "music", queue: "music", regulars: "people", kick: "people",
  announcements: "announcements",
};
/** Desktop exposes all items; phone first opens the item's category. */
export async function selectComputerTab(surface: Page | Locator, item: Item) {
  await expect(surface.locator(".game-window-grouped-nav")).toBeVisible();
  const dialog = surface.getByRole("dialog", { name: ko.computer.manageTitle });
  const root = await dialog.count() ? dialog : surface;
  const group = root.getByRole("button", { name: ko.management.groups[category[item]], exact: true });
  if (await group.isVisible()) await group.click();
  const tab = root.getByRole("tab", { name: ko.management.tabs[item], exact: true });
  if (await tab.isVisible()) {
    await tab.click();
    await expect(tab).toHaveAttribute("aria-selected", "true");
  } else {
    await expect(group).toHaveAttribute("aria-pressed", "true");
  }
}
