import { readFile } from "node:fs/promises";
import { expect, test } from "./support/diagnostics";
import avatar from "../../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };
import { E2E_ADMIN_EMAIL } from "./admin-email";
import { devLogin, uniqueEmail } from "./dev-login";
import { ApiSession, approveByName, revokeAllNamed } from "./live-client";

test("door photo report derives its owner and version, then admin removes the current photo", async ({ page }) => {
  const admin = await ApiSession.admin();
  const owner = await ApiSession.onboarded("사진주인", "photo-owner");
  const reporterEmail = uniqueEmail("photo-reporter");
  const reporter = await ApiSession.login(reporterEmail);
  await reporter.ok("PUT", "/api/me/nickname", { name: "사진신고자" });
  await reporter.ok("PUT", "/api/me/avatar", avatar.default);
  const prefix = `K5 ${Math.random().toString(36).slice(2, 8)}`;
  const photo = await readFile(new URL("../fixtures/door-photo-96.png", import.meta.url));
  const upload = async () => {
    const cookies = owner.cookieHeader();
    const xsrf = cookies.split("; ").find(c => c.startsWith("XSRF-TOKEN="))?.slice("XSRF-TOKEN=".length) ?? "";
    const response = await fetch(`http://127.0.0.1:${process.env.LOFT_E2E_SERVER_PORT ?? "18080"}/api/me/studio/door-photo`, { method: "PUT", headers: { cookie: cookies, "X-XSRF-TOKEN": xsrf, "Content-Type": "image/png" }, body: photo });
    expect(response.ok, await response.text()).toBe(true);
  };
  try {
    await owner.ok("POST", "/api/studio-applications", { name: prefix, intro: "문 사진 신고 테스트" });
    const studio = await approveByName(admin, prefix);
    await upload();
    const info = await reporter.ok<{ doorPhotoVersion: number }>("GET", `/api/studios/${studio.studioId}`);
    await devLogin(page, reporterEmail);
    await page.goto("/");
    await expect(page.locator("canvas")).toBeVisible();
    await page.evaluate(async ({ id, version }) => { const entry = "/src/features/report-user/index.ts"; const report = await import(entry); report.openReportDoorPhoto(id, version); }, { id: studio.studioId, version: info.doorPhotoVersion });
    const dialog = page.getByRole("dialog", { name: ko.report.photoTitle });
    await expect(dialog.getByRole("img")).toHaveJSProperty("naturalWidth", 96);
    await dialog.getByRole("radio", { name: ko.report.reasons.SPAM }).check();
    await dialog.getByRole("textbox").fill("문 사진에 광고가 있어요.");
    await dialog.getByRole("button", { name: ko.report.submit }).click();
    await expect(page.getByText(ko.report.done, { exact: true })).toBeVisible();
    await upload();
    const reports = await admin.ok<{ items: { targetId: string; subject: { studioId: string; photoVersion: number; currentPhotoVersion: number } }[] }>("GET", "/api/admin/reports");
    const report = reports.items.find(r => r.subject.studioId === studio.studioId);
    expect(report?.subject.photoVersion).toBe(info.doorPhotoVersion);
    expect(report!.subject.currentPhotoVersion).toBeGreaterThan(info.doorPhotoVersion);
    expect(report?.targetId).toBe((await owner.ok<{ id: string }>("GET", "/api/me")).id);
    await devLogin(page, E2E_ADMIN_EMAIL);
    await page.goto("/admin");
    await page.getByRole("tab", { name: ko.admin.tabs.reports }).click();
    const row = page.getByRole("listitem").filter({ hasText: prefix });
    await expect(row.getByText(ko.admin.doorPhoto.changed)).toBeVisible();
    await row.getByRole("button", { name: ko.admin.doorPhoto.remove, exact: true }).click();
    await page.getByRole("dialog").getByRole("button", { name: ko.admin.doorPhoto.confirm, exact: true }).click();
    await expect(row.getByText(ko.admin.doorPhoto.empty)).toBeVisible();
    expect((await reporter.ok<{ doorPhotoVersion: number }>("GET", `/api/studios/${studio.studioId}`)).doorPhotoVersion).toBe(0);
    await page.getByRole("tab", { name: ko.admin.tabs.studios, exact: true }).click();
    await expect(page.getByRole("listitem").filter({ hasText: prefix }).getByRole("img")).toHaveCount(0);
  } finally { await revokeAllNamed(admin, prefix); }
});

