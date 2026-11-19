import { Facing, NotificationKind } from "@loft/protocol";
import { expect, test, type Page } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import type { components } from "../src/shared/api/http/schema";
import { fakeWorld, gotoWorld, reloadWorld, type FakeWorld } from "./support";

/** M22 W2: message rows in the inbox (② R15) and Settings › 알림 › 쪽지 받기 (⑥ R20b). Routed REST + fakeWorld pushes. */
type Item = components["schemas"]["NotificationItem"];
type Receive = components["schemas"]["MessageSettings"]["receive"];
const evidence = process.env.LOFT_E2E_EVIDENCE_DIR;
const ME = "00000000-0000-4000-8000-0000000000aa";
const SAND = { userId: "00000000-0000-4000-8000-0000000000b2", displayName: "모래", tag: "0415" };
const DAWN = { userId: "00000000-0000-4000-8000-0000000000d1", displayName: "새벽", tag: "0001" };
const CONVERSATION = "019a0000-0000-7000-8000-00000000c0a1";
const minutesAgo = (n: number) => new Date(Date.now() - n * 60_000).toISOString();
const messageItem = (id: string, count: number, preview: string, createdAt: string, read = false, actor: { userId: string; displayName: string | null; tag: string | null } = SAND): Item => ({
  id, kind: "MESSAGE_RECEIVED", createdAt, read, actor, studio: null, friendRequest: null, perform: null,
  message: { conversationId: CONVERSATION, count, preview },
});
const performItem = (id: string, createdAt: string): Item => ({
  id, kind: "FRIEND_PERFORM_STARTED", createdAt, read: false, actor: DAWN, studio: null, friendRequest: null,
  perform: { studioId: "dawn-room", floor: 3, slot: 2, live: true }, message: null,
});
const lines = [
  { id: "019a0000-0000-7000-8000-000000000101", body: "오늘 저녁에 시간 돼?", createdAt: minutesAgo(4) },
  { id: "019a0000-0000-7000-8000-000000000102", body: "오늘 9시에 같이 들을래?", createdAt: minutesAgo(3) },
];

async function setup(page: Page, { items = [] as Item[], url = "/" } = {}) {
  const requests = { notificationGets: 0, notificationReads: [] as string[][], conversationReads: [] as { id: string; upTo: string }[] };
  await page.route("**/api/me", route => route.fulfill({ json: { id: ME, email: "me@example.com", role: "USER", nickname: { name: "하늘", tag: "8400", display: "하늘#8400" }, avatar: avatar.default, onboarding: "COMPLETE" } }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404 }));
  await page.route("**/api/me/notifications?*", route => {
    const studioOnly = new URL(route.request().url()).searchParams.has("filter");
    if (!studioOnly) requests.notificationGets++;
    return route.fulfill({ json: { items: studioOnly ? [] : items, unreadCount: items.filter(i => !i.read).length, nextBefore: null } });
  });
  await page.route("**/api/me/notifications/read", async route => {
    const { ids } = route.request().postDataJSON() as { ids: string[] };
    requests.notificationReads.push(ids);
    items = items.map(i => ids.includes(i.id) ? { ...i, read: true } : i);
    await route.fulfill({ json: { unreadCount: items.filter(i => !i.read).length } });
  });
  // Just enough of the 쪽지함 REST (R10) for one conversation with 모래.
  const summary = (unreadCount: number) => ({ id: CONVERSATION, counterpart: { ...SAND, friend: true, deleted: false }, unreadCount, canSend: true, refusal: null,
    lastMessage: { kind: "TEXT", id: lines[1]!.id, senderIsMe: false, preview: lines[1]!.body, createdAt: lines[1]!.createdAt } });
  let unread = 2;
  await page.route(/\/api\/me\/conversations(\/|\?|$)/, async route => {
    const path = decodeURIComponent(new URL(route.request().url()).pathname.replace("/api/me/conversations", ""));
    if (path === "") return route.fulfill({ json: { items: [summary(unread)], unreadConversations: unread ? 1 : 0, nextBefore: null } });
    if (path === `/${CONVERSATION}/messages`) return route.fulfill({ json: { conversation: summary(unread), items: lines.map(line => ({ ...line, kind: "TEXT", gatheringId: null, conversationId: CONVERSATION, senderId: SAND.userId })).reverse(), counterpartReadUpTo: null, nextBefore: null } });
    if (path === `/${CONVERSATION}/read`) {
      requests.conversationReads.push({ id: CONVERSATION, upTo: (route.request().postDataJSON() as { upTo: string }).upTo });
      unread = 0;
      return route.fulfill({ json: { unreadConversations: 0, conversation: summary(0) } });
    }
    return route.fulfill({ status: 404, json: { code: "MSG-009" } });
  });
  await page.route("**/api/friends", route => route.fulfill({ json: { friends: [{ user: { userId: SAND.userId, nickname: "모래", tag: "0415", avatar: avatar.default }, presence: { status: "ONLINE", floor: { id: "1", number: 1 }, studio: null, performing: null }, studio: null }], received: [], sent: [], acceptsRequests: true } }));
  const world = await fakeWorld(page, {
    snapshot: () => ({ seq: 1n, selfUserId: ME, floor: { floorId: "1", number: 1, mapId: "hall-1f" },
      presences: [{ userId: ME, displayName: "하늘", tag: "8400", x: 144, y: 144, facing: Facing.DOWN, appearance: avatar.default }] }),
  });
  await gotoWorld(page, { url, mapId: "hall-1f" });
  return { world, requests };
}
/** The server's NotificationsChanged (direct, seq 0) for one message item. */
function push(world: FakeWorld, item: Item, unreadCount: number) {
  world.send({ body: { case: "notificationsChanged", value: { unreadCount, upserted: [{ id: item.id, kind: NotificationKind.MESSAGE_RECEIVED,
    createdAtMs: BigInt(Date.parse(item.createdAt)), read: item.read, actor: { userId: item.actor!.userId, displayName: item.actor!.displayName ?? undefined, tag: item.actor!.tag ?? undefined },
    message: { conversationId: item.message!.conversationId, count: item.message!.count, preview: item.message!.preview } }] } } });
}
const bell = (page: Page, count: number) => page.getByRole("button", { name: `알림 ${count}개` });
const inbox = (page: Page) => page.getByRole("dialog", { name: "알림" });
const shot = async (page: Page, name: string) => { if (evidence) await page.screenshot({ path: `${evidence}/${name}.png` }); };

