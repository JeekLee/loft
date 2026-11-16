import { Facing, NotificationKind } from "@loft/protocol";
import { expect, test, type Page } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import type { components } from "../src/shared/api/http/schema";
import { fakeWorld, freezeClock, gotoWorld, reloadWorld, type FakeWorld } from "./support";

/** M22 P: friend studio perform alerts — toast (①⑦), inbox rows (②), friends row and Settings › 알림 (⑥). */
type Item = components["schemas"]["NotificationItem"];
const evidence = process.env.LOFT_E2E_EVIDENCE_DIR;
const DAWN = "00000000-0000-4000-8000-0000000000d1";
const performItem = (id: string, live: boolean, at = Date.now()): Item => ({
  id, kind: "FRIEND_PERFORM_STARTED", read: false, createdAt: new Date(at).toISOString(),
  actor: { userId: DAWN, displayName: "새벽", tag: "0001" }, friendRequest: null, studio: null,
  perform: { studioId: "dawn-room", floor: 3, slot: 2, live },
  message: null,
});
const dawn = { userId: DAWN, nickname: "새벽", tag: "0001", avatar: avatar.default };

async function setup(page: Page, items: Item[] = [], url = "/") {
  await page.route("**/api/me", route => route.fulfill({ json: { id: "me", email: "me@example.com", role: "USER", nickname: { name: "하늘", tag: "8400", display: "하늘#8400" }, avatar: avatar.default, onboarding: "COMPLETE" } }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404 }));
  await page.route("**/api/me/notifications?*", route => route.fulfill({ json: { items: new URL(route.request().url()).searchParams.has("filter") ? [] : items, unreadCount: items.filter(i => !i.read).length, nextBefore: null } }));
  await page.route("**/api/me/notifications/read", async route => {
    const body = route.request().postDataJSON() as { ids: string[] };
    items = items.map(i => body.ids.includes(i.id) ? { ...i, read: true } : i);
    await route.fulfill({ json: { unreadCount: items.filter(i => !i.read).length } });
  });
  await page.route("**/api/friends", route => route.fulfill({ json: { friends: [{ user: dawn,
    presence: { status: "ONLINE", floor: { id: "3", number: 3 }, studio: { id: "dawn-room", name: "새벽 작업실", locked: false }, performing: { floor: 3, slot: 2 } },
    studio: { id: "dawn-room", name: "새벽 작업실", floorNumber: 3, locked: false } }], received: [], sent: [], acceptsRequests: true } }));
  const world = await fakeWorld(page, {
    snapshot: () => ({ seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "hall-1f" },
      presences: [{ userId: "me", displayName: "하늘", tag: "8400", x: 144, y: 144, facing: Facing.DOWN, appearance: avatar.default }] }),
  });
  await gotoWorld(page, { url, mapId: "hall-1f" });
  return world;
}
/** The server's NotificationsChanged (direct, seq 0) for one perform item. */
function push(world: FakeWorld, item: Item, unreadCount = 1) {
  world.send({ body: { case: "notificationsChanged", value: { unreadCount, upserted: [{ id: item.id, kind: NotificationKind.FRIEND_PERFORM_STARTED,
    createdAtMs: BigInt(Date.parse(item.createdAt)), read: item.read, actor: { userId: DAWN, displayName: "새벽", tag: "0001" },
    perform: { studioId: item.perform!.studioId, floorNumber: item.perform!.floor, slot: item.perform!.slot, live: item.perform!.live } }] } } });
}
const toast = (page: Page) => page.locator("[data-perform-toast]");

