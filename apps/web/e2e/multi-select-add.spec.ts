import { expect, test } from "./hermetic-fixtures";
import { gotoFixture } from "./support";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
for (const viewport of [{ width: 1920, height: 1080 }, { width: 412, height: 915 }]) {
  for (const playlist of [false, true]) test(`cross-folder ${playlist ? "playlist" : "queue"} batch at ${viewport.width}`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await gotoFixture(page, `/e2e/fixtures/multi-select-add.html${playlist ? "?playlist" : ""}`);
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
    await gotoFixture(page, "/e2e/fixtures/multi-select-add.html?partial");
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
  await gotoFixture(page, "/e2e/fixtures/multi-select-add.html?long");
  await page.getByRole("checkbox", { name: "Long 1", exact: true }).check();
  await page.getByRole("checkbox", { name: "Long 40", exact: true }).scrollIntoViewIfNeeded();
  const bar = page.locator("[data-bag-selection-bar]");
  await expect(bar.getByRole("button", { name: "1곡 넣기" })).toBeInViewport();
  await page.getByRole("checkbox", { name: "Long 40", exact: true }).check();
  await expect(bar.getByRole("button", { name: "2곡 넣기" })).toBeInViewport();
});

// Touch context and normal pointer clicks reproduce the phone upload-link interception.
test.describe("phone bag flow", () => {
  test.use({ viewport: { width: 412, height: 915 }, hasTouch: true });
  for (const mode of ["queue", "playlist", "admin"]) test(`every ${mode} row remains clear of the upload link`, async ({ page }) => {
    await gotoFixture(page, `/e2e/fixtures/multi-select-add.html?long${mode === "queue" ? "" : `&playlist&${mode}`}`);
    const dialog = page.getByRole("dialog");
    const rows = dialog.locator("[data-bag-pick-row]");
    await expect(rows).toHaveCount(43);
    const upload = dialog.getByRole("link", { name: ko.playback.add.newUpload });
    if (mode !== "queue") await expect(upload).toHaveCount(0);
    if (process.env.LOFT_PF_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_PF_EVIDENCE}/${mode}-412.png` });
    for (const row of await rows.all()) {
      const checkbox = row.getByRole("checkbox");
      await checkbox.scrollIntoViewIfNeeded();
      if (mode === "queue") {
        const linkBox = await upload.boundingBox();
        const rowBoxes = await rows.evaluateAll(elements => elements.map(element => { const { x, y, width, height } = element.getBoundingClientRect(); return { x, y, width, height }; }));
        expect(linkBox).not.toBeNull();
        for (const box of rowBoxes) expect(linkBox!.x >= box.x + box.width || linkBox!.x + linkBox!.width <= box.x || linkBox!.y >= box.y + box.height || linkBox!.y + linkBox!.height <= box.y).toBe(true);
      }
      if (await checkbox.isDisabled()) continue;
      await checkbox.click();
      await expect(checkbox).toBeChecked();
      await expect(dialog.locator("[data-bag-selection-bar]").getByRole("button", { name: /곡 넣기/ })).toBeInViewport();
    }
    if (mode === "queue") {
      await upload.scrollIntoViewIfNeeded();
      await expect(upload).toBeInViewport();
      const linkBox = (await upload.boundingBox())!;
      const barBox = (await dialog.locator("[data-bag-selection-bar]").boundingBox())!;
      expect(linkBox.height).toBeGreaterThanOrEqual(44);
      expect(linkBox.y + linkBox.height).toBeLessThanOrEqual(barBox.y);
    }
    if (process.env.LOFT_PF_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_PF_EVIDENCE}/${mode}-scrolled-412.png` });
  });
});
