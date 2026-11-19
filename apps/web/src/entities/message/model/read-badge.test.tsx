// @vitest-environment jsdom
import { create, MessagesChangedSchema } from "@loft/protocol";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, renderHook, waitFor } from "@testing-library/react";
import type { ReactNode } from "react";
import { afterEach, expect, it, vi } from "vitest";
import { messageApi, type ConversationReadResult, type ConversationSummary } from "../api/message-api";
import { applyMessagePush, conversationsQueryKey, messageBadgeCount, threadQueryKey, type ConversationsData, type ThreadData } from "./apply";
import { useMarkThreadRead } from "./read";

afterEach(() => { cleanup(); vi.restoreAllMocks(); });

const summary = (id: string, lastId: string, unreadCount: number): ConversationSummary => ({
  id, counterpart: { userId: `user-${id}`, displayName: `이름${id}`, tag: "1234", friend: false, deleted: false },
  lastMessage: { kind: "TEXT", id: lastId, senderIsMe: false, preview: lastId, createdAt: "2026-11-16T03:00:00.000Z" }, unreadCount, canSend: true, refusal: null,
});

it("FWW m1: the read answer of an open thread never takes the ✉ badge back past a push that came during the read", async () => {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: Infinity } } });
  client.setQueryData<ConversationsData>(conversationsQueryKey, { pages: [{ items: [summary("x", "02-x", 1), summary("y", "01-y", 0)], unreadConversations: 1, nextBefore: null }], pageParams: [null] });
  client.setQueryData<ThreadData>(threadQueryKey("x"), { pages: [{ conversation: summary("x", "02-x", 1), items: [{ kind: "TEXT", gatheringId: null, id: "02-x", conversationId: "x", senderId: "other", body: "x", createdAt: "2026-11-16T03:00:00.000Z" }], counterpartReadUpTo: null, nextBefore: null }], pageParams: [null] });
  let answer: (result: ConversationReadResult) => void = () => {};
  const read = vi.spyOn(messageApi, "read").mockReturnValue(new Promise(resolve => { answer = resolve; }));
  const wrapper = ({ children }: { children: ReactNode }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>;
  renderHook(() => useMarkThreadRead("x", true), { wrapper });
  await waitFor(() => expect(read).toHaveBeenCalledWith("x", "02-x"));
  // A message in y commits after the server counted unread for the read; its push arrives first.
  act(() => applyMessagePush(client, create(MessagesChangedSchema, {
    conversation: { id: "y", counterpart: { userId: "user-y", displayName: "이름y", tag: "1234", friend: false, deleted: false }, lastMessage: { id: "03-y", senderIsMe: false, preview: "y", createdAtMs: BigInt(Date.parse("2026-11-16T04:00:00.000Z")) }, unreadCount: 1, canSend: true },
    added: [], unreadConversations: 2,
  })));
  await act(async () => { answer({ conversation: summary("x", "02-x", 0), unreadConversations: 0 }); await Promise.resolve(); });
  await waitFor(() => expect(client.getQueryData<ThreadData>(threadQueryKey("x"))!.pages[0]!.conversation.unreadCount).toBe(0));
  expect(messageBadgeCount(client.getQueryData(conversationsQueryKey))).toBe(2);
});