for (const phone of [false, true]) {
  const size = phone ? { width: 412, height: 915 } : { width: 1920, height: 1080 };
  test(`${phone ? "phone 412" : "desktop 1920"}: a pushed perform toasts under the HUD and visits the friend's studio`, async ({ page }) => {
    await page.setViewportSize(size);
    const world = await setup(page);
    push(world, performItem("p1", true));
    const status = page.getByRole("status").filter({ hasText: "공연을 시작했어요" });
    await expect(status).toHaveText(/친구 새벽님이 작업실에서 공연을 시작했어요/);
    const visit = status.getByRole("button", { name: "작업실로 가기 ›" });
    // R20d: the visit label stays on one line, also at 412 px.
    expect(await visit.evaluate(element => element.getClientRects().length === 1 && element.scrollWidth <= element.clientWidth)).toBe(true);
    const box = (await status.boundingBox())!;
    const hud = (await page.locator("[data-shell-hud]").boundingBox())!;
    expect(box.y).toBeGreaterThanOrEqual(hud.y + hud.height);
    if (phone) {
      expect(box.width).toBeGreaterThan(size.width - 48);
    } else {
      const panel = (await page.locator("[data-shell-panel]").boundingBox())!;
      // Centred in the map viewport: the map area left of the open panel.
      expect(Math.abs(box.x + box.width / 2 - panel.x / 2)).toBeLessThan(24);
    }
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    if (evidence) await page.screenshot({ path: `${evidence}/${phone ? "toast-phone-412" : "toast-desktop-1920"}.png` });
    await visit.click();
    await expect.poll(() => world.sent.filter(m => m.body.case === "visitFriendStudio").map(m => m.body.case === "visitFriendStudio" ? m.body.value.friendUserId : "")).toEqual([DAWN]);
    await expect(toast(page)).toHaveCount(0);
  });

  test(`${phone ? "phone 412" : "desktop 1920"}: the inbox row offers the visit while live and says it ended afterwards`, async ({ page }) => {
    await page.setViewportSize(size);
    const world = await setup(page, [performItem("p1", true), performItem("old", false, Date.now() - 2 * 3_600_000)]);
    await expect(toast(page)).toHaveCount(0); // REST loads never toast
    await page.getByRole("button", { name: "알림 2개" }).click();
    const dialog = page.getByRole("dialog", { name: "알림" });
    const live = dialog.locator('[data-notification-id="p1"]');
    await expect(live).toContainText("친구 새벽님이 작업실(3층 2번)에서 공연을 시작했어요");
    await expect(live.getByRole("button", { name: "작업실로 가기 ›" })).toBeVisible();
    const ended = dialog.locator('[data-notification-id="old"]');
    await expect(ended).toContainText("· 끝났어요");
    await expect(ended.getByRole("button")).toHaveCount(0);
    if (evidence) await page.screenshot({ path: `${evidence}/${phone ? "inbox-phone-412" : "inbox-desktop-1920"}.png` });
    push(world, performItem("p1", false));
    await expect(live).toContainText("· 끝났어요");
    await expect(live.getByRole("button")).toHaveCount(0);
  });
}

test("the toast lasts 8 s on the fake clock, closes when its perform ends, and never repeats an id", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  const clock = await freezeClock(page);
  const world = await setup(page);
  await clock.pause();
  push(world, performItem("p1", true));
  await clock.runFor(100);
  await expect(toast(page)).toHaveCount(1);
  await clock.runFor(7_800);
  await expect(toast(page)).toHaveCount(1);
  await clock.runFor(200);
  await expect(toast(page)).toHaveCount(0);
  // The same id again (a re-point or a duplicate delivery) is not a new alert.
  push(world, performItem("p1", true));
  await clock.runFor(100);
  await expect(toast(page)).toHaveCount(0);
  push(world, performItem("p2", true));
  await clock.runFor(100);
  await expect(toast(page)).toHaveAttribute("data-perform-toast", "p2");
  push(world, performItem("p2", false));
  await clock.runFor(100);
  await expect(toast(page)).toHaveCount(0);
  await page.clock.resume();
});

test("a reload that loads a live perform from REST does not toast it", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  const items = [performItem("p1", true)];
  const world = await setup(page, items);
  await expect(page.getByRole("button", { name: "알림 1개" })).toBeVisible();
  push(world, performItem("p1", true));
  await reloadWorld(page, { mapId: "hall-1f" });
  await expect(page.getByRole("button", { name: "알림 1개" })).toBeVisible();
  push(world, performItem("p1", true));
  // Barrier: a new id toasts, so the earlier push has been handled without one.
  push(world, performItem("p2", true));
  await expect(toast(page)).toHaveAttribute("data-perform-toast", "p2");
});

test("the friends tab says where a friend performs", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  await setup(page);
  await page.getByRole("tab", { name: "친구", exact: true }).click();
  const row = page.locator("[data-friend-performing]");
  await expect(row).toHaveText("3층 2번 작업실에서 공연 중");
  if (evidence) await page.screenshot({ path: `${evidence}/friends-row-desktop-1920.png` });
});

for (const phone of [false, true]) test(`${phone ? "phone 412" : "desktop 1920"}: Settings › 알림 switches friend perform alerts`, async ({ page }) => {
  await page.setViewportSize(phone ? { width: 412, height: 915 } : { width: 1920, height: 1080 });
  let stored = true;
  const puts: unknown[] = [];
  await page.route("**/api/me/notification-preferences", async route => {
    if (route.request().method() === "PUT") { puts.push(route.request().postDataJSON()); stored = (route.request().postDataJSON() as { friendPerform: boolean }).friendPerform; }
    await route.fulfill({ json: { friendPerform: stored } });
  });
  await setup(page, [], "/settings?tab=notifications");
  const settings = page.getByRole("dialog", { name: "시스템 설정" });
  await expect(settings.getByRole("tab", { name: "알림", exact: true })).toHaveAttribute("aria-selected", "true");
  const toggle = settings.getByRole("switch", { name: "친구 작업실 공연 알림" });
  await expect(toggle).toBeChecked();
  await expect(settings.getByText("친구가 자기 작업실에서 공연을 시작하면 알려요. 같은 친구는 30분에 한 번만 알려요.")).toBeVisible();
  if (evidence) await page.screenshot({ path: `${evidence}/settings-${phone ? "phone-412" : "desktop-1920"}.png` });
  await toggle.click();
  await expect(toggle).not.toBeChecked();
  await expect.poll(() => puts).toEqual([{ friendPerform: false }]);
});
