import { create, MessagesChangedSchema } from "@loft/protocol";
import { QueryClient } from "@tanstack/react-query";
import { describe, expect, it } from "vitest";
import {
  applyMessagePush, applyMessagesChanged, conversationsQueryKey, conversationItems, conversationWithQueryKey, messageBadgeCount,
  threadMessages, threadQueryKey, type ConversationsData, type ConversationSummary, type MessageItem, type ThreadData,
} from "../index";

const summary = (id: string, over: Partial<ConversationSummary> = {}): ConversationSummary => ({
  id, counterpart: { userId: `user-${id}`, displayName: `이름${id}`, tag: "1234", friend: false, deleted: false },
  lastMessage: { id: `${id}-m1`, senderIsMe: false, preview: "안녕", createdAt: "2026-11-16T03:00:00.000Z" },
  unreadCount: 0, canSend: true, refusal: null, ...over,
});
const message = (id: string, conversationId: string, createdAt: string, senderId = "other"): MessageItem => ({ id, conversationId, senderId, body: id, createdAt });
function setup() {
  const client = new QueryClient();
  client.setQueryData<ConversationsData>(conversationsQueryKey, { pages: [{ items: [summary("b", { lastMessage: { id: "b-m1", senderIsMe: false, preview: "b", createdAt: "2026-11-16T02:00:00.000Z" } }), summary("c", { lastMessage: { id: "c-m1", senderIsMe: true, preview: "c", createdAt: "2026-11-16T01:00:00.000Z" } })], unreadConversations: 0, nextBefore: null }], pageParams: [null] });
  client.setQueryData<ThreadData>(threadQueryKey("b"), { pages: [{ conversation: summary("b"), items: [message("m2", "b", "2026-11-16T02:00:00.000Z"), message("m1", "b", "2026-11-16T01:00:00.000Z", "me")], counterpartReadUpTo: null, nextBefore: null }], pageParams: [null] });
  return client;
}

