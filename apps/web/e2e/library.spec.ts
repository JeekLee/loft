import { readFileSync } from "node:fs";
import { expect, test } from "./hermetic-fixtures";
import { gotoFixture } from "./support";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
const evidence = process.env.LOFT_B2_EVIDENCE;
for (const viewport of [{ width: 1920, height: 1080 }, { width: 412, height: 915 }]) {
  test(`bag library flows at ${viewport.width}`, async ({ page }) => {
    await page.setViewportSize(viewport);
    // READY comes in a later task after bind() returns (the real SDK posts it from the iframe); setTimeout 0 keeps
    // that macrotask ordering without a wall-clock latency.
    await page.addInitScript(() => {
      const Widget = Object.assign(() => ({ bind(event: string, cb: () => void) { if (event === "READY") setTimeout(cb, 0); }, unbind() {}, pause() {}, getCurrentSound(cb: (s: object) => void) { cb({ title: "Flickermood", policy: "ALLOW" }); }, getDuration(cb: (n: number) => void) { cb(252000); } }), { Events: { READY: "READY", ERROR: "ERROR" } });
      Object.assign(window, { SC: { Widget } });
    });
    await page.route("https://w.soundcloud.com/player/**", route => route.fulfill({ contentType: "text/html", body: "<html></html>" }));
    await gotoFixture(page, "/e2e/fixtures/library.html");
    await expect(page.getByText("Flickermood", { exact: true }).first()).toBeVisible();
    if (viewport.width > 767) await page.getByRole("treeitem", { name: /로파이/ }).click();
    else { await page.getByRole("button", { name: /작업용.*곡/ }).click(); await page.getByRole("button", { name: /로파이.*곡/ }).click(); }
    await expect(page.getByText(ko.library.unplayable)).toBeVisible();
    await expect(page.getByRole("button", { name: ko.inventory.enqueue })).toHaveCount(0);
    if (viewport.width > 767) {
      const path = await page.locator(".bag-desktop-path").boundingBox();
      const search = await page.getByRole("textbox", { name: ko.library.search }).boundingBox();
      const add = await page.getByRole("button", { name: ko.library.add }).boundingBox();
      expect(path!.y + path!.height / 2).toBeCloseTo(search!.y + search!.height / 2, 0);
      expect(add!.y).toBe(search!.y);
    }
    if (evidence) await page.screenshot({ path: `${evidence}/bag-${viewport.width}.png` });
    await page.getByRole("button", { name: ko.library.add }).click();
    await page.getByRole("button", { name: ko.library.addLink, exact: true }).click();
    const link = page.getByRole("dialog", { name: ko.library.linkTitle });
    await link.getByRole("textbox").fill("Listen to Flickermood by Forss https://on.soundcloud.com/abc123");
    await expect(link.getByRole("button", { name: "가방에 담기 · 1개 폴더" })).toBeEnabled();
    if (viewport.width <= 767) {
      const sheet = await link.boundingBox();
      expect(sheet!.x).toBe(0);
      expect(sheet!.width).toBe(viewport.width);
      expect(sheet!.y + sheet!.height).toBe(viewport.height);
    }
    if (evidence) await page.screenshot({ path: `${evidence}/link-${viewport.width}.png` });
    await link.getByRole("checkbox", { name: "밤 산책", exact: true }).check();
    await link.getByRole("button", { name: "가방에 담기 · 2개 폴더" }).click();
    await expect(page.getByText(ko.library.duplicate)).toBeVisible();
    if (viewport.width <= 767) await page.getByRole("button", { name: "Flickermood 더보기" }).click();
    await page.getByRole("button", { name: ko.library.organize, exact: true }).click();
    const organize = page.getByRole("dialog", { name: ko.library.organize });
    await organize.getByRole("button", { name: ko.library.newFolder }).click();
    await organize.getByLabel(ko.library.folderName).fill("새 작업");
    await organize.getByRole("button", { name: ko.library.create }).click();
    await expect(organize.getByRole("checkbox", { name: "새 작업", exact: true })).toBeChecked();
    await organize.getByRole("button", { name: ko.library.apply, exact: true }).click();
    if (viewport.width <= 767) await page.getByRole("button", { name: "Flickermood 더보기" }).click();
    await page.getByRole("button", { name: ko.library.removeFromFolder }).click();
    await expect(page.getByText("Flickermood", { exact: true })).toHaveCount(0);
    await page.getByRole("button", { name: ko.library.add }).click();
    await page.getByRole("button", { name: /mp3 올리기/u }).click();
    const upload = page.getByRole("form", { name: ko.upload.form.title });
    await upload.locator('input[type=file]').first().setInputFiles({ name: "new.mp3", mimeType: "audio/mpeg", buffer: Buffer.from("fake mp3 bytes") });
    await upload.locator('input[type=file]').last().setInputFiles({ name: "cover.png", mimeType: "image/png", buffer: readFileSync("public/apple-touch-icon.png") });
    await upload.getByLabel(ko.upload.form.songTitle, { exact: true }).fill("새 mp3");
    await upload.getByRole("button", { name: ko.upload.form.submit, exact: true }).click();
    await expect(page.getByText("새 mp3", { exact: true }).first()).toBeVisible();
    const covered = page.locator(".bag-song-select").filter({ hasText: "새 mp3" });
    await covered.click();
    await expect(covered.locator("img")).toBeVisible();
    await expect.poll(() => covered.locator("img").evaluate((image: HTMLImageElement) => image.naturalWidth)).toBeGreaterThan(0);
    if (viewport.width > 767) await expect(page.locator(".bag-detail img")).toBeVisible();
    if (evidence) await page.screenshot({ animations: "disabled", path: `${evidence}/covered-mp3-${viewport.width}.png` });
    if (viewport.width > 767) await page.getByRole("treeitem", { name: /전체 곡/u }).click();
    else { await page.getByRole("button", { name: ko.library.up }).click(); await page.getByRole("button", { name: ko.library.up }).click(); }
    if (viewport.width <= 767) await page.getByRole("button", { name: "Flickermood 더보기" }).click();
    else await page.getByRole("button", { name: /곡 커버 Flickermood/u }).click();
    await page.getByRole("button", { name: ko.library.deleteItem, exact: true }).click();
    const confirm = page.getByRole("dialog", { name: ko.library.deleteItem, exact: true });
    await expect(confirm.getByText("'Flickermood'를 가방에서 지울까요?")).toBeVisible();
    await confirm.getByRole("button", { name: ko.library.deleteItem, exact: true }).click();
    await expect(page.getByText("Flickermood", { exact: true })).toHaveCount(0);
    await expect(page.getByRole("dialog", { name: ko.inventory.title })).toBeVisible();
    if (viewport.width <= 767) await page.getByRole("button", { name: "새 mp3 더보기" }).click();
    else await page.locator(".bag-song-select").filter({ hasText: "새 mp3" }).click();
    await page.getByRole("button", { name: ko.library.deleteItem, exact: true }).click();
    await page.getByRole("button", { name: ko.upload.delete.confirm, exact: true }).click();
    await expect(page.getByText("새 mp3", { exact: true })).toHaveCount(0);
  });
}
