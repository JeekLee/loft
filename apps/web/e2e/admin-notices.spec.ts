import { expect, test } from "./hermetic-fixtures";
import { fakeWorld, gotoFixture } from "./support";

import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

for (const width of [1920, 412]) {
  test(`admin notice lifecycle at ${width}px`, async ({ page }) => {
    await page.setViewportSize({ width, height: width === 412 ? 915 : 1080 });
    let notices: {
      id: string;
      title: string;
      body: string;
      pinned: boolean;
      createdAt: string;
      updatedAt: string;
      author: { name: string; tag: string } | null;
    }[] = [
      {
        id: "welcome",
        title: "처음 오셨나요? Loft 이용 안내",
        body: "Loft에 오신 걸 환영해요.\n작업실이 필요하면 게시판에서 신청해 주세요.",
        pinned: true,
        createdAt: "2026-11-06T00:00:00Z",
        updatedAt: "2026-11-06T00:00:00Z",
        author: { name: "지크", tag: "0001" },
      },
      {
        id: "text",
        title: "모두 편하게 작업하는 공간이에요",
        body: "<b>HTML이 아니에요</b>\nhttps://example.com",
        pinned: false,
        createdAt: "2026-11-05T00:00:00Z",
        updatedAt: "2026-11-05T00:00:00Z",
        author: null,
      },
    ];
    await page.route("**/api/me", (r) =>
      r.fulfill({
        json: {
          id: "admin",
          role: "ADMIN",
          email: "admin@example.com",
          nickname: { name: "지크", tag: "0001", display: "지크#0001" },
          avatar: avatar.default,
          onboarding: "COMPLETE",
        },
      }),
    );
    await page.route("**/api/admin/studio-applications", (r) => r.fulfill({ json: [] }));
    await page.route("**/api/admin/notices**", async (r) => {
      const request = r.request();
      const id = new URL(request.url()).pathname.split("/")[4];
      if (request.method() === "GET") return r.fulfill({ json: notices });
      if (request.method() === "DELETE") {
        notices = notices.filter((n) => n.id !== id);
        return r.fulfill({ status: 204 });
      }
      const data = request.postDataJSON() as {
        title: string;
        body: string;
        pinned: boolean;
      };
      if (request.method() === "POST")
        notices.push({
          ...data,
          id: "created",
          createdAt: "2026-11-06T01:00:00Z",
          updatedAt: "2026-11-06T01:00:00Z",
          author: { name: "지크", tag: "0001" },
        });
      else notices = notices.map((n) => (n.id === id ? { ...n, ...data } : n));
      return r.fulfill({
        status: request.method() === "POST" ? 201 : 200,
        json: notices.find((n) => n.id === (id ?? "created")),
      });
    });
    // Joining the fake world starts the voice binding: 404 = voice unavailable (no retries, nothing proxied).
    await page.route("**/api/voice/token", (r) => r.fulfill({ status: 404 }));
    // The app-wide socket opens for the onboarded admin; the shared fake answers Ping and the join, so the page is
    // not torn by a Pong-watchdog reconnect mid-test.
    await fakeWorld(page, { snapshot: () => ({ seq: 1n, selfUserId: "admin", floor: { floorId: "1", number: 1, mapId: "hall-1f" } }) });
    const noticesTab = page.getByRole("tab", { name: ko.admin.tabs.notices, exact: true });
    await gotoFixture(page, "/admin", { ready: noticesTab });
    await noticesTab.click();
    await expect(page.getByText("<b>HTML이 아니에요</b>")).toBeVisible();
    await expect(page.locator('a[href="https://example.com"]')).toHaveCount(0);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    const evidence = process.env.LOFT_N6_EVIDENCE;
    if (evidence)
      await page.screenshot({
        path: `${evidence}/admin-notices-${width}.png`,
        fullPage: true,
        animations: "disabled",
      });
    await page.getByRole("button", { name: ko.admin.notices.create, exact: true }).click();
    if (evidence)
      await page.screenshot({
        path: `${evidence}/admin-notices-create-${width}.png`,
        fullPage: true,
        animations: "disabled",
      });
    await page.getByRole("textbox", { name: ko.admin.notices.titleLabel }).fill("한😀".repeat(30));
    await expect(page.getByText("60 / 60", { exact: true })).toBeVisible();
    await page.getByRole("textbox", { name: ko.admin.notices.bodyLabel }).fill("테스트 본문\n둘째 줄");
    await page.getByRole("button", { name: ko.admin.notices.save, exact: true }).click();
    let row = page.getByRole("listitem").filter({ hasText: "한😀".repeat(30) });
    await row.getByRole("button", { name: ko.admin.notices.edit, exact: true }).click();
    await page.getByRole("textbox", { name: ko.admin.notices.titleLabel }).fill("수정한 공지");
    await page.getByRole("checkbox").uncheck();
    if (evidence)
      await page.screenshot({
        path: `${evidence}/admin-notices-edit-${width}.png`,
        fullPage: true,
        animations: "disabled",
      });
    await page.getByRole("button", { name: ko.admin.notices.save, exact: true }).click();
    row = page.getByRole("listitem").filter({ hasText: "수정한 공지" });
    await row.getByRole("button", { name: ko.admin.notices.delete, exact: true }).click();
    const dialog = page.getByRole("dialog", {
      name: ko.admin.notices.deleteTitle,
    });
    await expect(dialog.getByRole("button", { name: ko.admin.notices.cancel })).toBeFocused();
    if (evidence)
      await page.screenshot({
        path: `${evidence}/admin-notices-delete-${width}.png`,
        fullPage: true,
        animations: "disabled",
      });
    await dialog.getByRole("button", { name: ko.admin.notices.cancel }).click();
    await expect(row).toBeVisible();
    await row.getByRole("button", { name: ko.admin.notices.delete, exact: true }).click();
    await page.getByRole("button", { name: ko.admin.notices.confirmDelete }).click();
    await expect(row).toHaveCount(0);
  });
}
