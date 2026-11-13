import { type Page } from "@playwright/test";
import { expect, test } from "./support/diagnostics";
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };
import { ApiSession } from "./live-client";
import { clickMap, newPage, onboardThroughScreens, pageApi } from "./world-page";

async function dot(page: Page) {
  return page.evaluate(() => (globalThis as { __LOFT_E2E__?: { mapView?: () => { boardUnreadDot: boolean } } }).__LOFT_E2E__?.mapView?.()?.boardUnreadDot);
}
async function openBoard(page: Page) {
  await expect.poll(() => page.evaluate(() => Boolean((globalThis as { __LOFT_E2E__?: { mapToClient?: unknown } }).__LOFT_E2E__?.mapToClient))).toBe(true);
  await clickMap(page, 176, 40);
  await expect(page.getByRole("dialog", { name: ko.board.title })).toBeVisible();
}

test("admin notice → B unread → read persists after reload; B applies and receives approval", async ({ browser, baseURL }) => {
  test.setTimeout(150_000);
  const admin = await ApiSession.admin();
  const b = await newPage(browser, baseURL);
  const run = Math.random().toString(36).slice(2, 7);
  await onboardThroughScreens(b, `게시판${run}`, "board-user");
  const notice = await admin.ok<{ id: string }>("POST", "/api/admin/notices", { title: `Board ${run}`, body: "First line\n<img src=x>\nhttps://example.com", pinned: true });
  let studioId: string | null = null;
  try {
    // Window focus is the deliberate R3 refresh trigger for another member's new notice.
    await b.evaluate(() => window.dispatchEvent(new Event("focus")));
    await expect.poll(() => dot(b)).toBe(true);
    await openBoard(b);
    const board = b.getByRole("dialog", { name: ko.board.title });
    await board.getByRole("button", { name: new RegExp(`Board ${run}`) }).click();
    await expect(board.getByText(/<img src=x>/)).toBeVisible();
    await expect.poll(() => dot(b)).toBe(false);
    await b.reload();
    await expect.poll(() => dot(b)).toBe(false);
    // Prove the persisted server state too, after the new page's member fetch completes.
    const list = await b.request.get("/api/notices"); expect((await list.json()).unread).toBe(false);
    await openBoard(b);
    await b.getByRole("tab", { name: ko.board.apply, exact: true }).click();
    const name = `Board ${run}`;
    await board.getByLabel(ko.studio.apply.name).fill(name);
    await board.getByRole("button", { name: ko.studio.apply.submit }).click();
    await expect(board.getByText(ko.board.pending)).toBeVisible();
    const apps = await admin.ok<{ id: string; name: string }[]>("GET", "/api/admin/studio-applications");
    const application = apps.find(a => a.name === name); expect(application).toBeDefined();
    await admin.ok("POST", `/api/admin/studio-applications/${application!.id}/approve`);
    await expect(board.getByText(ko.board.owned)).toBeVisible();
    const state = await (await b.request.get("/api/me/studio")).json(); studioId = state.studio.id;
    await board.getByRole("button", { name: ko.common.close }).click();
    await expect(b.getByRole("region", { name: ko.studio.notice.region })).toBeVisible();
    await b.getByRole("region", { name: ko.studio.notice.region }).getByRole("button", { name: ko.studio.notice.ack }).click();
    await expect(b.getByRole("region", { name: ko.studio.notice.region })).toHaveCount(0);
    await openBoard(b);
    await board.getByRole("tab", { name: ko.board.apply, exact: true }).click();
    await expect(board.getByText(ko.board.owned)).toBeVisible();
  } finally {
    await admin.ok("DELETE", `/api/admin/notices/${notice.id}`);
    if (!studioId) { const state = await (await b.request.get("/api/me/studio")).json(); studioId = state.studio?.id ?? null; }
    if (studioId) await admin.ok("POST", `/api/admin/studios/${studioId}/revoke`, { reason: "board test cleanup" });
    await pageApi(b, "POST", "/api/logout");
    await b.context().close();
  }
});
