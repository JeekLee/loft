import { QueryClient } from "@tanstack/react-query";
import { describe, expect, it } from "vitest";
import { applyNotificationsChanged, notificationBadge, notificationRelativeTime, notificationsQueryKey, notificationItems, type NotificationItem, type NotificationsData } from "./index";
const item = (id: string, createdAt = "2026-11-12T00:00:00Z"): NotificationItem => ({ id, createdAt, read: false, kind: "STUDIO_APPROVED", actor: null, studio: null, friendRequest: null, perform: null, message: null });
describe("notification cache", () => {
  it("upserts in newest order across pages without duplicate ids and survives 30 pushes", () => {
    const client = new QueryClient();
    client.setQueryData<NotificationsData>(notificationsQueryKey, { pages: [{ items: [item("a")], unreadCount: 1, nextBefore: "a" }, { items: [item("b")], unreadCount: 1, nextBefore: null }], pageParams: [null, "a"] });
    for (let n = 0; n < 30; n++) applyNotificationsChanged(client, { upserted: [item(String(n), `2026-11-12T00:00:${String(n).padStart(2, "0")}Z`)], unreadCount: n + 2 });
    applyNotificationsChanged(client, { upserted: [{ ...item("b"), read: true }], unreadCount: 30 });
    const data = client.getQueryData<NotificationsData>(notificationsQueryKey)!;
    const items = data.pages.flatMap(p => p.items);
    expect(items).toHaveLength(32);
    expect(items[0]?.id).toBe("29");
    expect(items.find(i => i.id === "b")?.read).toBe(true);
    expect(data.pages[0]?.unreadCount).toBe(30);
    expect(data.pages[0]?.nextBefore).toBe("a");
  });
  it.each([[0, null], [1, "1"], [9, "9"], [10, "9+"]])("badge %s", (n, label) => expect(notificationBadge(n)).toBe(label));
  it("formats minute, hour, KST day and month boundaries with an injected clock", () => {
    const now = () => Date.parse("2026-11-12T15:00:00Z");
    expect(notificationRelativeTime("2026-11-12T14:59:30Z", now)).toBe("방금");
    expect(notificationRelativeTime("2026-11-12T14:59:00Z", now)).toBe("1분 전");
    expect(notificationRelativeTime("2026-11-12T14:00:00Z", now)).toBe("1시간 전");
    expect(notificationRelativeTime("2026-11-11T15:00:00Z", now)).toBe("어제");
    expect(notificationRelativeTime("2026-11-10T16:00:00Z", now)).toBe("11월 11일");
  });
});
it("read pushes identify the changed item even while other unread items remain", () => {
  const client = new QueryClient();
  applyNotificationsChanged(client, { upserted: [item("studio"), item("friend")], unreadCount: 2 });
  applyNotificationsChanged(client, { upserted: [{ ...item("studio"), read: true }], unreadCount: 1 });
  const data = client.getQueryData<NotificationsData>(notificationsQueryKey)!;
  expect(data.pages[0]?.items.find(i => i.id === "studio")?.read).toBe(true);
  expect(data.pages[0]?.items.find(i => i.id === "friend")?.read).toBe(false);
  expect(data.pages[0]?.unreadCount).toBe(1);
});

it("I4 globally orders an uncached historical read upsert without changing cursors", () => {
  const client = new QueryClient();
  client.setQueryData<NotificationsData>(notificationsQueryKey, { pages: [{ items: [item("b", "2026-11-12T03:00:00Z")], unreadCount: 2, nextBefore: "b" }, { items: [item("a", "2026-11-12T02:00:00Z")], unreadCount: 2, nextBefore: "a" }], pageParams: [null, "b"] });
  applyNotificationsChanged(client, { upserted: [{ ...item("old", "2026-11-12T01:00:00Z"), read: true }], unreadCount: 2 });
  const data = client.getQueryData<NotificationsData>(notificationsQueryKey)!;
  expect(notificationItems(data).map(i => i.id)).toEqual(["b", "a", "old"]);
  expect(data.pages.map(p => p.nextBefore)).toEqual(["b", "a"]);
});
it("I1 independent unread-studio cache orders inserts and removes read upserts", async () => {
  const { unreadStudioNotificationsQueryKey } = await import("./index");
  const client = new QueryClient();
  applyNotificationsChanged(client, { upserted: [item("new", "2026-11-12T03:00:00Z"), item("old", "2026-11-12T01:00:00Z")], unreadCount: 2 });
  expect(client.getQueryData<{ items: NotificationItem[] }>(unreadStudioNotificationsQueryKey)?.items.map(i => i.id)).toEqual(["old", "new"]);
  applyNotificationsChanged(client, { upserted: [{ ...item("old"), read: true }], unreadCount: 1 });
  expect(client.getQueryData<{ items: NotificationItem[] }>(unreadStudioNotificationsQueryKey)?.items.map(i => i.id)).toEqual(["new"]);
});
