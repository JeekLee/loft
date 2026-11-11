import { expect, test } from "@playwright/test";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
for (const viewport of [{ width: 1920, height: 1080 }, { width: 412, height: 915 }]) {
  for (const playlist of [false, true]) test(`cross-folder ${playlist ? "playlist" : "queue"} batch at ${viewport.width}`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await page.goto(`/e2e/fixtures/multi-select-add.html${playlist ? "?playlist" : ""}`);
    const dialog = page.getByRole("dialog");
    await expect(dialog).toBeVisible();
    if (viewport.width < 767) { const bounds = await dialog.boundingBox(); expect(bounds!.y).toBe(0); expect(bounds!.height).toBe(viewport.height); }
    if (viewport.width > 767) await dialog.getByRole("treeitem", { name: /로파이/ }).click();
    else { await dialog.getByRole("button", { name: /작업용.*곡/ }).click(); await dialog.getByRole("button", { name: /로파이.*곡/ }).click(); }
    await dialog.getByRole("checkbox", { name: "Flickermood" }).check();
    if (viewport.width > 767) await dialog.getByRole("treeitem", { name: /밤 산책/ }).click();
    else { await dialog.getByRole("button", { name: ko.library.up }).click(); await dialog.getByRole("button", { name: ko.library.up }).click(); await dialog.getByRole("button", { name: /밤 산책.*곡/ }).click(); }
    await dialog.getByRole("checkbox", { name: "느린 오후" }).check();
    await expect(dialog.getByText("2곡 골랐어요")).toBeVisible();
    if (viewport.width < 767) {
      const row = await dialog.locator("[data-bag-pick-row]").boundingBox();
      expect(row!.height).toBeGreaterThanOrEqual(44);
      const bar = await dialog.locator("[data-bag-selection-bar]").boundingBox();
      expect(bar!.y + bar!.height).toBeLessThanOrEqual(viewport.height);
    }
    if (process.env.LOFT_F1_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_F1_EVIDENCE}/${playlist ? "playlist" : "queue"}-${viewport.width}.png` });
    await dialog.getByRole("button", { name: "2곡 넣기" }).click();
    await expect(dialog).toHaveCount(0);
    const requests = await page.evaluate(() => (window as unknown as { __multiSelectFixture: { requests: unknown[] } }).__multiSelectFixture.requests);
    expect(requests).toHaveLength(1);
    expect(requests[0]).toMatchObject({ studioId: "public-1", target: playlist ? "PLAYLIST" : "QUEUE", itemIds: ["track", expect.any(String)] });
  });
  test(`partial cap retains skipped selection at ${viewport.width}`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await page.goto("/e2e/fixtures/multi-select-add.html?partial");
    await page.getByRole("checkbox", { name: "Flickermood" }).check();
    await page.getByRole("checkbox", { name: "느린 오후" }).check();
    await page.getByRole("button", { name: "2곡 넣기" }).click();
    await expect(page.getByRole("status")).toHaveText("1곡만 넣었어요. 큐에는 한 사람당 5곡까지 넣을 수 있어요.");
    await expect(page.getByRole("checkbox", { name: "느린 오후" })).toBeChecked();
    await expect(page.getByRole("checkbox", { name: "Flickermood" })).toBeDisabled();
    if (process.env.LOFT_F1_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_F1_EVIDENCE}/partial-${viewport.width}.png` });
  });
}
for (const width of [1920, 412]) test(`long bag scroll keeps the selection bar reachable at ${width}`, async ({ page }) => {
  await page.setViewportSize({ width, height: 915 });
  await page.goto("/e2e/fixtures/multi-select-add.html?long");
  await page.getByRole("checkbox", { name: "Long 1", exact: true }).check();
  await page.getByRole("checkbox", { name: "Long 40", exact: true }).scrollIntoViewIfNeeded();
  const bar = page.locator("[data-bag-selection-bar]");
  await expect(bar.getByRole("button", { name: "1곡 넣기" })).toBeInViewport();
  await page.getByRole("checkbox", { name: "Long 40", exact: true }).check();
  await expect(bar.getByRole("button", { name: "2곡 넣기" })).toBeInViewport();
});
