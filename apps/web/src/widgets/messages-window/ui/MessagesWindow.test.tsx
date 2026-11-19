// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { blocksQueryKey } from "@/entities/block";
import { friendsApi, friendsQueryKey } from "@/entities/friend";
import { applyMessagesChanged, messageApi, type ConversationSummary, type ConversationThread, type MessageItem } from "@/entities/message";
import { createWorld, WorldProvider } from "@/entities/world";
import { activeWindowStore, openMessages } from "@/features/game-shell";
import { closeReport, reportStore } from "@/features/report-user";
import { features } from "@/shared/config/features";
import { gatheringApi } from "@/entities/gathering";
import { ApiError } from "@/shared/api/http";
import { worldMessages as m } from "@/shared/api/mocks";
import { moderationApi } from "@/shared/api/moderation";
import { MessagesHudButton } from "./MessagesHudButton";
import { MessagesWindow } from "./MessagesWindow";

const layout = vi.hoisted(() => ({ phone: false }));
vi.mock("@/shared/lib/media", async importOriginal => ({ ...await importOriginal<object>(), usePhoneLayout: () => layout.phone ? "portrait" : "desktop" }));

const NOW = Date.parse("2026-11-16T10:00:00Z");
const luna = { userId: "luna", displayName: "루나", tag: "2620", friend: false, deleted: false };
const reachableLuna = { ...luna, canSend: true, refusal: null };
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

  it("R34: shows 읽음 once, under the newest of my messages the counterpart has read, and moves it on a read push", async () => {
    const { client } = setup({ list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }), items: [item("m2", "luna", "곡 제목?", "2026-11-16T09:50:00Z"), item("m1", "me", "안녕"), item("m0", "me", "저기요", "2026-11-16T09:30:00Z")] } });
    act(() => openMessages({ conversationId: "c1" }));
    const thread = await screen.findByRole("region", { name: "루나" });
    await within(thread).findByText("안녕");
    expect(within(thread).queryByText(/읽음/)).toBeNull();
    act(() => applyMessagesChanged(client, { conversation: summary({ unreadCount: 0 }), added: [], counterpartReadUpTo: "m2", unreadConversations: 0 }));
    expect(await within(thread).findByText("오후 6:40 · 읽음")).toBeTruthy();
    expect(within(thread).getAllByText(/읽음/)).toHaveLength(1);
    expect(within(thread).getByText("오후 6:30")).toBeTruthy();
  });

  it("a message that arrives while the thread is open is read at once only while the document is visible", async () => {
    const { client, read, show } = setup({ visible: false, list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }) } });
    act(() => openMessages({ conversationId: "c1" }));
    const thread = await screen.findByRole("region", { name: "루나" });
    await within(thread).findByText("안녕");
    act(() => applyMessagesChanged(client, { conversation: summary({ unreadCount: 1, lastMessage: { kind: "TEXT", id: "m3", senderIsMe: false, preview: "지금 와", createdAt: "2026-11-16T09:59:00Z" } }), added: [item("m3", "luna", "지금 와", "2026-11-16T09:59:00Z")], unreadConversations: 1 }));
    expect(await within(thread).findByText("지금 와")).toBeTruthy();
    expect(read).not.toHaveBeenCalled();
    show();
    await waitFor(() => expect(read).toHaveBeenCalledWith("c1", "m3"));
  });

  it("never reads a conversation that is not shown", async () => {
    const { client, read } = setup({ list: [summary({ unreadCount: 0 })] });
    act(() => openMessages());
    await screen.findByRole("button", { name: /루나/ });
    act(() => applyMessagesChanged(client, { conversation: summary({ unreadCount: 1, lastMessage: { kind: "TEXT", id: "m3", senderIsMe: false, preview: "m3", createdAt: "2026-11-16T09:55:00Z" } }), added: [item("m3", "luna")], unreadConversations: 1 }));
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

  it("FWW m3: a send clears only the text it sent; what was typed while it was pending stays", async () => {
    setup({ list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }) } });
    let answer: () => void = () => {};
    vi.spyOn(messageApi, "send").mockImplementation(body => new Promise(resolve => { answer = () => resolve({ message: item("m9", "me", body.body, "2026-11-16T09:59:30Z"), conversation: summary({ unreadCount: 0 }) }); }));
    act(() => openMessages({ conversationId: "c1" }));
    const field = await screen.findByRole("textbox", { name: "쪽지 쓰기 (500자까지)" }) as HTMLTextAreaElement;
    fireEvent.change(field, { target: { value: "첫 줄" } });
    fireEvent.keyDown(field, { key: "Enter" });
    await waitFor(() => expect(messageApi.send).toHaveBeenCalledTimes(1));
    // A fast typer keeps going during the round trip.
    fireEvent.change(field, { target: { value: "첫 줄다음 줄" } });
    await act(async () => { answer(); });
    await screen.findByText("첫 줄", { selector: "p" });
    await waitFor(() => expect(field.value).toBe("다음 줄"));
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
  });

  it("R26: the bar's 신고 reports the newest received message", async () => {
    setup({ list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }), items: [item("m3", "me", "제 거예요", "2026-11-16T09:55:00Z"), item("m2", "luna", "최신 받은 쪽지", "2026-11-16T09:50:00Z"), item("m1", "luna", "예전 쪽지")] } });
    act(() => openMessages({ conversationId: "c1" }));
    const thread = await screen.findByRole("region", { name: "루나" });
    await within(thread).findByText("최신 받은 쪽지");
    fireEvent.click(within(thread).getByRole("button", { name: "신고" }));
    expect(reportStore.getState().target).toEqual({ kind: "MESSAGE", messageId: "m2", userId: "luna", name: "루나", body: "최신 받은 쪽지" });
    act(() => closeReport());
  });

  it("R26: with no received message the bar's 신고 is disabled", async () => {
    setup({ list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }), items: [item("m1", "me", "안녕")] } });
    act(() => openMessages({ conversationId: "c1" }));
    const thread = await screen.findByRole("region", { name: "루나" });
    await within(thread).findByText("안녕");
    expect((within(thread).getByRole("button", { name: "신고" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("FWW m5: received bubbles' ⋯ buttons have distinct accessible names", async () => {
    setup({ list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }), items: [item("m3", "luna", "둘째", "2026-11-16T09:50:00Z"), item("m2", "luna", "첫째", "2026-11-16T09:40:00Z")] } });
    act(() => openMessages({ conversationId: "c1" }));
    const thread = await screen.findByRole("region", { name: "루나" });
    await within(thread).findByText("둘째");
    expect(within(thread).getAllByRole("button", { name: /^쪽지 메뉴/ }).map(button => button.getAttribute("aria-label"))).toEqual(["쪽지 메뉴 · 오후 6:40", "쪽지 메뉴 · 오후 6:50"]);
  });

  it("FWW review M2: received bubbles in the same minute still get distinct ⋯ names", async () => {
    setup({ list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }), items: [item("m4", "luna", "넷째", "2026-11-16T09:50:40Z"), item("m3", "luna", "셋째", "2026-11-16T09:50:10Z"), item("m2", "me", "내 쪽지", "2026-11-16T09:50:05Z"), item("m1", "luna", "첫째", "2026-11-16T09:40:00Z")] } });
    act(() => openMessages({ conversationId: "c1" }));
    const thread = await screen.findByRole("region", { name: "루나" });
    await within(thread).findByText("넷째");
    expect(within(thread).getAllByRole("button", { name: /^쪽지 메뉴/ }).map(button => button.getAttribute("aria-label"))).toEqual(["쪽지 메뉴 · 오후 6:40", "쪽지 메뉴 · 오후 6:50", "쪽지 메뉴 · 오후 6:50 (2)"]);
  });

  it("R26/R36: a received bubble has a ⋯ 쪽지 메뉴 with 신고 (keyboard reachable); my bubbles have none", async () => {
    setup({ list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }), items: [item("m2", "luna", "받은 쪽지", "2026-11-16T09:50:00Z"), item("m1", "me", "보낸 쪽지")] } });
    act(() => openMessages({ conversationId: "c1" }));
    const thread = await screen.findByRole("region", { name: "루나" });
    await within(thread).findByText("받은 쪽지");
    const menus = within(thread).getAllByRole("button", { name: /^쪽지 메뉴/ });
    expect(menus).toHaveLength(1);
    // FWW m5: each received bubble's ⋯ names its message by time, so a screen reader can tell them apart.
    expect(menus[0]!.getAttribute("aria-label")).toBe("쪽지 메뉴 · 오후 6:50");
    expect(menus[0]!.closest("[data-message-id]")?.getAttribute("data-message-id")).toBe("m2");
    fireEvent.keyDown(menus[0]!, { key: "ArrowDown" });
    const menu = await within(thread).findByRole("menu", { name: "쪽지 메뉴" });
    const report = within(menu).getByRole("menuitem", { name: "신고" });
    await waitFor(() => expect(document.activeElement).toBe(report));
    fireEvent.click(report);
    expect(reportStore.getState().target).toEqual({ kind: "MESSAGE", messageId: "m2", userId: "luna", name: "루나", body: "받은 쪽지" });
    expect(within(thread).queryByRole("menu")).toBeNull();
    act(() => closeReport());
  });

  it("opens an empty thread for a person without a conversation; the first send creates it", async () => {
    setup({ list: [] });
    vi.spyOn(messageApi, "withUser").mockResolvedValue({ conversation: null, counterpart: reachableLuna });
    vi.spyOn(messageApi, "send").mockResolvedValue({ message: item("m1", "me", "처음 보내요"), conversation: summary({ unreadCount: 0, lastMessage: { kind: "TEXT", id: "m1", senderIsMe: true, preview: "처음 보내요", createdAt: "2026-11-16T09:40:00Z" } }) });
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

  it("R33: an empty thread opened on a person who does not take my messages shows why before typing", async () => {
    setup({ list: [] });
    vi.spyOn(messageApi, "withUser").mockResolvedValue({ conversation: null, counterpart: { ...luna, canSend: false, refusal: "MSG-005" } });
    act(() => openMessages({ userId: "luna" }));
    const thread = await screen.findByRole("region", { name: "루나" });
    expect((await within(thread).findByRole("alert")).textContent).toBe("친구에게서만 쪽지를 받는 사람이에요");
    expect((within(thread).getByRole("textbox", { name: "쪽지 쓰기 (500자까지)" }) as HTMLTextAreaElement).disabled).toBe(true);
  });

  it("R33: 새 쪽지 shows the refusal right after the lookup, before anything is sent", async () => {
    setup({ list: [] });
    vi.spyOn(messageApi, "recipient").mockResolvedValue({ counterpart: { ...luna, canSend: false, refusal: "MSG-004" } });
    const send = vi.spyOn(messageApi, "send");
    act(() => openMessages());
    fireEvent.click(await screen.findByRole("button", { name: "+ 새 쪽지" }));
    const compose = screen.getByRole("dialog", { name: "새 쪽지" });
    const recipient = within(compose).getByRole("textbox", { name: "받는 사람" });
    fireEvent.change(recipient, { target: { value: "루나#2620" } });
    fireEvent.keyDown(recipient, { key: "Enter" });
    expect((await within(compose).findByRole("alert")).textContent).toBe("쪽지를 받지 않는 사람이에요");
    expect((within(compose).getByRole("button", { name: "보내기" }) as HTMLButtonElement).disabled).toBe(true);
    expect(send).not.toHaveBeenCalled();
  });

  it("M2: 보내기 clicked while the handle field still has focus sends after one lookup", async () => {
    setup({ list: [] });
    const recipientLookup = vi.spyOn(messageApi, "recipient").mockResolvedValue({ counterpart: reachableLuna });
    const send = vi.spyOn(messageApi, "send").mockResolvedValue({ message: item("m1", "me", "안녕"), conversation: summary({ unreadCount: 0 }) });
    act(() => openMessages());
    fireEvent.click(await screen.findByRole("button", { name: "+ 새 쪽지" }));
    const compose = screen.getByRole("dialog", { name: "새 쪽지" });
    fireEvent.change(within(compose).getByRole("textbox", { name: "내용" }), { target: { value: "안녕" } });
    const recipient = within(compose).getByRole("textbox", { name: "받는 사람" });
    fireEvent.change(recipient, { target: { value: "루나#2620" } });
    // The click blurs the field first (its lookup starts), then lands on 보내기.
    fireEvent.blur(recipient);
    fireEvent.click(within(compose).getByRole("button", { name: "보내기" }));
    await waitFor(() => expect(send).toHaveBeenCalledTimes(1));
    expect(recipientLookup).toHaveBeenCalledTimes(1);
  });

  it("M5: a message that arrives while 새 쪽지 covers the thread is read only after the dialog closes", async () => {
    const { client, read } = setup({ list: [summary({ unreadCount: 0 })], thread: { conversation: summary({ unreadCount: 0 }) } });
    act(() => openMessages({ conversationId: "c1" }));
    await within(await screen.findByRole("region", { name: "루나" })).findByText("안녕");
    fireEvent.click(screen.getByRole("button", { name: "+ 새 쪽지" }));
    act(() => applyMessagesChanged(client, { conversation: summary({ unreadCount: 1, lastMessage: { kind: "TEXT", id: "m3", senderIsMe: false, preview: "지금 와", createdAt: "2026-11-16T09:59:00Z" } }), added: [item("m3", "luna", "지금 와", "2026-11-16T09:59:00Z")], unreadConversations: 1 }));
    await screen.findByText("지금 와", { selector: "p" });
    expect(read).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "취소" }));
    await waitFor(() => expect(read).toHaveBeenCalledWith("c1", "m3"));
  });

});

describe('event invitation fallback', () => {
  it.each(['제목', ''])('flag off keeps an invite as ordinary text (%s), without fetching its gathering', async body => {
    const old = features.studioEvents; Object.assign(features, { studioEvents: false });
    try {
      const detail = vi.spyOn(gatheringApi, 'detail');
      setup({ thread: { items: [{ ...item('m1', 'luna', body), kind: 'GATHERING_INVITE', gatheringId: 'g1' }] } });
      act(() => openMessages({ conversationId: 'c1' }));
      const text = await screen.findByText(body || '이벤트 초대', { selector: 'p' });
      expect(text.className).toContain('message-bubble-text'); expect(detail).not.toHaveBeenCalled();
    } finally { Object.assign(features, { studioEvents: old }); }
  });
});