for (const phone of [false, true]) {
  const size = phone ? { width: 412, height: 915 } : { width: 1920, height: 1080 };
  const tag = phone ? "phone 412" : "desktop 1920";

  test(`${tag}: pushed message rows collapse in place and 쪽지 읽기 opens that conversation`, async ({ page }) => {
    await page.setViewportSize(size);
    const { world, requests } = await setup(page);
    await expect(bell(page, 0)).toBeVisible();
    const gets = requests.notificationGets;
    push(world, messageItem("m1", 1, lines[0]!.body, lines[0]!.createdAt), 1);
    await expect(bell(page, 1)).toBeVisible();
    // The second message collapses into the same unread row (R15). Nothing on screen changes while the inbox is closed
    // (the server's count stays 1), so the collapse is proven by the row below: one row, · 2개, the newer preview.
    push(world, messageItem("m1", 2, lines[1]!.body, lines[1]!.createdAt), 1);
    await bell(page, 1).click();
    const row = inbox(page).locator('[data-notification-id="m1"]');
    await expect(row.locator("p").first()).toHaveText("모래님이 쪽지를 보냈어요 · 2개");
    await expect(row.locator("[data-message-preview]")).toHaveText(`“${lines[1]!.body}”`);
    await expect(inbox(page).locator("[data-notification-id]")).toHaveCount(1);
    expect(requests.notificationGets).toBe(gets);
    const read = row.getByRole("button", { name: "쪽지 읽기 ›" });
    if (phone) expect((await read.boundingBox())!.height).toBeGreaterThanOrEqual(44);
    await read.click();
    await expect(inbox(page)).toHaveCount(0);
    const thread = page.getByRole("dialog", { name: "쪽지함" }).getByRole("region", { name: "모래" });
    await expect(thread.getByText(lines[1]!.body)).toBeVisible();
    await expect.poll(() => requests.conversationReads).toEqual([{ id: CONVERSATION, upTo: lines[1]!.id }]);
  });

  test(`${tag}: reading the conversation elsewhere marks the row read through its push`, async ({ page }) => {
    await page.setViewportSize(size);
    const item = messageItem("m1", 2, lines[1]!.body, lines[1]!.createdAt);
    const { world, requests } = await setup(page, { items: [item] });
    await expect(bell(page, 1)).toBeVisible();
    const gets = requests.notificationGets;
    await page.getByRole("button", { name: "쪽지함 · 안 읽은 대화 1개" }).click();
    const messages = page.getByRole("dialog", { name: "쪽지함" });
    await messages.getByRole("button", { name: /모래/ }).click();
    await expect(messages.getByRole("region", { name: "모래" }).getByText(lines[1]!.body)).toBeVisible();
    await expect.poll(() => requests.conversationReads).toEqual([{ id: CONVERSATION, upTo: lines[1]!.id }]);
    // The server answers the conversation read with the item's read push (R15): badge and row update, no refetch.
    push(world, { ...item, read: true }, 0);
    if (phone) await messages.getByRole("button", { name: "닫기" }).click(); else await page.keyboard.press("Escape");
    await expect(messages).toHaveCount(0);
    await expect(bell(page, 0)).toBeVisible();
    await bell(page, 0).click();
    await expect(inbox(page).locator('[data-notification-id="m1"]')).toContainText("모래님이 쪽지를 보냈어요 · 2개");
    await expect(inbox(page).locator('[data-notification-id="m1"]')).not.toHaveAttribute("data-unread");
    expect(requests.notificationReads).toEqual([]);
    expect(requests.notificationGets).toBe(gets);
  });

  test(`${tag}: ② the inbox with perform and message rows`, async ({ page }) => {
    await page.setViewportSize(size);
    await setup(page, { items: [
      performItem("p1", minutesAgo(0)),
      messageItem("m1", 2, lines[1]!.body, lines[1]!.createdAt),
      messageItem("m2", 1, "아까 홀에서 튼 곡 제목 알 수 있을까요? 처음 듣는 곡인데 너무 좋아서 계속 생각나요. 혹시 SoundCloud 에도 있나요?", minutesAgo(30), true, { userId: "00000000-0000-4000-8000-0000000000b1", displayName: "루나", tag: "2620" }),
      messageItem("m3", 3, "", minutesAgo(90), true, { userId: "00000000-0000-4000-8000-0000000000b9", displayName: null, tag: null }),
    ] });
    await bell(page, 2).click();
    const dialog = inbox(page);
    await expect(dialog.locator('[data-notification-id="m1"]')).toContainText("모래님이 쪽지를 보냈어요 · 2개");
    // One line with an ellipsis, never wider than the row.
    const long = dialog.locator('[data-notification-id="m2"] [data-message-preview]');
    expect(await long.evaluate(element => element.getClientRects().length === 1 && element.scrollWidth > element.clientWidth && getComputedStyle(element).textOverflow === "ellipsis")).toBe(true);
    const gone = dialog.locator('[data-notification-id="m3"]');
    await expect(gone).toContainText("탈퇴한 사용자님이 쪽지를 보냈어요 · 3개");
    await expect(gone.getByRole("button")).toHaveCount(0);
    await expect(gone.locator("[data-message-preview]")).toHaveCount(0);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    await shot(page, phone ? "02-inbox-412" : "02-inbox-1920");
  });

  test(`${tag}: ⑥ 쪽지 받기 saves, moves with the arrow keys, persists and rolls back a failed save`, async ({ page }) => {
    await page.setViewportSize(size);
    let stored: Receive = "EVERYONE";
    let fail = false;
    // After the failed save, the refetch is held: only the client's rollback can show the old choice until released.
    let releaseReload = () => {};
    const reload = new Promise<void>(resolve => { releaseReload = resolve; });
    const puts: unknown[] = [];
    await page.route("**/api/me/message-settings", async route => {
      if (route.request().method() === "PUT") {
        const body = route.request().postDataJSON() as { receive: Receive };
        puts.push(body);
        if (fail) return route.fulfill({ status: 500, json: { code: "COM-500" } });
        stored = body.receive;
      } else if (fail) await reload;
      await route.fulfill({ json: { receive: stored } });
    });
    await setup(page, { url: "/settings?tab=notifications" });
    const settings = page.getByRole("dialog", { name: "시스템 설정" });
    await expect(settings.getByRole("tab", { name: "알림", exact: true })).toHaveAttribute("aria-selected", "true");
    const group = settings.getByRole("radiogroup", { name: "쪽지 받기" });
    await expect(settings.getByText("누가 나에게 새 쪽지를 보낼 수 있는지 골라요. 차단한 사람은 언제나 못 보내요.")).toBeVisible();
    const choice = (name: string) => group.getByRole("radio", { name });
    await expect(choice("모두")).toBeChecked();
    await expect(choice("모두")).toBeEnabled();
    for (const name of ["모두", "친구만", "받지 않기"]) expect((await group.locator("label").filter({ hasText: name }).boundingBox())!.height).toBeGreaterThanOrEqual(44);
    await shot(page, phone ? "06-settings-412" : "06-settings-1920");
    await group.locator("label").filter({ hasText: "친구만" }).click();
    await expect(choice("친구만")).toBeChecked();
    await expect.poll(() => puts).toEqual([{ receive: "FRIENDS" }]);
    // Keyboard: the arrow keys move the choice inside the group (native radios).
    await choice("친구만").focus();
    await page.keyboard.press("ArrowRight");
    await expect(choice("받지 않기")).toBeChecked();
    await expect.poll(() => puts).toEqual([{ receive: "FRIENDS" }, { receive: "NOBODY" }]);
    await expect.poll(() => stored).toBe("NOBODY");
    // Persisted: a fresh load shows the stored choice.
    await reloadWorld(page, { mapId: "hall-1f" });
    await expect(page.getByRole("dialog", { name: "시스템 설정" }).getByRole("radio", { name: "받지 않기" })).toBeChecked();
    // A failed save rolls back with its inline error.
    fail = true;
    await page.getByRole("dialog", { name: "시스템 설정" }).getByRole("radiogroup", { name: "쪽지 받기" }).locator("label").filter({ hasText: "모두" }).click();
    await expect(page.getByRole("dialog", { name: "시스템 설정" }).getByRole("alert")).toHaveText("쪽지 받기 설정을 바꾸지 못했어요. 다시 시도해 주세요.");
    await expect(page.getByRole("dialog", { name: "시스템 설정" }).getByRole("radio", { name: "받지 않기" })).toBeChecked();
    expect(puts.at(-1)).toEqual({ receive: "EVERYONE" });
    releaseReload();
    await expect(page.getByRole("dialog", { name: "시스템 설정" }).getByRole("radio", { name: "받지 않기" })).toBeChecked();
  });
}
