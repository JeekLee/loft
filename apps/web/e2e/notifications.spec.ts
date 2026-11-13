import { ClientMessageSchema, create, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { expect, test, type Page } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import type { components } from "../src/shared/api/http/schema";
import { answerPing } from "./pong";
type Item = components["schemas"]["NotificationItem"];
const evidence = "/home/jeek_lee/work/personal/loft/.superpowers/sdd/2026-11-12-m20-notifications/W1-evidence";
const sample = (id: string, kind: Item["kind"]): Item => ({ id, kind, read: false, createdAt: new Date(Date.now() - 60_000).toISOString(), actor: kind.startsWith("FRIEND") ? { userId: "friend", displayName: "루나", tag: "1234" } : null, friendRequest: kind === "FRIEND_REQUEST_RECEIVED" ? { state: "PENDING" } : null, studio: kind.startsWith("STUDIO") ? { name: "밤 작업실", floor: 2, slot: 3, reason: "이름이 겹쳐요.\n다른 이름으로 신청해 주세요." } : null });
async function setup(page: Page, items: Item[]) {
  await page.route("**/api/me", route => route.fulfill({ json: { id: "me", email: "me@example.com", role: "USER", nickname: { name: "지우", tag: "8400", display: "지우#8400" }, avatar: avatar.default, onboarding: "COMPLETE" } }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: { id: "my-room", name: "밤 작업실", floor: 2, slot: 3, locked: false, intro: "" }, application: null, notices: [] } }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404 }));
  await page.route("**/api/me/notifications?*", route => route.fulfill({ json: { items: new URL(route.request().url()).searchParams.has("filter") ? items.filter(i => !i.read && i.kind.startsWith("STUDIO_")).slice().reverse() : items, unreadCount: items.filter(i => !i.read).length, nextBefore: null } }));
  await page.route("**/api/me/notifications/read", async route => {
    const body = route.request().postDataJSON() as { ids: string[] };
    items = items.map(i => body.ids.includes(i.id) ? { ...i, read: true } : i);
    await route.fulfill({ json: { unreadCount: items.filter(i => !i.read).length } });
  });
  await page.routeWebSocket(/\/ws$/, ws => ws.onMessage(data => {
    if (typeof data === "string" || answerPing(ws, data)) return;
    const message = fromBinary(ClientMessageSchema, new Uint8Array(data));
    if (message.body.case === "joinWorld") ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, { scope: { worldId: "loft", floorId: "1" }, body: { case: "snapshot", value: { seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "hall-1f" } } } }))));
  }));
  await page.goto("/");
  await expect(page.locator("canvas")).toBeVisible();
  await expect(page.getByRole("button", { name: `알림 ${items.filter(i => !i.read).length}개` })).toBeVisible();
}
for (const phone of [false, true]) test(`${phone ? "phone sheet" : "desktop dropdown"}: open, 9+, reason, close and empty`, async ({ page }) => {
  await page.setViewportSize(phone ? { width: 412, height: 915 } : { width: 1920, height: 1080 });
  const items = [sample("received", "FRIEND_REQUEST_RECEIVED"), sample("approved", "STUDIO_APPROVED"), sample("accepted", "FRIEND_REQUEST_ACCEPTED"), sample("rejected", "STUDIO_REJECTED"), sample("revoked", "STUDIO_REVOKED"), ...Array.from({ length: 7 }, (_, n) => sample(`extra-${n}`, "FRIEND_REQUEST_ACCEPTED"))].map((item, index) => ({ ...item, read: index === 3 || index === 4, createdAt: new Date(Date.now() - (index + 1) * 60_000).toISOString() }));
  await setup(page, items);
  const bell = page.getByRole("button", { name: "알림 10개" });
  await expect(bell).toContainText("9+");
  await page.screenshot({ path: `${evidence}/${phone ? "05-phone-closed-412" : "01-closed-1920"}.png` });
  await bell.click();
  const dialog = page.getByRole("dialog", { name: "알림" });
  await expect(dialog).toBeVisible();
  await expect(dialog.getByText("30일 지나면 저절로 지워져요")).toBeVisible();
  await expect(dialog.getByRole("button", { name: "수락", exact: true })).toBeVisible();
  await page.screenshot({ path: `${evidence}/${phone ? "06-phone-open-412" : "02-open-1920"}.png` });
  await dialog.getByRole("button", { name: "이유 보기" }).first().click();
  await expect(dialog.getByText(/다른 이름으로 신청/)).toBeVisible();
  if (!phone) await page.screenshot({ path: `${evidence}/03-expanded-1920.png` });
  if (phone) {
    const box = await dialog.boundingBox();
    expect(box!.x).toBeGreaterThanOrEqual(0); expect(box!.width).toBeLessThanOrEqual(412);
    await dialog.getByRole("button", { name: "닫기" }).click();
  } else await page.keyboard.press("Escape");
  await expect(dialog).toHaveCount(0);
  await page.getByRole("button", { name: "알림 0개" }).click();
  await page.getByRole("dialog", { name: "알림" }).getByRole("button", { name: "루나님이 친구 요청을 수락했어요" }).first().click();
  await expect(page.getByRole("tab", { name: "친구", exact: true })).toHaveAttribute("aria-selected", "true");
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await page.route("**/api/me/notifications?*", route => route.fulfill({ json: { items: [], unreadCount: 0, nextBefore: null } }));
  await page.reload();
  await page.getByRole("button", { name: "알림 0개" }).click();
  await expect(page.getByText("새 알림이 없어요.")).toBeVisible();
  if (!phone) await page.screenshot({ path: `${evidence}/04-empty-1920.png` });
});

