import { QueryClient } from "@tanstack/react-query";
import { create, ServerMessageSchema, type ServerMessage } from "@loft/protocol";
import { afterEach, expect, it, vi } from "vitest";
import { notificationApi, notificationItems, notificationsQueryKey, type NotificationsData } from "@/entities/notification";
import { features } from "@/shared/config/features";
import { bindNotificationsSession } from "./notifications-binding";
afterEach(() => vi.restoreAllMocks());
it("applies a burst without REST and repairs on every reopen without replaying pages", async () => {
  const client = new QueryClient();
  let message!: (event: ServerMessage) => void;
  let status!: (status: "open" | "closed") => void;
  const offMessage = vi.fn(), offStatus = vi.fn();
  const list = vi.spyOn(notificationApi, "list").mockResolvedValue({ items: [], unreadCount: 0, nextBefore: null });
  const off = bindNotificationsSession(client, { onMessage: fn => { message = fn; return offMessage; }, onStatus: fn => { status = fn; return offStatus; } });
  for (let n = 0; n < 30; n++) message(create(ServerMessageSchema, { body: { case: "notificationsChanged", value: { upserted: [{ id: String(n), kind: 1, createdAtMs: BigInt(n) }], unreadCount: n + 1 } } }));
  expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey))).toHaveLength(30);
  expect(list).not.toHaveBeenCalled();
  status("open"); await vi.waitFor(() => expect(list).toHaveBeenCalledTimes(1));
  expect(list.mock.calls[0]?.[0]?.before).toBeNull();
  status("closed"); status("open"); await vi.waitFor(() => expect(list).toHaveBeenCalledTimes(2));
  off(); expect(offMessage).toHaveBeenCalledOnce(); expect(offStatus).toHaveBeenCalledOnce();
});
it("flag off subscribes to nothing", () => {
  const original = features.notifications; Reflect.set(features, "notifications", false);
  const onMessage = vi.fn(), onStatus = vi.fn();
  bindNotificationsSession(new QueryClient(), { onMessage, onStatus });
  expect(onMessage).not.toHaveBeenCalled(); expect(onStatus).not.toHaveBeenCalled();
  Reflect.set(features, "notifications", original);
});
it("teardown prevents a queued reconnect fetch from reviving the previous account's cache", async () => {
  const client = new QueryClient();
  let status!: (status: "open") => void;
  const list = vi.spyOn(notificationApi, "list").mockResolvedValue({ items: [], unreadCount: 0, nextBefore: null });
  const off = bindNotificationsSession(client, { onMessage: () => () => {}, onStatus: fn => { status = fn; return () => {}; } });
  status("open"); off();
  await new Promise(resolve => setTimeout(resolve, 0));
  expect(list).not.toHaveBeenCalled();
  expect(client.getQueryData(notificationsQueryKey)).toBeUndefined();
});
