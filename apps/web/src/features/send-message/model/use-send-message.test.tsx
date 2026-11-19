// @vitest-environment jsdom
import { create, MessagesChangedSchema } from "@loft/protocol";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, renderHook } from "@testing-library/react";
import type { ReactNode } from "react";
import { afterEach, expect, it, vi } from "vitest";
import { applyMessagePush, applyMessagesChanged, messageApi, messagesPushVersion, type ConversationSummary, type SentMessage } from "@/entities/message";
import { useSendMessage } from "./use-send-message";

vi.mock("@/entities/message", async importOriginal => {
  const original = await importOriginal<typeof import("@/entities/message")>();
  return { ...original, applyMessagesChanged: vi.fn(original.applyMessagesChanged) };
});
afterEach(() => { cleanup(); vi.restoreAllMocks(); vi.mocked(applyMessagesChanged).mockClear(); });

const summary: ConversationSummary = {
  id: "c1", counterpart: { userId: "luna", displayName: "루나", tag: "2620", friend: false, deleted: false },
  lastMessage: { kind: "TEXT", id: "m2", senderIsMe: true, preview: "안녕", createdAt: "2026-11-16T10:00:00Z" }, unreadCount: 0, canSend: true, refusal: null,
};

/**
 * FWW review M4: a send answer has no `unreadConversations` today, so the guard is inert; this pins that the answer is
 * applied with the push version from when the send started, so a count added to it later is guarded from day one.
 */
it("applies the send answer with the push version from when the send started", async () => {
  const client = new QueryClient();
  let answer: (sent: SentMessage) => void = () => {};
  vi.spyOn(messageApi, "send").mockReturnValue(new Promise(resolve => { answer = resolve; }));
  const wrapper = ({ children }: { children: ReactNode }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>;
  const { result } = renderHook(() => useSendMessage(() => "client-1"), { wrapper });
  const sending = act(() => result.current.mutateAsync({ recipientId: "luna", body: "안녕" }));
  // A push lands while the send is on the wire.
  act(() => applyMessagePush(client, create(MessagesChangedSchema, {
    conversation: { id: "c2", counterpart: { userId: "sol", displayName: "솔", tag: "1111", friend: false, deleted: false }, unreadCount: 1, canSend: true },
    added: [], unreadConversations: 1,
  })));
  answer({ conversation: summary, message: { kind: "TEXT", gatheringId: null, id: "m2", conversationId: "c1", senderId: "me", body: "안녕", createdAt: "2026-11-16T10:00:00Z" } });
  await sending;
  const fromSend = vi.mocked(applyMessagesChanged).mock.calls.find(([, change]) => change.added.some(item => item.id === "m2"));
  expect(messagesPushVersion(client)).toBe(1);
  expect(fromSend?.[2]).toBe(0);
});
