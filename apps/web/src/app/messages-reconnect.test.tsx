// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { blocksQueryKey } from "@/entities/block";
import { friendsQueryKey } from "@/entities/friend";
import { messageApi, type ConversationSummary, type ConversationThread, type MessageItem } from "@/entities/message";
import { createWorld, WorldProvider } from "@/entities/world";
import { activeWindowStore, openMessages } from "@/features/game-shell";
import { worldMessages as m } from "@/shared/api/mocks";
import { MessagesHudButton, MessagesWindow } from "@/widgets/messages-window";
import { bindMessagesSession } from "./messages-binding";

const layout = vi.hoisted(() => ({ phone: false }));
vi.mock("@/shared/lib/media", async importOriginal => ({ ...await importOriginal<object>(), usePhoneLayout: () => layout.phone ? "portrait" : "desktop" }));

const NOW = Date.parse("2026-11-16T10:00:00Z");
const luna = { userId: "luna", displayName: "루나", tag: "2620", friend: false, deleted: false };
const summary = (over: Partial<ConversationSummary> = {}): ConversationSummary => ({
  id: "c1", counterpart: luna, lastMessage: { kind: "TEXT", id: "m2", senderIsMe: false, preview: "곡 제목 알 수 있을까요?", createdAt: "2026-11-16T09:50:00Z" }, unreadCount: 1, canSend: true, refusal: null, ...over,
});
const item = (id: string, senderId: string, body = id, createdAt = "2026-11-16T09:40:00Z"): MessageItem => ({ kind: "TEXT", gatheringId: null, id, conversationId: "c1", senderId, body, createdAt });

function setup({ thread, list = [summary()], visible = true }: { thread?: Partial<ConversationThread>; list?: ConversationSummary[]; visible?: boolean } = {}) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: Infinity } } });
  client.setQueryData(friendsQueryKey, { friends: [], received: [], sent: [], acceptsRequests: true });
  client.setQueryData(blocksQueryKey, []);
  vi.spyOn(messageApi, "list").mockResolvedValue({ items: list, unreadConversations: list.filter(c => c.unreadCount > 0).length, nextBefore: null });
  vi.spyOn(messageApi, "thread").mockResolvedValue({ conversation: summary(), items: [item("m2", "luna", "아까 홀에서 튼\n곡 제목 알 수 있을까요? https://example.com/" + "x".repeat(80), "2026-11-16T09:50:00Z"), item("m1", "me", "안녕")], counterpartReadUpTo: null, nextBefore: null, ...thread });
  const read = vi.spyOn(messageApi, "read").mockImplementation(async (id, upTo) => ({ unreadConversations: 0, conversation: summary({ id, unreadCount: 0, lastMessage: { kind: "TEXT", id: upTo, senderIsMe: false, preview: "x", createdAt: "2026-11-16T09:50:00Z" } }) }));
  let state: DocumentVisibilityState = visible ? "visible" : "hidden";
  vi.spyOn(document, "visibilityState", "get").mockImplementation(() => state);
  const world = createWorld({ now: () => NOW });
  world.connected(() => {});
  world.receive(m.snapshot({ seq: 1, selfUserId: "me", presences: [{ userId: "me" }, { userId: "luna", displayName: "루나", tag: "2620" }] }));
  render(<QueryClientProvider client={client}><WorldProvider world={world}><MessagesHudButton /><MessagesWindow /></WorldProvider></QueryClientProvider>);
  return { client, read, show: () => { state = "visible"; act(() => { document.dispatchEvent(new Event("visibilitychange")); }); } };
}

beforeEach(() => { activeWindowStore.setState({ active: null }); });
afterEach(() => { cleanup(); vi.restoreAllMocks(); layout.phone = false; });

describe("M19 R18 reconnect with the 쪽지함 open", () => {
  it("I2: a socket reconnect refetches in place: the composer keeps its draft and focus", async () => {
    const { client } = setup({ list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }) } });
    let status!: (next: "open") => void;
    const off = bindMessagesSession(client, { onMessage: () => () => {}, onStatus: fn => { status = fn; return () => {}; } });
    act(() => openMessages({ conversationId: "c1" }));
    const field = await screen.findByRole("textbox", { name: "쪽지 쓰기 (500자까지)" });
    fireEvent.change(field, { target: { value: "길게 쓰던 쪽지" } });
    field.focus();
    // Hold the refetch open: the user keeps typing while page one is on its way.
    let release!: () => void;
    const held = new Promise<void>(resolve => { release = resolve; });
    const original = vi.mocked(messageApi.thread).getMockImplementation()!;
    vi.mocked(messageApi.thread).mockImplementation(async (...args) => { await held; return original(...args); });
    const originalList = vi.mocked(messageApi.list).getMockImplementation()!;
    vi.mocked(messageApi.list).mockImplementation(async (...args) => { await held; return originalList(...args); });
    const calls = vi.mocked(messageApi.thread).mock.calls.length;
    act(() => status("open"));
    await waitFor(() => expect(vi.mocked(messageApi.thread).mock.calls.length).toBeGreaterThan(calls));
    await act(async () => { await new Promise(resolve => setTimeout(resolve, 0)); });
    expect(screen.getByRole("textbox", { name: "쪽지 쓰기 (500자까지)" })).toBe(field);
    expect((field as HTMLTextAreaElement).value).toBe("길게 쓰던 쪽지");
    expect(document.activeElement).toBe(field);
    await act(async () => { release(); await held; });
    await waitFor(() => expect(vi.mocked(messageApi.list).mock.calls.length).toBeGreaterThan(1));
    expect(screen.getByRole("textbox", { name: "쪽지 쓰기 (500자까지)" })).toBe(field);
    expect((field as HTMLTextAreaElement).value).toBe("길게 쓰던 쪽지");
    off();
  });
});
