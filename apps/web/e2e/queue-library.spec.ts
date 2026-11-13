import { expect, test } from "./hermetic-fixtures";
import { gotoFixture } from "./support";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
for (const viewport of [{ width: 1920, height: 1080 }, { width: 412, height: 915 }]) {
  test(`queue from bag at ${viewport.width}`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await gotoFixture(page, "/e2e/fixtures/queue-library.html");
    const dialog = page.getByRole("dialog", { name: ko.playback.add.title });
    await expect(dialog.getByRole("tab", { name: ko.playback.add.bagTab })).toHaveAttribute("aria-selected", "true");
    const song = dialog.locator("li").filter({ has: page.getByText("Flickermood", { exact: true }) });
    await song.getByRole("checkbox", { name: "Flickermood" }).check();
    await dialog.getByRole("button", { name: "1곡 넣기" }).click();
    await expect(song.getByText(ko.playback.multiAdd.already)).toBeVisible();
    await expect(dialog).toBeVisible();
    await expect(song.getByRole("checkbox")).toBeDisabled();
    const dead = dialog.locator("li").filter({ has: page.getByText("old demo", { exact: true }) });
    await expect(dead.getByRole("checkbox")).toBeDisabled();
    if (viewport.width > 767) await dialog.getByRole("treeitem", { name: /로파이/ }).click();
    else { await dialog.getByRole("button", { name: /작업용.*곡/ }).click(); await dialog.getByRole("button", { name: /로파이.*곡/ }).click(); }
    await expect(song.getByText(ko.playback.multiAdd.already)).toBeVisible();
    if (process.env.LOFT_B4_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_B4_EVIDENCE}/queue-${viewport.width}.png` });
    if (viewport.width > 767) await dialog.getByRole("treeitem", { name: /작업용/ }).click();
    else await dialog.getByRole("button", { name: ko.library.up }).click();
    await dialog.getByRole("searchbox").fill("느린 오후");
    const mp3 = dialog.locator("li").filter({ has: page.getByText("느린 오후", { exact: true }) });
    await expect(mp3).toBeVisible();
    await page.evaluate(() => (window as unknown as { __queueLibraryFixture: { failNext(status: number, code: string): void } }).__queueLibraryFixture.failNext(409, "PLY-004"));
    await mp3.getByRole("checkbox", { name: "느린 오후" }).check();
    const add = dialog.getByRole("button", { name: "1곡 넣기" });
    if (viewport.width <= 767) expect((await add.boundingBox())!.height).toBeGreaterThanOrEqual(44);
    await add.click();
    await expect(dialog.getByRole("status")).toHaveText("0곡만 넣었어요. 큐에는 한 사람당 5곡까지 넣을 수 있어요.");
    await expect(dialog).toBeVisible();
    await dialog.getByRole("button", { name: ko.playback.add.newUpload }).click();
    const form = dialog.getByRole("form", { name: ko.upload.form.title });
    await form.locator('input[type=file]').first().setInputFiles({ name: "new.mp3", mimeType: "audio/mpeg", buffer: Buffer.from("fake mp3 bytes") });
    await form.getByLabel(ko.upload.form.songTitle, { exact: true }).fill("새 mp3");
    await form.getByRole("button", { name: ko.upload.form.submit, exact: true }).click();
    await expect(dialog.getByText("새 mp3", { exact: true })).toBeVisible();
    await expect(dialog.getByRole("searchbox")).toHaveValue("");
  });
}
