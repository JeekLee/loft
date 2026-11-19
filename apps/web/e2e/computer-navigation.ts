import { expect, type Page, type Locator } from "@playwright/test";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

type Item = keyof typeof ko.management.tabs;
const category: Record<Item, keyof typeof ko.management.groups> = {
  basic: "studio", design: "studio", door: "studio",
  playlist: "music", queue: "music", regulars: "people", kick: "people",
  announcements: "inform", gatherings: "inform",
};
/**
 * Desktop exposes all items as tabs; phone first opens the item's category (a group button), whose panel then shows
 * the item. Waits for the grouped nav, then for whichever control that layout renders (`or`), so a slow first
 * render never picks the wrong branch (M21 F15: `isVisible()`/`count()` were instantaneous decisions).
 */
export async function selectComputerTab(surface: Page | Locator, item: Item) {
  const nav = surface.locator(".game-window-grouped-nav");
  await expect(nav).toBeVisible();
  const tab = nav.getByRole("tab", { name: ko.management.tabs[item], exact: true });
  const group = nav.getByRole("button", { name: ko.management.groups[category[item]], exact: true });
  await expect(tab.or(group).first()).toBeVisible();
  if (await tab.isVisible()) {
    // Desktop (or a phone group already open): the item is a tab.
    await tab.click();
    await expect(tab).toHaveAttribute("aria-selected", "true");
    return;
  }
  await group.click();
  await expect(group).toHaveAttribute("aria-pressed", "true");
  // A phone category with several items shows them as tabs once open; a single-item category (announcements) is the item.
  if (await tab.count()) {
    await tab.click();
    await expect(tab).toHaveAttribute("aria-selected", "true");
  }
}
