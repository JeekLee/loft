import { create, NotificationKind, NotificationsChangedSchema } from "@loft/protocol";
import { QueryClient } from "@tanstack/react-query";
import { describe, expect, it } from "vitest";
import { applyNotificationPush, notificationItems, notificationsQueryKey, notificationSentence, type NotificationItem, type NotificationsData } from "./index";

/** M22 W2 (R15): MESSAGE_RECEIVED items from REST and push. */
const LUNA = { userId: "u-luna", displayName: "루나", tag: "1234" };
const message = (id: string, count: number, preview: string, createdAt: string, extra: Partial<NotificationItem> = {}): NotificationItem => ({
  id, kind: "MESSAGE_RECEIVED", createdAt, read: false, actor: LUNA, studio: null, friendRequest: null, perform: null,
  message: { conversationId: "c1", count, preview }, ...extra,
});
const wire = (item: NotificationItem) => ({ id: item.id, kind: NotificationKind.MESSAGE_RECEIVED, createdAtMs: BigInt(Date.parse(item.createdAt)), read: item.read,
  actor: item.actor ? { userId: item.actor.userId, displayName: item.actor.displayName ?? undefined, tag: item.actor.tag ?? undefined } : undefined,
  message: item.message ? { conversationId: item.message.conversationId, count: item.message.count, preview: item.message.preview } : undefined });
const push = (client: QueryClient, items: NotificationItem[], unreadCount: number) =>
  applyNotificationPush(client, create(NotificationsChangedSchema, { unreadCount, upserted: items.map(wire) }));
const cached = (client: QueryClient) => notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey));

describe("message inbox items", () => {
  it("maps kind 7 and the message field from the wire", () => {
    const client = new QueryClient();
    push(client, [message("m1", 1, "안녕", "2026-11-16T10:00:00.000Z")], 1);
    expect(cached(client)).toEqual([message("m1", 1, "안녕", "2026-11-16T10:00:00.000Z")]);
    expect(client.getQueryData<NotificationsData>(notificationsQueryKey)!.pages[0]!.unreadCount).toBe(1);
  });

  it("a pushed collapse updates the row in place: one row per id, the newer count, preview and time", () => {
    const client = new QueryClient();
    push(client, [message("m1", 1, "안녕", "2026-11-16T10:00:00.000Z")], 1);
    push(client, [message("m1", 2, "오늘 9시에 같이 들을래?", "2026-11-16T10:03:00.000Z")], 1);
    expect(cached(client)).toEqual([message("m1", 2, "오늘 9시에 같이 들을래?", "2026-11-16T10:03:00.000Z")]);
  });

  it("a bumped row moves to the top, also from a later page, and a row known only by push sorts by its time", () => {
    const client = new QueryClient();
    const older = message("m-old", 1, "예전", "2026-11-10T00:00:00.000Z");
    client.setQueryData<NotificationsData>(notificationsQueryKey, { pages: [
      { items: [{ ...older, id: "f1", kind: "FRIEND_REQUEST_ACCEPTED", message: null, createdAt: "2026-11-15T00:00:00.000Z" }], unreadCount: 2, nextBefore: "f1" },
      { items: [older], unreadCount: 2, nextBefore: null },
    ], pageParams: [null, "f1"] });
    push(client, [message("m-old", 2, "새 쪽지", "2026-11-16T10:00:00.000Z")], 2);
    expect(cached(client).map(item => item.id)).toEqual(["m-old", "f1"]);
    expect(cached(client)[0]!.message).toEqual({ conversationId: "c1", count: 2, preview: "새 쪽지" });
    // A row that was never loaded (it moved above every cursor while paging) arrives only by push.
    push(client, [message("m-new", 1, "처음", "2026-11-15T12:00:00.000Z", { actor: { userId: "u-sand", displayName: "모래", tag: "0415" } })], 3);
    expect(cached(client).map(item => item.id)).toEqual(["m-old", "m-new", "f1"]);
  });

  it("the read push (conversation opened) marks the row read and lowers the count", () => {
    const client = new QueryClient();
    push(client, [message("m1", 2, "안녕", "2026-11-16T10:00:00.000Z")], 1);
    push(client, [message("m1", 2, "안녕", "2026-11-16T10:00:00.000Z", { read: true })], 0);
    expect(cached(client)[0]!.read).toBe(true);
    expect(client.getQueryData<NotificationsData>(notificationsQueryKey)!.pages[0]!.unreadCount).toBe(0);
  });

  it("names the sender, or the deleted user", () => {
    expect(notificationSentence(message("m1", 1, "안녕", "2026-11-16T10:00:00.000Z"))).toBe("루나님이 쪽지를 보냈어요");
    expect(notificationSentence(message("m1", 3, "", "2026-11-16T10:00:00.000Z", { actor: { userId: "u-luna", displayName: null, tag: null } }))).toBe("탈퇴한 사용자님이 쪽지를 보냈어요");
  });
});
