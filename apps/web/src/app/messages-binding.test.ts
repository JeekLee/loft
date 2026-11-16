import { QueryClient, InfiniteQueryObserver } from "@tanstack/react-query";
import { create, ServerMessageSchema, type ServerMessage } from "@loft/protocol";
import { afterEach, expect, it, vi } from "vitest";
import { conversationItems, conversationsQueryKey, conversationsQueryOptions, messageApi, messageBadgeCount, type ConversationsData } from "@/entities/message";
import { bindMessagesSession } from "./messages-binding";

afterEach(() => vi.restoreAllMocks());
const push = (unread: number) => create(ServerMessageSchema, { body: { case: "messagesChanged", value: {
  conversation: { id: "c1", counterpart: { userId: "u2", displayName: "루나", tag: "2620", friend: false, deleted: false }, lastMessage: { id: `m${unread}`, senderIsMe: false, preview: "안녕", createdAtMs: BigInt(unread) }, unreadCount: unread, canSend: true },
  added: [{ id: `m${unread}`, conversationId: "c1", senderId: "u2", body: "안녕", createdAtMs: BigInt(unread) }], unreadConversations: 1,
} } });

it("applies pushes to the cache and refetches page one on every (re)connect, never replaying (M19 R18)", async () => {
  const client = new QueryClient();
  let message!: (event: ServerMessage) => void;
  let status!: (status: "open" | "closed") => void;
  const list = vi.spyOn(messageApi, "list").mockResolvedValue({ items: [], unreadConversations: 0, nextBefore: null });
  const observer = new InfiniteQueryObserver(client, conversationsQueryOptions());
  const unsubscribe = observer.subscribe(() => {});
  await vi.waitFor(() => expect(client.getQueryData(conversationsQueryKey)).toBeDefined());
  const off = bindMessagesSession(client, { onMessage: fn => { message = fn; return () => {}; }, onStatus: fn => { status = fn; return () => {}; } });
  message(push(1));
  expect(conversationItems(client.getQueryData<ConversationsData>(conversationsQueryKey)).map(c => c.id)).toEqual(["c1"]);
  expect(messageBadgeCount(client.getQueryData(conversationsQueryKey))).toBe(1);
  status("open");
  await vi.waitFor(() => expect(list).toHaveBeenCalledTimes(2));
  expect(list.mock.calls[1]?.[0]?.before).toBeNull();
  status("closed"); status("open");
  await vi.waitFor(() => expect(list).toHaveBeenCalledTimes(3));
  off(); unsubscribe();
});

it("a push that lands during the reconnect fetch survives the older REST answer", async () => {
  const client = new QueryClient();
  let message!: (event: ServerMessage) => void;
  let status!: (status: "open") => void;
  let answer!: (page: { items: never[]; unreadConversations: number; nextBefore: null }) => void;
  const list = vi.spyOn(messageApi, "list").mockResolvedValueOnce({ items: [], unreadConversations: 0, nextBefore: null }).mockImplementationOnce(() => new Promise(resolve => { answer = resolve; }));
  const unsubscribe = new InfiniteQueryObserver(client, conversationsQueryOptions()).subscribe(() => {});
  await vi.waitFor(() => expect(client.getQueryData(conversationsQueryKey)).toBeDefined());
  const off = bindMessagesSession(client, { onMessage: fn => { message = fn; return () => {}; }, onStatus: fn => { status = fn; return () => {}; } });
  status("open");
  await vi.waitFor(() => expect(list).toHaveBeenCalledTimes(2));
  message(push(1));
  answer({ items: [], unreadConversations: 0, nextBefore: null });
  await vi.waitFor(() => expect(conversationItems(client.getQueryData<ConversationsData>(conversationsQueryKey)).map(c => c.id)).toEqual(["c1"]));
  expect(messageBadgeCount(client.getQueryData(conversationsQueryKey))).toBe(1);
  off(); unsubscribe();
});

it("teardown stops a queued reconnect fetch", async () => {
  const client = new QueryClient();
  let status!: (status: "open") => void;
  const list = vi.spyOn(messageApi, "list").mockResolvedValue({ items: [], unreadConversations: 0, nextBefore: null });
  const off = bindMessagesSession(client, { onMessage: () => () => {}, onStatus: fn => { status = fn; return () => {}; } });
  status("open"); off();
  await new Promise(resolve => setTimeout(resolve, 0));
  expect(list).not.toHaveBeenCalled();
});
