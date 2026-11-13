import { expect, test } from "./support/diagnostics";

import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };

import { E2E_ADMIN_EMAIL } from "./admin-email";
import { devLogin } from "./dev-login";
import { ApiSession } from "./live-client";

test("admin creates, edits, pins and deletes a notice; member list reflects every change", async ({ page }) => {
  const admin = await ApiSession.admin();
  const member = await ApiSession.onboarded("공지회원", "notice-member");
  const title = `N6 ${Math.random().toString(36).slice(2, 8)} 공지😀`;
  type Notice = {
    id: string;
    title: string;
    body: string;
    pinned: boolean;
    createdAt: string;
  };
  const list = async () => (await member.ok<{ notices: Notice[] }>("GET", "/api/notices")).notices;
  let id: string | undefined;
  try {
    await devLogin(page, E2E_ADMIN_EMAIL);
    await page.goto("/admin");
    await page.getByRole("tab", { name: ko.admin.tabs.notices, exact: true }).click();
    await page.getByRole("button", { name: ko.admin.notices.create, exact: true }).click();
    await page.getByRole("textbox", { name: ko.admin.notices.titleLabel }).fill(title);
    await page.getByRole("textbox", { name: ko.admin.notices.bodyLabel }).fill("<b>본문은 텍스트</b>\n두 번째 줄");
    await page.getByRole("checkbox").uncheck();
    await page.getByRole("button", { name: ko.admin.notices.save, exact: true }).click();
    let row = page.getByRole("listitem").filter({ hasText: title });
    await expect(row).toBeVisible();
    const created = (await list()).find((n) => n.title === title);
    expect(created).toMatchObject({
      pinned: false,
      body: "<b>본문은 텍스트</b>\n두 번째 줄",
    });
    id = created?.id;
    await row.getByRole("button", { name: ko.admin.notices.edit, exact: true }).click();
    await page.getByRole("textbox", { name: ko.admin.notices.titleLabel }).fill(`${title} 수정`);
    await page.getByRole("textbox", { name: ko.admin.notices.bodyLabel }).fill("바뀐 본문");
    await page.getByRole("checkbox").check();
    await page.getByRole("button", { name: ko.admin.notices.save, exact: true }).click();
    row = page.getByRole("listitem").filter({ hasText: `${title} 수정` });
    await expect(row.getByText(ko.admin.notices.pinned, { exact: true })).toBeVisible();
    expect((await list()).find((n) => n.id === id)).toMatchObject({
      title: `${title} 수정`,
      pinned: true,
      body: "바뀐 본문",
      createdAt: created?.createdAt,
    });
    await row.getByRole("button", { name: ko.admin.notices.delete, exact: true }).click();
    await page.getByRole("dialog").getByRole("button", { name: ko.admin.notices.confirmDelete }).click();
    await expect(row).toHaveCount(0);
    expect((await list()).some((n) => n.id === id)).toBe(false);
  } finally {
    const all = await admin.ok<Notice[]>("GET", "/api/admin/notices");
    for (const n of all.filter((n) => n.title.startsWith(title)))
      await admin.ok("DELETE", `/api/admin/notices/${n.id}`);
  }
});