for (const end of ["return", "revoke"] as const) {
  test(`reported photo after real ${end} shows archived metadata and no current photo action`, async ({ page }) => {
    const admin = await ApiSession.admin();
    const owner = await ApiSession.onboarded("사진주인", "photo-owner");
    const reporterEmail = uniqueEmail("photo-reporter");
    const reporter = await ApiSession.login(reporterEmail);
    await reporter.ok("PUT", "/api/me/nickname", { name: "사진신고자" });
    await reporter.ok("PUT", "/api/me/avatar", avatar.default);
    const prefix = `K5 ${Math.random().toString(36).slice(2, 8)}`;
    const photo = await readFile(new URL("../fixtures/door-photo-96.png", import.meta.url));
    const upload = async () => {
      const cookies = owner.cookieHeader();
      const xsrf = cookies.split("; ").find(c => c.startsWith("XSRF-TOKEN="))?.slice("XSRF-TOKEN=".length) ?? "";
      const response = await fetch(`http://127.0.0.1:${process.env.LOFT_E2E_SERVER_PORT ?? "18080"}/api/me/studio/door-photo`, { method: "PUT", headers: { cookie: cookies, "X-XSRF-TOKEN": xsrf, "Content-Type": "image/png" }, body: photo });
      expect(response.ok, await response.text()).toBe(true);
    };
    try {
      await owner.ok("POST", "/api/studio-applications", { name: prefix, intro: "문 사진 신고 테스트" });
      const studio = await approveByName(admin, prefix);
      await upload();
      const info = await reporter.ok<{ doorPhotoVersion: number }>("GET", `/api/studios/${studio.studioId}`);
      await devLogin(page, reporterEmail);
      await page.goto("/");
      await expect(page.locator("canvas")).toBeVisible();
      await page.evaluate(async ({ id, version }) => { const entry = "/src/features/report-user/index.ts"; const report = await import(entry); report.openReportDoorPhoto(id, version); }, { id: studio.studioId, version: info.doorPhotoVersion });
      const dialog = page.getByRole("dialog", { name: ko.report.photoTitle });
      await expect(dialog.getByRole("img")).toHaveJSProperty("naturalWidth", 96);
      await dialog.getByRole("radio", { name: ko.report.reasons.SPAM }).check();
      await dialog.getByRole("textbox").fill("문 사진에 광고가 있어요.");
      await dialog.getByRole("button", { name: ko.report.submit }).click();
      await expect(page.getByText(ko.report.done, { exact: true })).toBeVisible();
      if (end === "return") await owner.ok("POST", "/api/me/studio/return");
      else await admin.ok("POST", `/api/admin/studios/${studio.studioId}/revoke`, { reason: "신고 이력 회수 회귀" });
      const reports = await admin.ok<{ items: { targetId: string; subject: { studioId: string; studioName: string; currentPhotoVersion: number } }[] }>("GET", "/api/admin/reports");
      const report = reports.items.find(r => r.subject.studioId === studio.studioId);
      expect(report?.subject.currentPhotoVersion).toBe(0);
      expect(report?.subject.studioName).toBe(prefix);
      expect(report?.targetId).toBe((await owner.ok<{ id: string }>("GET", "/api/me")).id);
      await devLogin(page, E2E_ADMIN_EMAIL);
      await page.goto("/admin");
      await page.getByRole("tab", { name: ko.admin.tabs.reports }).click();
      const row = page.getByRole("listitem").filter({ hasText: prefix });
      await expect(row.getByText(ko.admin.doorPhoto.empty)).toBeVisible();
      await expect(row.getByText(ko.admin.doorPhoto.changed)).toBeVisible();
      await expect(row.getByRole("img")).toHaveCount(0);
      await expect(row.getByRole("button", { name: ko.admin.doorPhoto.remove, exact: true })).toHaveCount(0);
    } finally { await revokeAllNamed(admin, prefix); }
  });
}
