import { expect, test } from "./hermetic-fixtures";
import { gotoFixture } from "./support";

const evidence = process.env.LOFT_F1_EVIDENCE;
for (const viewport of [{ width: 1280, height: 900 }, { width: 390, height: 844 }]) {
  test(`friend requests, list and settings with MSW at ${viewport.width}`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await gotoFixture(page, "/e2e/fixtures/friends.html");
    const tab = page.getByRole("tab", { name: /친구/u });
    await expect(tab.getByLabel("받은 친구 신청 2개")).toBeVisible();
    expect((await tab.boundingBox())!.height).toBeGreaterThanOrEqual(44);
    if (viewport.width < 768) {
      const widths = await page.getByRole("tab").evaluateAll((tabs) => tabs.map((tab) => tab.getBoundingClientRect().width));
      expect(Math.max(...widths) - Math.min(...widths)).toBeLessThanOrEqual(1);
    }
    await tab.click();
    await expect(page.getByText("접속 중 · 2F 민트의 작업실")).toBeVisible();
    await expect(page.getByText("자리 비움 · 1F 공개 작업실 1")).toBeVisible();
    await expect(page.getByText("접속 중 · 3F 루프탑 작업실 (잠김)")).toBeVisible();
    if (evidence) await page.screenshot({ path: `${evidence}/friends-${viewport.width}.png` });
    await expect(page.getByText("별빛", { exact: true })).toHaveCount(0);
    await page.getByRole("button", { name: /받은 신청 2 · 보낸 신청 1/u }).click();
    await page.getByRole("button", { name: "수락", exact: true }).first().click();
    await expect(tab.getByLabel("받은 친구 신청 1개")).toBeVisible();
    await page.getByRole("button", { name: "거절", exact: true }).click();
    await expect(tab.locator("[aria-label^='받은 친구 신청']")).toHaveCount(0);
    await expect(page.getByText("수락 기다리는 중")).toBeVisible();
    await page.getByRole("button", { name: "취소", exact: true }).click();
    await expect(page.getByRole("button", { name: /받은 신청/u })).toHaveCount(0);
    await page.getByRole("textbox").fill("새벽노래#2620");
    await page.getByRole("button", { name: "신청", exact: true }).click();
    await expect(page.getByRole("status")).toHaveText("새벽노래#2620에게 친구 신청을 보냈어요");
    if (viewport.width < 768) {
      await page.getByRole("button", { name: /민트#0415 접속 중/u }).click();
      const sheet = page.getByRole("dialog", { name: "민트#0415" });
      await expect(sheet.getByRole("button", { name: "작업실 방문하기" })).toBeVisible();
      if (evidence) await page.screenshot({ path: `${evidence}/friend-sheet-${viewport.width}.png` });
      const bounds = await sheet.boundingBox();
      expect(bounds!.x).toBe(0);
      expect(bounds!.width).toBe(viewport.width);
      expect(bounds!.y + bounds!.height).toBe(viewport.height);
      const targets = await sheet.getByRole("button").evaluateAll((buttons) => buttons.map((button) => button.getBoundingClientRect().height));
      expect(targets.every((height) => height >= 44)).toBe(true);
      expect(await sheet.getByRole("button").evaluateAll((buttons) => buttons.every((button) => (button as HTMLElement).tabIndex === 0))).toBe(true);
      await sheet.getByRole("button", { name: "친구 끊기" }).click();
    } else {
      await page.getByRole("button", { name: "민트 메뉴" }).click();
      await page.getByRole("menuitem", { name: "친구 끊기" }).click();
    }
    await expect(page.getByText("민트", { exact: true })).toHaveCount(0);
    await page.getByRole("button", { name: "시스템 설정", exact: true }).click();
    const settings = page.getByRole("dialog", { name: "시스템 설정" });
    await expect(settings.getByRole("tab", { name: "친구", exact: true })).toHaveAttribute("aria-selected", "true");
    const toggle = settings.getByRole("switch", { name: "친구 신청 받기" });
    await expect(toggle).toBeEnabled();
    await expect(toggle).toBeChecked();
    if (evidence) await page.screenshot({ path: `${evidence}/friend-settings-${viewport.width}.png` });
    await toggle.click();
    await expect(toggle).not.toBeChecked();
    await expect(toggle).toBeEnabled();
    // Same URL again = a reload; gotoFixture waits for the remounted fixture.
    await gotoFixture(page, page.url());
    // A fresh fixture session starts at the friend list; all data is hermetic MSW state.
    await expect(page.getByRole("tab", { name: /친구/u })).toBeVisible();
  });
}

for (const width of [1280, 390]) {
  for (const floor of [1, 2]) {
    test(`outside studio floor ${floor} people and friends tabs at ${width}`, async ({ page }) => {
      await page.setViewportSize({ width, height: width === 390 ? 844 : 900 });
      await gotoFixture(page, `/e2e/fixtures/friends.html?floor=${floor}`);
      if (width === 390) await page.getByRole("button", { name: "패널 펼치기" }).click();
      const tabs = page.getByRole("tablist", { name: "패널 탭" });
      await expect(tabs.getByRole("tab")).toHaveCount(2);
      const friends = tabs.getByRole("tab", { name: /친구/u });
      await expect(friends.getByLabel("받은 친구 신청 2개")).toBeVisible();
      if (floor === 1) {
        const music = page.getByRole("region", { name: "1층 음악" });
        await expect(music).toBeVisible();
        const musicBox = await music.boundingBox(), tabsBox = await tabs.boundingBox();
        expect(musicBox!.y + musicBox!.height).toBeLessThanOrEqual(tabsBox!.y);
        await expect(page.locator("[data-now-playing]")).toBeVisible();
      } else {
        await expect(page.locator("[data-now-playing]")).toHaveCount(0);
      }
      await friends.click();
      await expect(page.getByText("접속 중 · 2F 민트의 작업실")).toBeVisible();
      await expect(page.getByRole("textbox", { name: "닉네임#태그로 친구 신청" })).toBeVisible();
      if (evidence) await page.screenshot({ path: `${evidence}/friends-floor-${floor}-${width}.png` });
    });
  }
}

test("desktop friend menu uses native Tab exit and composite arrow navigation", async ({ page }) => {
  await gotoFixture(page, "/e2e/fixtures/friends.html");
  await page.getByRole("tab", { name: /친구/u }).click();
  const trigger = page.getByRole("button", { name: "민트 메뉴" });
  await trigger.focus(); await page.keyboard.press("ArrowUp");
  await expect(page.getByRole("menuitem", { name: "차단" })).toBeFocused();
  await page.keyboard.press("ArrowDown");
  await expect(page.getByRole("menuitem", { name: "작업실 방문하기" })).toBeFocused();
  await page.keyboard.press("ArrowUp");
  await expect(page.getByRole("menuitem", { name: "차단" })).toBeFocused();
  await page.keyboard.press("Home");
  await expect(page.getByRole("menuitem", { name: "작업실 방문하기" })).toBeFocused();
  await page.keyboard.press("End");
  await expect(page.getByRole("menuitem", { name: "차단" })).toBeFocused();
  expect(await page.getByRole("menuitem").evaluateAll((items) => items.map((item) => (item as HTMLElement).tabIndex))).toEqual([-1, -1, -1]);
  await page.keyboard.press("Tab");
  await expect(page.getByRole("menu")).toHaveCount(0);
  await expect(page.getByRole("button", { name: "방문", exact: true }).nth(1)).toBeFocused();
  await trigger.focus(); await page.keyboard.press("ArrowDown");
  await expect(page.getByRole("menuitem", { name: "작업실 방문하기" })).toBeFocused();
  await page.keyboard.press("Shift+Tab");
  await expect(page.getByRole("menu")).toHaveCount(0);
  await expect(page.getByRole("button", { name: "방문", exact: true }).first()).toBeFocused();
  await trigger.focus(); await page.keyboard.press("ArrowDown");
  await page.keyboard.press("Escape");
  await expect(trigger).toBeFocused();
});
