// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { blocksQueryKey } from "@/entities/block";
import { friendsApi, friendsQueryKey } from "@/entities/friend";
import { applyMessagesChanged, messageApi, type ConversationSummary, type ConversationThread, type MessageItem } from "@/entities/message";
import { createWorld, WorldProvider } from "@/entities/world";
import { activeWindowStore, openMessages } from "@/features/game-shell";
import { ApiError } from "@/shared/api/http";
import { worldMessages as m } from "@/shared/api/mocks";
import { moderationApi } from "@/shared/api/moderation";
import { MessagesHudButton } from "./MessagesHudButton";
import { MessagesWindow } from "./MessagesWindow";

const layout = vi.hoisted(() => ({ phone: false }));
vi.mock("@/shared/lib/media", async importOriginal => ({ ...await importOriginal<object>(), usePhoneLayout: () => layout.phone ? "portrait" : "desktop" }));

const NOW = Date.parse("2026-11-16T10:00:00Z");
const luna = { userId: "luna", displayName: "루나", tag: "2620", friend: false, deleted: false };
const summary = (over: Partial<ConversationSummary> = {}): ConversationSummary => ({
  id: "c1", counterpart: luna, lastMessage: { id: "m2", senderIsMe: false, preview: "곡 제목 알 수 있을까요?", createdAt: "2026-11-16T09:50:00Z" }, unreadCount: 1, canSend: true, refusal: null, ...over,
});
const item = (id: string, senderId: string, body = id, createdAt = "2026-11-16T09:40:00Z"): MessageItem => ({ id, conversationId: "c1", senderId, body, createdAt });

function setup({ thread, list = [summary()], visible = true }: { thread?: Partial<ConversationThread>; list?: ConversationSummary[]; visible?: boolean } = {}) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: Infinity } } });
  client.setQueryData(friendsQueryKey, { friends: [], received: [], sent: [], acceptsRequests: true });
  client.setQueryData(blocksQueryKey, []);
  vi.spyOn(messageApi, "list").mockResolvedValue({ items: list, unreadConversations: list.filter(c => c.unreadCount > 0).length, nextBefore: null });
  vi.spyOn(messageApi, "thread").mockResolvedValue({ conversation: summary(), items: [item("m2", "luna", "아까 홀에서 튼\n곡 제목 알 수 있을까요? https://example.com/" + "x".repeat(80), "2026-11-16T09:50:00Z"), item("m1", "me", "안녕")], counterpartReadUpTo: null, nextBefore: null, ...thread });
  const read = vi.spyOn(messageApi, "read").mockImplementation(async (id, upTo) => ({ unreadConversations: 0, conversation: summary({ id, unreadCount: 0, lastMessage: { id: upTo, senderIsMe: false, preview: "x", createdAt: "2026-11-16T09:50:00Z" } }) }));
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