describe("applyMessagesChanged (R21 push apply, one react-query cache)", () => {
  it("a new message moves the conversation to the top, adds the bubble and sets the badge", () => {
    const client = setup();
    const updated = summary("b", { unreadCount: 2, lastMessage: { id: "m3", senderIsMe: false, preview: "새 쪽지", createdAt: "2026-11-16T04:00:00.000Z" } });
    applyMessagesChanged(client, { conversation: updated, added: [message("m3", "b", "2026-11-16T04:00:00.000Z")], unreadConversations: 1 });
    expect(conversationItems(client.getQueryData(conversationsQueryKey)).map(c => [c.id, c.unreadCount])).toEqual([["b", 2], ["c", 0]]);
    expect(messageBadgeCount(client.getQueryData(conversationsQueryKey))).toBe(1);
    expect(threadMessages(client.getQueryData(threadQueryKey("b"))).map(m => m.id)).toEqual(["m3", "m2", "m1"]);
    expect(client.getQueryData<ThreadData>(threadQueryKey("b"))!.pages[0]!.conversation.unreadCount).toBe(2);
  });

  it("a conversation that is not listed yet is inserted at its place (newest first)", () => {
    const client = setup();
    applyMessagesChanged(client, { conversation: summary("a", { lastMessage: { id: "a-m1", senderIsMe: false, preview: "a", createdAt: "2026-11-16T01:30:00.000Z" } }), added: [message("a-m1", "a", "2026-11-16T01:30:00.000Z")], unreadConversations: 2 });
    expect(conversationItems(client.getQueryData(conversationsQueryKey)).map(c => c.id)).toEqual(["b", "a", "c"]);
  });

  it("the same push twice (and an id already loaded) never duplicates", () => {
    const client = setup();
    const change = { conversation: summary("b", { lastMessage: { id: "m3", senderIsMe: false, preview: "x", createdAt: "2026-11-16T04:00:00.000Z" } }), added: [message("m3", "b", "2026-11-16T04:00:00.000Z"), message("m2", "b", "2026-11-16T02:00:00.000Z")], unreadConversations: 1 };
    applyMessagesChanged(client, change);
    applyMessagesChanged(client, change);
    expect(threadMessages(client.getQueryData(threadQueryKey("b"))).map(m => m.id)).toEqual(["m3", "m2", "m1"]);
    expect(conversationItems(client.getQueryData(conversationsQueryKey)).map(c => c.id)).toEqual(["b", "c"]);
  });

  it("a read receipt moves 읽음 forward only and changes no bubbles", () => {
    const client = setup();
    applyMessagesChanged(client, { conversation: summary("b"), added: [], counterpartReadUpTo: "m2", unreadConversations: 0 });
    expect(client.getQueryData<ThreadData>(threadQueryKey("b"))!.pages[0]!.counterpartReadUpTo).toBe("m2");
    applyMessagesChanged(client, { conversation: summary("b"), added: [], counterpartReadUpTo: "m1", unreadConversations: 0 });
    expect(client.getQueryData<ThreadData>(threadQueryKey("b"))!.pages[0]!.counterpartReadUpTo).toBe("m2");
    applyMessagesChanged(client, { conversation: summary("b"), added: [], unreadConversations: 0 });
    expect(client.getQueryData<ThreadData>(threadQueryKey("b"))!.pages[0]!.counterpartReadUpTo).toBe("m2");
    expect(threadMessages(client.getQueryData(threadQueryKey("b")))).toHaveLength(2);
  });

  it("a tombstone (counterpart deleted) drops the bubbles and keeps the conversation in place", () => {
    const client = setup();
    const tombstone = summary("c", { counterpart: { userId: "user-c", displayName: null, tag: null, friend: false, deleted: true }, lastMessage: null, canSend: false, refusal: "MSG-002" });
    client.setQueryData<ThreadData>(threadQueryKey("c"), { pages: [{ conversation: summary("c"), items: [message("c-m1", "c", "2026-11-16T01:00:00.000Z")], counterpartReadUpTo: null, nextBefore: "x" }], pageParams: [null] });
    applyMessagesChanged(client, { conversation: tombstone, added: [], unreadConversations: 0 });
    const list = conversationItems(client.getQueryData(conversationsQueryKey));
    expect(list.map(c => c.id)).toEqual(["b", "c"]);
    expect(list[1]!.counterpart.deleted).toBe(true);
    const thread = client.getQueryData<ThreadData>(threadQueryKey("c"))!;
    expect(threadMessages(thread)).toEqual([]);
    expect(thread.pages[0]!.conversation.canSend).toBe(false);
    expect(thread.pages.at(-1)!.nextBefore).toBeNull();
  });

  it("an open empty thread with a person learns its conversation from the first push", () => {
    const client = setup();
    client.setQueryData(conversationWithQueryKey("user-z"), { conversation: null, counterpart: summary("z").counterpart });
    applyMessagesChanged(client, { conversation: summary("z"), added: [message("z-m1", "z", "2026-11-16T05:00:00.000Z", "me")], unreadConversations: 0 });
    expect(client.getQueryData<{ conversation: ConversationSummary | null }>(conversationWithQueryKey("user-z"))!.conversation?.id).toBe("z");
  });

  it("maps the protobuf push to the REST shapes", () => {
    const client = setup();
    applyMessagePush(client, create(MessagesChangedSchema, {
      conversation: { id: "b", counterpart: { userId: "user-b", displayName: "이름b", tag: "1234", friend: true, deleted: false }, lastMessage: { id: "m3", senderIsMe: false, preview: "p", createdAtMs: BigInt(Date.parse("2026-11-16T04:00:00.000Z")) }, unreadCount: 1, canSend: false, refusal: "MSG-004" },
      added: [{ id: "m3", conversationId: "b", senderId: "other", body: "줄1\n줄2", createdAtMs: BigInt(Date.parse("2026-11-16T04:00:00.000Z")) }],
      counterpartReadUpTo: "m1", unreadConversations: 3,
    }));
    const thread = client.getQueryData<ThreadData>(threadQueryKey("b"))!;
    expect(thread.pages[0]!.items[0]).toEqual({ id: "m3", conversationId: "b", senderId: "other", body: "줄1\n줄2", createdAt: "2026-11-16T04:00:00.000Z" });
    expect(thread.pages[0]!.conversation).toMatchObject({ canSend: false, refusal: "MSG-004", counterpart: { friend: true } });
    expect(thread.pages[0]!.counterpartReadUpTo).toBe("m1");
    expect(messageBadgeCount(client.getQueryData(conversationsQueryKey))).toBe(3);
  });

  it("I1: a read answer that arrives after a newer push never rolls the summary, the badge or unread back", () => {
    const client = setup();
    const newer = summary("b", { unreadCount: 1, lastMessage: { id: "m3", senderIsMe: false, preview: "m3", createdAt: "2026-11-16T04:00:00.000Z" } });
    applyMessagesChanged(client, { conversation: newer, added: [message("m3", "b", "2026-11-16T04:00:00.000Z")], unreadConversations: 1 });
    // The HTTP answer to "read up to m2" was computed before m3 existed.
    const stale = summary("b", { unreadCount: 0, lastMessage: { id: "m2", senderIsMe: false, preview: "m2", createdAt: "2026-11-16T02:00:00.000Z" } });
    applyMessagesChanged(client, { conversation: stale, added: [], unreadConversations: 0 });
    const row = conversationItems(client.getQueryData(conversationsQueryKey))[0]!;
    expect([row.id, row.lastMessage?.id, row.unreadCount]).toEqual(["b", "m3", 1]);
    expect(messageBadgeCount(client.getQueryData(conversationsQueryKey))).toBe(1);
    expect(client.getQueryData<ThreadData>(threadQueryKey("b"))!.pages[0]!.conversation.unreadCount).toBe(1);
  });

  it("I1: a late push still adds its bubble and read receipt but not its older summary", () => {
    const client = setup();
    applyMessagesChanged(client, { conversation: summary("b", { unreadCount: 0, lastMessage: { id: "m4", senderIsMe: true, preview: "m4", createdAt: "2026-11-16T05:00:00.000Z" } }), added: [message("m4", "b", "2026-11-16T05:00:00.000Z", "me")], unreadConversations: 0 });
    applyMessagesChanged(client, { conversation: summary("b", { unreadCount: 1, lastMessage: { id: "m3", senderIsMe: false, preview: "m3", createdAt: "2026-11-16T04:00:00.000Z" } }), added: [message("m3", "b", "2026-11-16T04:00:00.000Z")], counterpartReadUpTo: "m2", unreadConversations: 1 });
    const thread = client.getQueryData<ThreadData>(threadQueryKey("b"))!;
    expect(threadMessages(thread).map(m => m.id)).toEqual(["m4", "m3", "m2", "m1"]);
    expect(thread.pages[0]!.counterpartReadUpTo).toBe("m2");
    expect(thread.pages[0]!.conversation.lastMessage?.id).toBe("m4");
    expect(conversationItems(client.getQueryData(conversationsQueryKey))[0]!.lastMessage?.id).toBe("m4");
    expect(messageBadgeCount(client.getQueryData(conversationsQueryKey))).toBe(0);
  });

  it("I1: for the same last message, a read (lower unread) is newer than an earlier push", () => {
    const client = setup();
    const last = { id: "m3", senderIsMe: false, preview: "m3", createdAt: "2026-11-16T04:00:00.000Z" };
    applyMessagesChanged(client, { conversation: summary("b", { unreadCount: 0, lastMessage: last }), added: [], unreadConversations: 0 });
    applyMessagesChanged(client, { conversation: summary("b", { unreadCount: 1, lastMessage: last }), added: [message("m3", "b", last.createdAt)], unreadConversations: 1 });
    expect(conversationItems(client.getQueryData(conversationsQueryKey))[0]!.unreadCount).toBe(0);
    expect(messageBadgeCount(client.getQueryData(conversationsQueryKey))).toBe(0);
  });

  it("M6: the badge count lives on the first page only", () => {
    const client = setup();
    client.setQueryData<ConversationsData>(conversationsQueryKey, previous => ({ ...previous!, pages: [...previous!.pages, { items: [], unreadConversations: 0, nextBefore: null }], pageParams: [null, "x"] }));
    applyMessagesChanged(client, { conversation: summary("c", { lastMessage: { id: "c-m9", senderIsMe: false, preview: "x", createdAt: "2026-11-16T09:00:00.000Z" }, unreadCount: 1 }), added: [], unreadConversations: 4 });
    const data = client.getQueryData<ConversationsData>(conversationsQueryKey)!;
    expect(data.pages.map(page => page.unreadConversations)).toEqual([4, 0]);
  });
});
