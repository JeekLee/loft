import { selectComputerTab } from "./computer-navigation";
import { mkdir } from "node:fs/promises";
import { expect, test } from "./hermetic-fixtures";
import { gotoFixture } from "./support";
const evidence = process.env.LOFT_F2_EVIDENCE;
for (const width of [1920, 412]) {
  test.describe(`${width}px playlist`, () => {
    test.use({ viewport: { width, height: width === 1920 ? 1080 : 915 } });
    for (const view of ["owner", "guest", "admin", "A", "B", "C"]) {
      test(view, async ({ page }) => {
        await gotoFixture(page, `/e2e/fixtures/studio-playlist.html?view=${view}`);
        if (view === "owner") {
          await selectComputerTab(page, "playlist");
          await expect(page.getByText("6곡 · 최대 50곡")).toBeVisible();
          await expect(page.getByRole("button", { name: "위로 Flickermood" })).toBeDisabled();
          await expect(page.getByText("지금 재생 중")).toBeVisible();
        } else if (view === "guest") {
          await expect(page.getByText("외 2곡")).toBeVisible();
          await expect(page.getByRole("button", { name: "+ 곡 추가" })).toHaveCount(0);
          await page.getByRole("heading", { name: "주인과 위치" }).evaluate(element => element.closest("section")?.scrollIntoView({ block: "start" }));
        } else if (view === "admin") {
          await page.getByRole("tab", { name: "공개 작업실 음악" }).click();
          await expect(page.getByText("0곡 · 비어 있음")).toBeVisible();
          await page.getByRole("button", { name: "공개 작업실 1 6곡" }).click();
          await expect(page.getByRole("heading", { name: "공개 작업실 1" })).toBeVisible();
          await expect(page.getByText("6곡 · 최대 50곡")).toBeVisible();
        } else {
          const texts = { A: "곡을 넣으면 지금 곡이 끝난 뒤에 나와요.", B: "지금 곡이 끝나면 큐 곡이 나와요.", C: "큐 곡이 끝나면 기본 재생목록이 다음 곡부터 이어져요." };
          await expect(page.getByText(texts[view as keyof typeof texts], { exact: true })).toBeVisible();
          await expect(page.locator("[data-now-playing] [data-playlist-lane]")).toContainText(view === "C" ? "큐" : "기본 재생목록");
          await expect(page.locator("[data-mini-player] [data-playlist-lane]")).toBeVisible();
          if (view === "B") await expect(page.locator("[data-now-playing] [data-playlist-lane]")).toContainText("다음: 큐 곡 Night Bus");
          if (view === "C") await expect(page.locator("[data-now-playing] [data-playlist-lane]")).toContainText("다음: 기본 재생목록 midnight tape 03");
          if (view === "A") await expect(page.getByText("기본 재생목록 다음 곡", { exact: true })).toBeVisible();
        }
        await page.evaluate(() => document.fonts.ready);
        expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
        if (evidence) { await mkdir(evidence, { recursive: true }); await page.screenshot({ path: `${evidence}/${view}-${width}.png`, fullPage: true }); }
        if (view === "owner") {
          await page.getByRole("button", { name: "아래로 Flickermood" }).click();
          await expect(page.getByRole("button", { name: "위로 느린 오후" })).toBeDisabled();
          await page.getByRole("button", { name: "빼기 Flickermood" }).click();
          await expect(page.getByText("5곡 · 최대 50곡")).toBeVisible();
          await page.getByRole("button", { name: "+ 곡 추가" }).click();
          await expect(page.getByRole("dialog", { name: "기본 재생목록에 곡 추가" })).toBeVisible();
        }
      });
    }
  });
}
