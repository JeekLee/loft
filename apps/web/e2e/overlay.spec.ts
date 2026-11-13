import { expect, test } from "./hermetic-fixtures";
import { gotoFixture } from "./support";

for (const reverse of [false, true]) {
  test(`overlay stack and native keyboard boundaries (${reverse ? "window above legacy" : "legacy above window"})`, async ({
    page,
  }) => {
    const openParent = page.getByRole("button", { name: "open parent", exact: true });
    await gotoFixture(page, `/test/fixtures/overlay/index.html${reverse ? "?reverse" : ""}`, { ready: openParent });
    await openParent.click();
    const parent = page.getByRole("dialog", { name: "Parent", exact: true });
    const parentFirst = reverse
      ? parent.getByRole("button", { name: "open child", exact: true })
      : parent.getByRole("button", { name: "닫기" });
    const parentLast = reverse
      ? parent.getByRole("button", { name: "닫기" })
      : parent.getByRole("button", { name: "open child", exact: true });
    await parentLast.focus();
    await page.keyboard.press("Tab");
    await expect(parentFirst).toBeFocused();
    await page.keyboard.press("Shift+Tab");
    await expect(parentLast).toBeFocused();
    await page.getByRole("button", { name: "open child", exact: true }).click();
    const child = page.getByRole("dialog", { name: "Child", exact: true });
    const childFirst = reverse
      ? child.getByRole("button", { name: "닫기" })
      : child.getByRole("button", { name: "child action" });
    const childLast = reverse
      ? child.getByRole("button", { name: "child action" })
      : child.getByRole("button", { name: "닫기" });
    await childLast.focus();
    await page.keyboard.press("Tab");
    await expect(childFirst).toBeFocused();
    await page.keyboard.press("Shift+Tab");
    await expect(childLast).toBeFocused();
    // Hit testing verifies the child is actually painted above the inert parent.
    const visibleAbove = await childFirst.evaluate((button) => {
      const rect = button.getBoundingClientRect();
      return button.contains(
        document.elementFromPoint(
          rect.x + rect.width / 2,
          rect.y + rect.height / 2,
        ),
      );
    });
    expect(visibleAbove).toBe(true);
    await page.keyboard.press("Escape");
    await expect(child).toHaveCount(0);
    await expect(parent).toBeVisible();
    await expect(
      parent.getByRole("button", { name: "open child", exact: true }),
    ).toBeFocused();
    await page.keyboard.press("Escape");
    await expect(parent).toHaveCount(0);
    await expect(
      page.getByRole("button", { name: "open parent", exact: true }),
    ).toBeFocused();
  });
}
