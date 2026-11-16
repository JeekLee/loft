import { expect, test } from "./hermetic-fixtures";
import { fakeWorld, gotoFixture } from "./support";

import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import type { components } from "../src/shared/api/http/schema";

/** M22 R26: the admin reports tab shows a 쪽지 신고 with its snapshot (plain text), sender, sent time and conversation. */
type AdminReport = components["schemas"]["AdminReport"];
const report = (over: Partial<AdminReport>): AdminReport => ({
  id: "r-1", reporterId: "sol", reporterName: "솔라#1111", targetId: "luna", targetName: "루나#2620", reason: "HARASSMENT", detail: "계속 링크를 보내요",
  createdAt: "2026-11-16T10:00:00Z",
  context: { capturedAt: "2026-11-16T10:00:00Z", targetNickname: "루나#2620", floorId: null, reporterPosition: null, targetPosition: null },
  subject: { kind: "MESSAGE", studioId: null, studioName: null, floor: null, slot: null, photoVersion: null, currentPhotoVersion: 0,
    message: { messageId: "019a0000-0000-7000-8000-000000000101", conversationId: "019a0000-0000-7000-8000-000000000001", body: "<b>여기 들어가 보세요</b>\nhttps://example.com/" + "x".repeat(120), sentAt: "2026-11-16T09:50:00Z" } },
  ...over,
});

for (const width of [1920, 412]) {
  test(`admin sees a 쪽지 신고 with its snapshot at ${width}px`, async ({ page }) => {
    await page.setViewportSize({ width, height: width === 412 ? 915 : 1080 });
    await page.route("**/api/me", r => r.fulfill({ json: { id: "admin", role: "ADMIN", email: "admin@example.com", nickname: { name: "지크", tag: "0001", display: "지크#0001" }, avatar: avatar.default, onboarding: "COMPLETE" } }));
    await page.route("**/api/admin/studio-applications", r => r.fulfill({ json: [] }));
    await page.route("**/api/admin/reports**", r => r.fulfill({ json: { items: [
      report({}),
      report({ id: "r-2", targetName: null, detail: null, reason: "SPAM", subject: { ...report({}).subject, message: { messageId: "m2", conversationId: "019a0000-0000-7000-8000-000000000002", body: "탈퇴한 사람이 보낸 쪽지", sentAt: "2026-11-15T09:00:00Z" } } }),
    ], nextCursor: null } }));
    await page.route("**/api/voice/token", r => r.fulfill({ status: 404 }));
    await fakeWorld(page, { snapshot: () => ({ seq: 1n, selfUserId: "admin", floor: { floorId: "1", number: 1, mapId: "hall-1f" } }) });
    const reportsTab = page.getByRole("tab", { name: ko.admin.tabs.reports, exact: true });
    await gotoFixture(page, "/admin", { ready: reportsTab });
    await reportsTab.click();
    const first = page.getByRole("listitem").filter({ hasText: "솔라#1111 → 루나#2620" });
    await expect(first.getByText("쪽지 신고")).toBeVisible();
    const quote = first.getByTestId("admin-report-message");
    await expect(quote).toHaveText("<b>여기 들어가 보세요</b>\nhttps://example.com/" + "x".repeat(120));
    await expect(quote).toHaveCSS("white-space", "pre-wrap");
    await expect(page.locator('a[href^="https://example.com"]')).toHaveCount(0);
    await expect(first.getByText(/^보낸 사람 루나#2620 · /)).toBeVisible();
    await expect(first.getByText("대화 019a0000-0000-7000-8000-000000000001")).toBeVisible();
    const deleted = page.getByRole("listitem").filter({ hasText: "탈퇴한 사람이 보낸 쪽지" });
    await expect(deleted.getByText(/^보낸 사람 탈퇴한 사용자 · /)).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    const evidence = process.env.LOFT_E2E_EVIDENCE_DIR;
    if (evidence) await page.screenshot({ path: `${evidence}/R-admin-row-${width}.png`, fullPage: true, animations: "disabled" });
  });
}
