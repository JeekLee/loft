import { create, NotificationKind, NotificationsChangedSchema } from "@loft/protocol";
import { QueryClient } from "@tanstack/react-query";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { applyNotificationPush, applyNotificationsChanged, notificationsQueryKey, notificationSentence, subscribePerformAlerts, type NotificationItem, type NotificationsData } from "./index";

const perform = (id: string, live = true, name: string | null = "새벽"): NotificationItem => ({
  id, kind: "FRIEND_PERFORM_STARTED", createdAt: "2026-11-16T10:00:00Z", read: false,
  actor: { userId: "u-dawn", displayName: name, tag: name ? "0001" : null }, studio: null, friendRequest: null,
  perform: { studioId: "studio-1", floor: 3, slot: 2, live },
  message: null,
});
const alerts = (client: QueryClient) => {
  const seen: string[] = [];
  subscribePerformAlerts(client, item => seen.push(item.id));
  return seen;
};

describe("friend perform pushes", () => {
  // Pushes are judged against the receipt time (fake clock): 30 s after the fixtures' createdAt.
  beforeEach(() => { vi.useFakeTimers(); vi.setSystemTime(Date.parse("2026-11-16T10:00:30Z")); });
  afterEach(() => { vi.useRealTimers(); });
  it("maps kind 6 and the perform field from the wire", () => {
    const client = new QueryClient();
    applyNotificationPush(client, create(NotificationsChangedSchema, { unreadCount: 1, upserted: [{ id: "p1", kind: NotificationKind.FRIEND_PERFORM_STARTED, createdAtMs: 5n, read: false,
      actor: { userId: "u-dawn", displayName: "새벽", tag: "0001" }, perform: { studioId: "studio-1", floorNumber: 3, slot: 2, live: true } }] }));
    const items = client.getQueryData<NotificationsData>(notificationsQueryKey)!.pages[0]!.items;
    expect(items).toEqual([{ ...perform("p1"), createdAt: new Date(5).toISOString() }]);
  });

  it("alerts only a newly seen live id, once, and never for loaded, re-pointed or ended items", () => {
    const client = new QueryClient();
    client.setQueryData<NotificationsData>(notificationsQueryKey, { pages: [{ items: [perform("loaded")], unreadCount: 1, nextBefore: null }], pageParams: [null] });
    const seen = alerts(client);
    applyNotificationsChanged(client, { upserted: [perform("loaded")], unreadCount: 1 });
    applyNotificationsChanged(client, { upserted: [perform("ended", false)], unreadCount: 2 });
    applyNotificationsChanged(client, { upserted: [perform("fresh")], unreadCount: 3 });
    applyNotificationsChanged(client, { upserted: [perform("fresh")], unreadCount: 3 });
    applyNotificationsChanged(client, { upserted: [perform("fresh", false)], unreadCount: 3 });
    applyNotificationsChanged(client, { upserted: [perform("fresh")], unreadCount: 3 });
    expect(seen).toEqual(["fresh"]);
  });

  it("remembers ids that a refetch dropped from the cache (resume is not an alert)", () => {
    const client = new QueryClient();
    const seen = alerts(client);
    applyNotificationsChanged(client, { upserted: [perform("a")], unreadCount: 1 });
    client.setQueryData<NotificationsData>(notificationsQueryKey, { pages: [{ items: [], unreadCount: 0, nextBefore: null }], pageParams: [null] });
    applyNotificationsChanged(client, { upserted: [perform("a")], unreadCount: 1 });
    expect(seen).toEqual(["a"]);
  });

  it("writes the inbox sentence with the studio place, and the deleted-user name", () => {
    expect(notificationSentence(perform("x"))).toBe("친구 새벽님이 작업실(3층 2번)에서 공연을 시작했어요");
    expect(notificationSentence(perform("x", true, null))).toBe("친구 탈퇴한 사용자님이 작업실(3층 2번)에서 공연을 시작했어요");
  });

  it("never alerts a re-point it did not see: an id beyond the loaded page or pushed before the first load", () => {
    const client = new QueryClient();
    const seen = alerts(client);
    // A re-point keeps the old createdAt: 61 s before receipt is never new, cached or not, loaded or not.
    vi.setSystemTime(Date.parse("2026-11-16T10:01:01Z"));
    applyNotificationsChanged(client, { upserted: [perform("beyond-page")], unreadCount: 1 });
    expect(client.getQueryData<NotificationsData>(notificationsQueryKey)).toBeDefined();
    const early = new QueryClient();
    const early_seen = alerts(early);
    applyNotificationsChanged(early, { upserted: [perform("before-first-load")], unreadCount: 1 });
    expect([...seen, ...early_seen]).toEqual([]);
    // Exactly 60 s old is still a fresh alert (the boundary is inclusive).
    vi.setSystemTime(Date.parse("2026-11-16T10:01:00Z"));
    applyNotificationsChanged(client, { upserted: [perform("fresh")], unreadCount: 2 });
    expect(seen).toEqual(["fresh"]);
  });

  it("judges age on the server clock it is given, not the local one", () => {
    const client = new QueryClient();
    const seen = alerts(client);
    vi.setSystemTime(Date.parse("2026-11-16T10:05:00Z")); // local clock 5 min ahead of the server
    applyNotificationsChanged(client, { upserted: [perform("p")], unreadCount: 1 }, () => Date.parse("2026-11-16T10:00:10Z"));
    expect(seen).toEqual(["p"]);
  });
});