describe("쪽지함 window (⑤)", () => {
  it("opens from ✉ with the badge, lists, shows the thread and reads it (R24)", async () => {
    const { read } = setup();
    const button = await screen.findByRole("button", { name: "쪽지함 · 안 읽은 대화 1개" });
    expect(button.textContent).toBe("1");
    fireEvent.click(button);
    const dialog = screen.getByRole("dialog", { name: "쪽지함" });
    expect(within(dialog).getByText("90일 지나면 지워져요")).toBeTruthy();
    expect(within(dialog).getByRole("button", { name: "+ 새 쪽지" })).toBeTruthy();
    const row = await within(dialog).findByRole("button", { name: /루나/ });
    expect(within(row).getByText("친구 아님")).toBeTruthy();
    expect(within(row).getByText("10분 전")).toBeTruthy();
    expect(read).not.toHaveBeenCalled();
    fireEvent.click(row);
    const thread = await within(dialog).findByRole("region", { name: "루나" });
    expect(within(thread).getByText("1F 홀 · 온라인")).toBeTruthy();
    expect(within(thread).getByText("친구가 아닌 사람이에요.")).toBeTruthy();
    const bubble = await within(thread).findByText(/아까 홀에서 튼/);
    // R14: plain text, line breaks kept, no links.
    expect(bubble.className).toContain("message-bubble-text");
    expect(bubble.textContent).toContain("\n");
    expect(within(thread).queryByRole("link")).toBeNull();
    await waitFor(() => expect(read).toHaveBeenCalledWith("c1", "m2"));
    await waitFor(() => expect(screen.getByRole("button", { name: "쪽지함 · 안 읽은 대화 0개" })).toBeTruthy());
  });

  it("shows 읽음 under my messages up to the counterpart's cursor, and moves it on a read push", async () => {
    const { client } = setup({ list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }) } });
    act(() => openMessages({ conversationId: "c1" }));
    const thread = await screen.findByRole("region", { name: "루나" });
    await within(thread).findByText("안녕");
    expect(within(thread).queryByText(/읽음/)).toBeNull();
    act(() => applyMessagesChanged(client, { conversation: summary({ unreadCount: 0 }), added: [], counterpartReadUpTo: "m2", unreadConversations: 0 }));
    expect(await within(thread).findByText("오후 6:40 · 읽음")).toBeTruthy();
  });

  it("a message that arrives while the thread is open is read at once only while the document is visible", async () => {
    const { client, read, show } = setup({ visible: false, list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }) } });
    act(() => openMessages({ conversationId: "c1" }));
    const thread = await screen.findByRole("region", { name: "루나" });
    await within(thread).findByText("안녕");
    act(() => applyMessagesChanged(client, { conversation: summary({ unreadCount: 1, lastMessage: { id: "m3", senderIsMe: false, preview: "지금 와", createdAt: "2026-11-16T09:59:00Z" } }), added: [item("m3", "luna", "지금 와", "2026-11-16T09:59:00Z")], unreadConversations: 1 }));
    expect(await within(thread).findByText("지금 와")).toBeTruthy();
    expect(read).not.toHaveBeenCalled();
    show();
    await waitFor(() => expect(read).toHaveBeenCalledWith("c1", "m3"));
  });

  it("never reads a conversation that is not shown", async () => {
    const { client, read } = setup({ list: [summary({ unreadCount: 0 })] });
    act(() => openMessages());
    await screen.findByRole("button", { name: /루나/ });
    act(() => applyMessagesChanged(client, { conversation: summary({ unreadCount: 1 }), added: [item("m3", "luna")], unreadConversations: 1 }));
    expect(await screen.findByRole("button", { name: "쪽지함 · 안 읽은 대화 1개", hidden: true })).toBeTruthy();
    expect(read).not.toHaveBeenCalled();
  });

  it("sends with Enter, keeps Shift+Enter as a newline and reuses the clientId on a retry", async () => {
    setup({ list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }) } });
    const send = vi.spyOn(messageApi, "send").mockRejectedValueOnce(new TypeError("offline")).mockImplementation(async body => ({ message: item("m9", "me", body.body, "2026-11-16T09:59:30Z"), conversation: summary({ unreadCount: 0 }) }));
    act(() => openMessages({ conversationId: "c1" }));
    const field = await screen.findByRole("textbox", { name: "쪽지 쓰기 (500자까지)" });
    fireEvent.change(field, { target: { value: "줄1" } });
    expect(screen.getByText("2 / 500")).toBeTruthy();
    fireEvent.keyDown(field, { key: "Enter", shiftKey: true });
    expect(send).not.toHaveBeenCalled();
    fireEvent.keyDown(field, { key: "Enter", isComposing: true });
    fireEvent.keyDown(field, { key: "Enter", keyCode: 229 });
    expect(send).not.toHaveBeenCalled();
    fireEvent.keyDown(field, { key: "Enter" });
    expect(await screen.findByRole("alert")).toBeTruthy();
    expect(screen.getByRole("alert").textContent).toBe("쪽지를 보내지 못했어요. 다시 시도해 주세요");
    fireEvent.keyDown(field, { key: "Enter" });
    await screen.findByText("줄1", { selector: "p" });
    expect(send).toHaveBeenCalledTimes(2);
    expect(send.mock.calls[0]![0].clientId).toBe(send.mock.calls[1]![0].clientId);
    expect(send.mock.calls[0]![0]).toMatchObject({ recipientId: "luna", body: "줄1" });
    expect((field as HTMLTextAreaElement).value).toBe("");
  });

  it("shows a standing refusal before typing and a refused send's copy (R24)", async () => {
    setup({ list: [summary({ unreadCount: 0, canSend: false, refusal: "MSG-004" })], thread: { conversation: summary({ unreadCount: 0, canSend: false, refusal: "MSG-004" }) } });
    act(() => openMessages({ conversationId: "c1" }));
    expect((await screen.findByRole("alert")).textContent).toBe("쪽지를 받지 않는 사람이에요");
    expect((screen.getByRole("textbox", { name: "쪽지 쓰기 (500자까지)" }) as HTMLTextAreaElement).disabled).toBe(true);
  });

  it("a refused send shows that code's copy", async () => {
    setup({ list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }) } });
    vi.spyOn(messageApi, "send").mockRejectedValue(new ApiError(429, "MSG-007"));
    act(() => openMessages({ conversationId: "c1" }));
    const field = await screen.findByRole("textbox", { name: "쪽지 쓰기 (500자까지)" });
    fireEvent.change(field, { target: { value: "안녕" } });
    fireEvent.click(screen.getByRole("button", { name: "보내기" }));
    expect((await screen.findByRole("alert")).textContent).toBe("오늘은 친구가 아닌 사람에게 더 보낼 수 없어요. 내일 다시 보내 주세요");
  });

  it("a deleted counterpart leaves a tombstone without a composer (R13)", async () => {
    const tombstone = summary({ counterpart: { userId: "gone", displayName: null, tag: null, friend: false, deleted: true }, lastMessage: null, unreadCount: 0, canSend: false, refusal: "MSG-002" });
    setup({ list: [tombstone], thread: { conversation: tombstone, items: [] } });
    act(() => openMessages({ conversationId: "c1" }));
    const thread = await screen.findByRole("region", { name: "탈퇴한 사용자" });
    expect(within(thread).getByText("탈퇴한 사용자와 나눈 쪽지는 지워졌어요.")).toBeTruthy();
    expect(within(thread).queryByRole("textbox")).toBeNull();
    expect(within(thread).queryByText("친구가 아닌 사람이에요.")).toBeNull();
  });

  it("the non-friend bar sends a friend request and blocks through the existing flows", async () => {
    setup({ list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }) } });
    const request = vi.spyOn(friendsApi, "request").mockResolvedValue({ status: "SENT" } as never);
    const block = vi.spyOn(moderationApi, "block").mockResolvedValue(undefined);
    vi.spyOn(friendsApi, "list").mockResolvedValue({ friends: [], received: [], sent: [], acceptsRequests: true });
    act(() => openMessages({ conversationId: "c1" }));
    const thread = await screen.findByRole("region", { name: "루나" });
    fireEvent.click(within(thread).getByRole("button", { name: "친구 신청" }));
    await waitFor(() => expect(request.mock.calls[0]?.[0]).toEqual({ userId: "luna" }));
    fireEvent.click(within(thread).getByRole("button", { name: "차단" }));
    await waitFor(() => expect(block).toHaveBeenCalledWith("luna"));
    expect(within(thread).queryByRole("button", { name: "신고" })).toBeNull();
  });

  it("opens an empty thread for a person without a conversation; the first send creates it", async () => {
    setup({ list: [] });
    vi.spyOn(messageApi, "withUser").mockResolvedValue({ conversation: null, counterpart: luna });
    vi.spyOn(messageApi, "send").mockResolvedValue({ message: item("m1", "me", "처음 보내요"), conversation: summary({ unreadCount: 0, lastMessage: { id: "m1", senderIsMe: true, preview: "처음 보내요", createdAt: "2026-11-16T09:40:00Z" } }) });
    vi.mocked(messageApi.thread).mockResolvedValue({ conversation: summary({ unreadCount: 0 }), items: [item("m1", "me", "처음 보내요")], counterpartReadUpTo: null, nextBefore: null });
    act(() => openMessages({ userId: "luna" }));
    const field = await screen.findByRole("textbox", { name: "쪽지 쓰기 (500자까지)" });
    expect(screen.getByRole("region", { name: "루나" })).toBeTruthy();
    fireEvent.change(field, { target: { value: "처음 보내요" } });
    fireEvent.keyDown(field, { key: "Enter" });
    await screen.findByText("처음 보내요", { selector: "p" });
    await waitFor(() => expect(screen.getByRole("button", { name: /루나/, current: true })).toBeTruthy());
  });

  it("phone: list sheet → thread with ‹ back and ✕", async () => {
    layout.phone = true;
    setup({ list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }) } });
    act(() => openMessages());
    fireEvent.click(await screen.findByRole("button", { name: /루나/ }));
    await screen.findByRole("region", { name: "루나" });
    expect(screen.queryByRole("button", { name: /루나/ })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "뒤로" }));
    expect(await screen.findByRole("button", { name: /루나/ })).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "닫기" }));
    expect(screen.queryByRole("dialog")).toBeNull();
  });
});