for (const width of [412, 375]) for (const reason of ["x".repeat(200), `https://example.com/${"long-path".repeat(20)}`]) {
  test(`long reason wraps in card and expanded inbox at ${width}px (${reason.startsWith("https") ? "URL" : "token"})`, async ({ page }) => {
    await page.setViewportSize({ width, height: 915 });
    const rejected = sample("long-reason", "STUDIO_REJECTED");
    rejected.studio!.reason = reason;
    await setup(page, [rejected]);
    const card = page.getByRole("article").filter({ hasText: reason });
    await expect(card).toBeVisible();
    const fits = async (selector: string) => page.locator(selector).evaluateAll(elements => elements.every(element => element.scrollWidth <= element.clientWidth));
    expect(await fits(".centre-notice, .centre-notice p")).toBe(true);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    await page.getByRole("button", { name: "알림 1개" }).click();
    const dialog = page.getByRole("dialog", { name: "알림" });
    await dialog.getByRole("button", { name: "이유 보기" }).click();
    await expect(dialog.getByText(reason, { exact: true })).toBeVisible();
    expect(await fits('[role="dialog"], [role="dialog"] ul, [data-notification-id], [data-notification-id] p')).toBe(true);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  });
}

for (const layout of ["1920-panel-open", "1920-panel-collapsed", "800-panel-open", "800-panel-collapsed", "412-sheet"] as const) {
  test(`inbox layout rhythm and panel clearance: ${layout}`, async ({ page }) => {
    const phone = layout === "412-sheet";
    await page.setViewportSize(phone ? { width: 412, height: 915 } : { width: layout.startsWith("800") ? 800 : 1920, height: 1080 });
    const items = [sample("received", "FRIEND_REQUEST_RECEIVED"), sample("rejected", "STUDIO_REJECTED"), sample("approved", "STUDIO_APPROVED"), sample("revoked", "STUDIO_REVOKED"), sample("accepted", "FRIEND_REQUEST_ACCEPTED"), { ...sample("resolved", "FRIEND_REQUEST_RECEIVED"), friendRequest: { state: "ACCEPTED" as const } }].map((item, index) => ({ ...item, read: true, createdAt: new Date(Date.now() - (index + 1) * 60_000).toISOString() }));
    await setup(page, items);
    if (!phone) {
      const handle = page.locator("[data-shell-summary] button");
      const expanded = String(layout.endsWith("panel-open"));
      if (await handle.getAttribute("aria-expanded") !== expanded) await handle.click();
      await expect(handle).toHaveAttribute("aria-expanded", expanded);
    }
    await page.getByRole("button", { name: "알림 0개" }).click();
    const dialog = page.getByRole("dialog", { name: "알림", exact: true });
    await dialog.locator('[data-notification-id="rejected"]').getByRole("button", { name: "이유 보기" }).click();
    if (!layout.startsWith("800")) await page.screenshot({ path: `/home/jeek_lee/work/personal/loft/.superpowers/sdd/2026-11-13-m20b-cleanup/shots/P-${process.env.LOFT_P_SHOT_PHASE ?? "after"}-${layout}.png` });
    if (!phone) {
      const inbox = await dialog.boundingBox();
      const gear = await page.getByRole("link", { name: "설정" }).boundingBox();
      expect(Math.abs(inbox!.x + inbox!.width - gear!.x - gear!.width)).toBeLessThanOrEqual(1);
      const headers = [page.locator("[data-shell-summary]")];
      if (layout.endsWith("panel-open")) headers.push(page.locator('[data-shell-panel] [role="tablist"]'));
      for (const headerElement of headers) {
        const header = await headerElement.boundingBox();
        expect(header!.x).toBeGreaterThanOrEqual(inbox!.x);
        expect(header!.y).toBeGreaterThanOrEqual(inbox!.y);
        expect(header!.x + header!.width).toBeLessThanOrEqual(inbox!.x + inbox!.width);
        expect(header!.y + header!.height).toBeLessThanOrEqual(inbox!.y + inbox!.height);
        // Sample borders, tab edges and disclosure controls for actual occlusion.
        expect(await dialog.evaluate((element, rect) => {
          const xs = [rect.x + 1, rect.x + rect.width / 2, rect.x + rect.width - 1];
          const ys = [rect.y + 1, rect.y + rect.height / 2, rect.y + rect.height - 1];
          return xs.every(x => ys.every(y => element.contains(document.elementFromPoint(x, y))));
        }, header!)).toBe(true);
      }
      const buttons = await dialog.locator("[data-notification-id] button").evaluateAll(elements => elements.map(element => element.getBoundingClientRect().height));
      for (const height of buttons) expect(height).toBeLessThanOrEqual(36);
    }
    const assertRhythm = async () => {
      const rows = await dialog.locator("[data-notification-id]").evaluateAll(elements => elements.map(row => {
        const content = row.lastElementChild!;
        const time = content.querySelector("time")!.getBoundingClientRect();
        const preceding = content.querySelector("time")!.previousElementSibling!.getBoundingClientRect();
        return { gap: time.top - preceding.bottom, padding: getComputedStyle(row).paddingBlock, lineGap: getComputedStyle(content).rowGap };
      }));
      for (const row of rows) {
        expect(Math.abs(row.gap - rows[0]!.gap)).toBeLessThanOrEqual(1);
        expect(row.gap).toBe(4);
        expect(row.padding).toBe(rows[0]!.padding);
        expect(row.lineGap).toBe(rows[0]!.lineGap);
      }
    };
    await assertRhythm();
    // Both reason kinds retain the same rhythm when their disclosure changes.
    await dialog.locator('[data-notification-id="rejected"]').getByRole("button", { name: "이유 보기" }).click();
    await dialog.locator('[data-notification-id="revoked"]').getByRole("button", { name: "이유 보기" }).click();
    await assertRhythm();
    expect(await dialog.evaluate(element => element.scrollWidth <= element.clientWidth)).toBe(true);
    if (phone) for (const button of await dialog.getByRole("button").all()) {
      const rect = await button.boundingBox();
      expect(rect!.height).toBeGreaterThanOrEqual(44);
      expect(rect!.width).toBeGreaterThanOrEqual(44);
    }
  });
}
