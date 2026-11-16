// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import { setupServer } from "msw/node";
import { http, HttpResponse } from "msw";
import { createWorld, WorldProvider } from "@/entities/world";
import { applyNotificationsChanged, notificationApi, notificationItems, notificationsQueryKey, type NotificationsData, type NotificationItem } from "@/entities/notification";
import { createNotificationMock, createFriendsMock, createStudioMock, worldMessages } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";
import { StudioNoticeCards } from "@/widgets/studio-notice";
import { NotificationInbox } from "@/widgets/notification-inbox";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterAll(() => server.close());
afterEach(() => { cleanup(); server.resetHandlers(); vi.restoreAllMocks(); });
const item = (id = "n1", kind: NotificationItem["kind"] = "FRIEND_REQUEST_RECEIVED"): NotificationItem => ({ id, kind, createdAt: "2026-11-12T00:00:00Z", read: false, actor: kind.startsWith("FRIEND_") ? { userId: "u1", displayName: "루나", tag: "1234" } : null, friendRequest: kind === "FRIEND_REQUEST_RECEIVED" ? { state: "PENDING" } : null, studio: kind.startsWith("STUDIO_") ? { name: "밤", floor: 2, slot: 3, reason: "첫 줄\n<script>둘째</script>" } : null, perform: null, message: null });
function mount(items: NotificationItem[], { cards = false, mine = false, pending = false, studioItems = [] }: { cards?: boolean; mine?: boolean; pending?: boolean; studioItems?: NotificationItem[] } = {}) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: Infinity }, mutations: { retry: false } } });
  const mock = createNotificationMock({ items: [...items, ...studioItems] });
  server.use(...mock.handlers, ...createFriendsMock().handlers, ...createStudioMock().handlers);
  if (!pending) client.setQueryData<NotificationsData>(notificationsQueryKey, { pages: [{ items, unreadCount: items.filter(i => !i.read).length, nextBefore: null }], pageParams: [null] });
  if (mine) client.setQueryData(["studio", "me"], { studio: { id: "my-room", name: "밤", floor: 2, slot: 3 }, application: null });
  const world = createWorld({ now: () => Date.parse("2026-11-12T01:00:00Z") });
  const visit = vi.fn(() => true);
  const visitFriend = vi.fn(() => true);
  Object.assign(world, { visitOwnStudio: visit, visitFriendStudio: visitFriend });
  const friends = vi.fn();
  render(<QueryClientProvider client={client}><WorldProvider world={world}><NotificationInbox onOpenFriends={friends} />{cards ? <StudioNoticeCards /> : null}</WorldProvider></QueryClientProvider>);
  return { client, mock, world, visit, visitFriend, friends };
}
const open = () => fireEvent.click(screen.getByRole("button", { name: /^알림 \d+개$/ }));
const performItem = (id: string, live: boolean, name: string | null = "새벽"): NotificationItem => ({ id, kind: "FRIEND_PERFORM_STARTED", createdAt: "2026-11-12T00:00:00Z", read: false, actor: { userId: "u-dawn", displayName: name, tag: name ? "0001" : null }, friendRequest: null, studio: null, perform: { studioId: "studio-1", floor: 3, slot: 2, live }, message: null });
describe("friend perform rows", () => {
  it("a live row names the place and visits the friend's studio, closing the inbox", async () => {
    const { visitFriend } = mount([performItem("live", true)]);
    open();
    const row = document.querySelector('[data-notification-id="live"]') as HTMLElement;
    expect(row.textContent).toContain("친구 새벽님이 작업실(3층 2번)에서 공연을 시작했어요");
    expect(row.querySelector("strong")?.textContent).toBe("새벽");
    fireEvent.click(within(row).getByRole("button", { name: "작업실로 가기 ›" }));
    expect(visitFriend).toHaveBeenCalledWith(expect.objectContaining({ userId: "u-dawn", owner: "새벽", floorNumber: 3 }));
    expect(screen.queryByRole("dialog")).toBeNull();
  });
  it("an ended row says so and has no action; a deleted friend has no action either", () => {
    mount([performItem("ended", false), performItem("gone", true, null)]);
    open();
    const ended = document.querySelector('[data-notification-id="ended"]') as HTMLElement;
    expect(ended.textContent).toContain("· 끝났어요");
    expect(within(ended).queryByRole("button")).toBeNull();
    const gone = document.querySelector('[data-notification-id="gone"]') as HTMLElement;
    expect(gone.textContent).toContain("탈퇴한 사용자");
    expect(within(gone).queryByRole("button")).toBeNull();
  });
});
describe("message rows before W2 (M22 R29)", () => {
  it("hides MESSAGE_RECEIVED rows and opening the inbox does not mark them read", async () => {
    const message: NotificationItem = { id: "m1", kind: "MESSAGE_RECEIVED", createdAt: "2026-11-12T00:30:00Z", read: false, actor: { userId: "u-luna", displayName: "루나", tag: "1234" }, friendRequest: null, studio: null, perform: null, message: { conversationId: "c1", count: 2, preview: "안녕" } };
    const { client } = mount([item("f1"), message]);
    open();
    await waitFor(() => expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey)).find(i => i.id === "f1")?.read).toBe(true));
    expect(document.querySelector('[data-notification-id="m1"]')).toBeNull();
    expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey)).find(i => i.id === "m1")?.read).toBe(false);
  });
});
describe("notification inbox", () => {
  it("marks just opening ids read; arrival stays unread until reopened", async () => {
    const { client } = mount([item()]);
    open();
    await waitFor(() => expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey))[0]?.read).toBe(true));
    act(() => applyNotificationsChanged(client, { upserted: [item("late")], unreadCount: 1 }));
    await screen.findByRole("button", { name: "알림 1개" });
    expect(document.querySelector('[data-notification-id="late"]')?.getAttribute("data-unread")).toBe("true");
    await new Promise(resolve => setTimeout(resolve, 20));
    expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey)).find(i => i.id === "late")?.read).toBe(false);
    fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.queryByRole("dialog")).toBeNull();
  });
  it.each([true, false])("optimistic friend decision %s then server wins", async accept => {
    const { client } = mount([item()]);
    server.use(http.post(`*/api/friends/requests/u1/${accept ? "accept" : "decline"}`, () => new HttpResponse(null, { status: 204 })));
    open();
    fireEvent.click(screen.getByRole("button", { name: accept ? "수락" : "거절" }));
    expect(await screen.findByText(accept ? "친구가 됐어요" : "거절했어요")).toBeTruthy();
    // A pending mark-read reply replaces DTO objects but must not resurrect request buttons.
    act(() => client.setQueryData<NotificationsData>(notificationsQueryKey, previous => previous ? { ...previous, pages: previous.pages.map(page => ({ ...page, items: page.items.map(i => ({ ...i, read: true })) })) } : previous));
    await waitFor(() => expect(screen.queryByRole("button", { name: "수락" })).toBeNull());
    await act(async () => { applyNotificationsChanged(client, { upserted: [{ ...item(), read: true, friendRequest: { state: "PENDING" } }], unreadCount: 0 }); await new Promise(resolve => setTimeout(resolve, 10)); });
    await waitFor(() => expect(screen.queryByRole("button", { name: "수락" })).toBeNull());
    act(() => applyNotificationsChanged(client, { upserted: [{ ...item(), friendRequest: { state: "CANCELLED" } }], unreadCount: 0 }));
    expect(await screen.findByText("취소된 요청이에요")).toBeTruthy();
    expect(screen.queryByRole("button", { name: "수락" })).toBeNull();
  });
  it.each(["ACCEPTED", "DECLINED", "CANCELLED"] as const)("server %s has no stale actions", async state => {
    mount([{ ...item(), friendRequest: { state } }]); open();
    expect(await screen.findByText(t(`notification.state.${state}`))).toBeTruthy();
    expect(screen.queryByRole("button", { name: "수락" })).toBeNull();
  });
  it("deleted actor has no actions; accepted actor opens friends", async () => {
    const { friends } = mount([{ ...item(), actor: { userId: "gone", displayName: null, tag: null } }, item("accepted", "FRIEND_REQUEST_ACCEPTED")]);
    open();
    expect(await screen.findByText(/탈퇴한 사용자/)).toBeTruthy();
    expect(screen.queryByRole("button", { name: "수락" })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: /루나님이 친구 요청을 수락/ }));
    expect(friends).toHaveBeenCalledOnce();
    expect(screen.queryByRole("dialog")).toBeNull();
  });
  it.each(["STUDIO_REJECTED", "STUDIO_REVOKED"] as const)("%s expands plain multiline reason", async kind => {
    mount([item("n1", kind)]); open();
    fireEvent.click(screen.getByRole("button", { name: "이유 보기" }));
    expect(screen.getByText(/<script>둘째<\/script>/).textContent).toBe("첫 줄\n<script>둘째</script>");
    expect(document.querySelector("script")).toBeNull();
  });
  it("approval navigation closes the inbox and cards read through the same cache", async () => {
    const { visit, client } = mount([item("n1", "STUDIO_APPROVED")], { cards: true, mine: true });
    fireEvent.click(await screen.findByRole("button", { name: "작업실로 이동하기" }));
    expect(visit).toHaveBeenCalledOnce();
    await waitFor(() => expect(screen.queryByRole("region", { name: t("studio.notice.region") })).toBeNull());
    act(() => applyNotificationsChanged(client, { upserted: [item("new", "STUDIO_APPROVED")], unreadCount: 1 }));
    await screen.findByRole("region", { name: t("studio.notice.region") });
    open();
    await waitFor(() => expect(screen.queryByRole("region", { name: t("studio.notice.region") })).toBeNull());
    fireEvent.click(within(screen.getByRole("dialog")).getAllByRole("button", { name: "작업실로 이동하기" })[0]!);
    expect(screen.queryByRole("dialog")).toBeNull();
  });
  it("no allocation hides approved action and shows an empty inbox", async () => {
    mount([item("n1", "STUDIO_APPROVED")]); open();
    await screen.findByRole("dialog");
    expect(screen.queryByRole("button", { name: "작업실로 이동하기" })).toBeNull();
  });
  it("empty inbox", () => { mount([]); open(); expect(screen.getByText("새 알림이 없어요.")).toBeTruthy(); });
  it("later pages are marked read but new pushes on the first page are not", async () => {
    const { client } = mount([item()]);
    server.use(http.get("*/api/me/notifications", ({ request }) => {
      const before = new URL(request.url).searchParams.get("before");
      return HttpResponse.json({ items: before ? [item("older")] : [item()], unreadCount: 2, nextBefore: before ? null : "n1" });
    }));
    await act(async () => { await client.refetchQueries({ queryKey: notificationsQueryKey }); });
    const reads: string[][] = [];
    server.use(http.post("*/api/me/notifications/read", async ({ request }) => { const body = await request.json() as { ids: string[] }; reads.push(body.ids); return HttpResponse.json({ unreadCount: 1 }); }));
    open();
    await waitFor(() => expect(reads.flat()).toContain("n1"));
    act(() => applyNotificationsChanged(client, { upserted: [item("arrival")], unreadCount: 2 }));
    const scroll = screen.getByRole("dialog").querySelector(".overflow-y-auto")!;
    fireEvent.scroll(scroll);
    await waitFor(() => expect(reads.flat()).toContain("older"));
    expect(reads.flat()).not.toContain("arrival");
  });
  it("stale social failure refetches notifications and displays the final cancelled state", async () => {
    const { mock } = mount([item()]);
    server.use(http.post("*/api/friends/requests/u1/accept", () => { mock.upsert({ ...item(), friendRequest: { state: "CANCELLED" } }); return HttpResponse.json({ code: "SOC-009" }, { status: 404 }); }));
    open(); fireEvent.click(screen.getByRole("button", { name: "수락" }));
    expect(await screen.findByText("취소된 요청이에요")).toBeTruthy();
    expect(screen.queryByRole("button", { name: "수락" })).toBeNull();
  });
  it("approval actions disappear inside the viewer's own allocated room", async () => {
    const { world } = mount([item("n1", "STUDIO_APPROVED")], { cards: true, mine: true });
    act(() => world.receive(worldMessages.studioEntered({ seq: 1, selfUserId: "me", presences: [], studio: { studioId: "my-room", name: "밤" } })));
    open();
    await screen.findByRole("dialog");
    expect(screen.queryByRole("button", { name: "작업실로 이동하기" })).toBeNull();
  });

  it("a read upsert from another tab dismisses its studio card while preserving other unread items", async () => {
    const studio = item("studio", "STUDIO_APPROVED");
    const { client } = mount([studio, item("friend")], { cards: true });
    await screen.findByRole("region", { name: t("studio.notice.region") });
    act(() => applyNotificationsChanged(client, { upserted: [{ ...studio, read: true }], unreadCount: 1 }));
    await waitFor(() => expect(screen.queryByRole("region", { name: t("studio.notice.region") })).toBeNull());
    expect(screen.getByRole("button", { name: "알림 1개" })).toBeTruthy();
    expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey)).find(i => i.id === "friend")?.read).toBe(false);
  });

  it("I1 discovers oldest unread studio cards outside the newest inbox page", async () => {
    const oldest = { ...item("oldest", "STUDIO_APPROVED"), createdAt: "2026-11-10T00:00:00Z" };
    const { client } = mount(Array.from({ length: 20 }, (_, n) => item(`friend-${n}`)), { cards: true, studioItems: [oldest, item("newer", "STUDIO_REVOKED")] });
    expect(await screen.findByRole("region", { name: t("studio.notice.region") })).toBeTruthy();
    expect(screen.getByText(t("studio.notice.approved.title"))).toBeTruthy();
    expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey))).toHaveLength(20);
  });
  it("I2 travel reads an approval that arrived after opening", async () => {
    const { client, visit } = mount([], { mine: true }); open();
    act(() => applyNotificationsChanged(client, { upserted: [item("late-approval", "STUDIO_APPROVED")], unreadCount: 1 }));
    fireEvent.click(await screen.findByRole("button", { name: "작업실로 이동하기" }));
    expect(visit).toHaveBeenCalledOnce();
    await waitFor(() => expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey)).find(i => i.id === "late-approval")?.read).toBe(true));
  });
  it("I3 immediate cache reads preserve this opening's emphasis until reopening", async () => {
    const { client } = mount([item()]); open();
    await waitFor(() => expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey))[0]?.read).toBe(true));
    expect(document.querySelector('[data-notification-id="n1"]')?.getAttribute("data-unread")).toBe("true");
    await act(async () => { applyNotificationsChanged(client, { upserted: [item("arrived")], unreadCount: 1 }); await new Promise(resolve => setTimeout(resolve, 10)); });
    await act(async () => { applyNotificationsChanged(client, { upserted: [{ ...item("arrived"), read: true }], unreadCount: 0 }); await new Promise(resolve => setTimeout(resolve, 10)); });
    expect(document.querySelector('[data-notification-id="arrived"]')?.getAttribute("data-unread")).toBe("true");
    fireEvent.keyDown(document, { key: "Escape" }); open();
    expect(document.querySelector('[data-notification-id="n1"]')?.hasAttribute("data-unread")).toBe(false);
  });
  it("I5 an arrival while initial GET is pending is not auto-read when GET resolves", async () => {
    let release!: () => void;
    const held = new Promise<void>(resolve => { release = resolve; });
    const reads = vi.spyOn(notificationApi, "read");
    vi.spyOn(notificationApi, "list").mockImplementation(async () => { await held; return { items: [item("arrival")], unreadCount: 1, nextBefore: null }; });
    const { client } = mount([], { pending: true });
    open();
    await act(async () => { applyNotificationsChanged(client, { upserted: [item("arrival")], unreadCount: 1 }); await new Promise(resolve => setTimeout(resolve, 10)); });
    release(); await act(async () => { await new Promise(resolve => setTimeout(resolve, 20)); });
    expect(reads).not.toHaveBeenCalled();
    expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey)).find(i => i.id === "arrival")?.read).toBe(false);
  });

  it("I5 reconnect resets keep arrivals excluded while reading genuinely fetched history", async () => {
    const { client } = mount([item()]); open();
    await waitFor(() => expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey))[0]?.read).toBe(true));
    act(() => applyNotificationsChanged(client, { upserted: [item("arrival")], unreadCount: 1 }));
    const reads = vi.spyOn(notificationApi, "read");
    vi.spyOn(notificationApi, "list").mockResolvedValue({ items: [item("arrival"), item("fetched-history")], unreadCount: 2, nextBefore: null });
    await act(async () => { await client.resetQueries({ queryKey: notificationsQueryKey, exact: true }); });
    await waitFor(() => expect(reads.mock.calls.flatMap(call => call[0])).toContain("fetched-history"));
    expect(reads.mock.calls.flatMap(call => call[0])).not.toContain("arrival");
    expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey)).find(i => i.id === "arrival")?.read).toBe(false);
  });

});
