// @vitest-environment jsdom
import { QueryClient, QueryClientProvider, InfiniteQueryObserver } from "@tanstack/react-query";
import { act, cleanup, renderHook } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { applyNotificationsChanged, notificationApi, notificationItems, notificationsQueryKey, notificationsQueryOptions, unreadStudioNotificationsQueryKey, unreadStudioNotificationsQueryOptions, useReadNotifications, type NotificationItem, type NotificationPage, type NotificationsData } from "./index";
const item = (id: string): NotificationItem => ({ id, createdAt: new Date().toISOString(), read: false, kind: "STUDIO_APPROVED", actor: null, studio: null, friendRequest: null, perform: null, message: null });
const page = (items: NotificationItem[], unreadCount = items.filter(i => !i.read).length, nextBefore: string | null = null): NotificationPage => ({ items, unreadCount, nextBefore });
function deferred<T>() { let resolve!: (value: T) => void; const promise = new Promise<T>(done => { resolve = done; }); return { promise, resolve }; }
afterEach(() => { cleanup(); vi.restoreAllMocks(); });
it.each(["creation", "closure", "read"])("inbox held snapshot cannot undo a newer %s push", async change => {
  const client = new QueryClient(); const held = deferred<NotificationPage>();
  vi.spyOn(notificationApi, "list").mockReturnValue(held.promise);
  const original = { ...item("a"), kind: "FRIEND_REQUEST_RECEIVED" as const, friendRequest: { state: "PENDING" as const } };
  const newer = change === "closure" ? { ...original, friendRequest: { state: "CANCELLED" as const } } : change === "read" ? { ...original, read: true } : item("new");
  const fetch = client.fetchInfiniteQuery(notificationsQueryOptions());
  applyNotificationsChanged(client, { upserted: [newer], unreadCount: change === "read" ? 0 : 1 });
  held.resolve(page(change === "creation" ? [] : [original])); await fetch;
  expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey))).toEqual([newer]);
  expect(client.getQueryData<NotificationsData>(notificationsQueryKey)?.pages[0]?.unreadCount).toBe(change === "read" ? 0 : 1);
});
it("a cross-tab read cannot resurrect a studio card from a held GET", async () => {
  const client = new QueryClient(); const held = deferred<NotificationPage>();
  vi.spyOn(notificationApi, "unreadStudio").mockReturnValue(held.promise);
  const fetch = client.fetchQuery(unreadStudioNotificationsQueryOptions());
  applyNotificationsChanged(client, { upserted: [{ ...item("a"), read: true }], unreadCount: 0 });
  held.resolve(page([item("a")])); await fetch;
  expect(client.getQueryData<NotificationPage>(unreadStudioNotificationsQueryKey)).toMatchObject({ items: [], unreadCount: 0 });
});
it("pagination retains both historical results and pushes across the entire fetch", async () => {
  const client = new QueryClient(); const held = deferred<NotificationPage>();
  vi.spyOn(notificationApi, "list").mockResolvedValueOnce(page([item("first")], 1, "older")).mockReturnValueOnce(held.promise);
  await client.fetchInfiniteQuery(notificationsQueryOptions());
  const observer = new InfiniteQueryObserver(client, { ...notificationsQueryOptions(), staleTime: Infinity });
  const off = observer.subscribe(() => {});
  const fetch = observer.fetchNextPage();
  applyNotificationsChanged(client, { upserted: [{ ...item("first"), read: true }, item("new")], unreadCount: 2 });
  held.resolve(page([item("old")], 2)); await fetch;
  const data = client.getQueryData<NotificationsData>(notificationsQueryKey)!;
  expect(notificationItems(data).map(i => i.id).sort()).toEqual(["first", "new", "old"]);
  expect(notificationItems(data).find(i => i.id === "first")?.read).toBe(true);
  expect(data.pageParams).toEqual([null, "older"]); off();
});
function mutation() {
  const client = new QueryClient();
  applyNotificationsChanged(client, { upserted: [item("a"), item("b")], unreadCount: 2 });
  const hook = renderHook(() => useReadNotifications(), { wrapper: ({ children }) => <QueryClientProvider client={client}>{children}</QueryClientProvider> });
  return { client, hook };
}
it("read patches survive but a delayed read response cannot replace a newer push count", async () => {
  const held = deferred<{ unreadCount: number }>(); vi.spyOn(notificationApi, "read").mockReturnValue(held.promise);
  const { client, hook } = mutation(); let read!: Promise<unknown>;
  await act(async () => { read = hook.result.current.mutateAsync(["a"]); });
  act(() => applyNotificationsChanged(client, { upserted: [item("new")], unreadCount: 1 }));
  await act(async () => { held.resolve({ unreadCount: 0 }); await read; });
  expect(client.getQueryData<NotificationsData>(notificationsQueryKey)?.pages[0]?.unreadCount).toBe(1);
  expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey)).find(i => i.id === "a")?.read).toBe(true);
  expect(client.getQueryData<NotificationPage>(unreadStudioNotificationsQueryKey)?.unreadCount).toBe(1);
});
it.each([true, false])("overlapping reads order counts by start, reverse completion=%s", async reverse => {
  const first = deferred<{ unreadCount: number }>(); const second = deferred<{ unreadCount: number }>();
  vi.spyOn(notificationApi, "read").mockReturnValueOnce(first.promise).mockReturnValueOnce(second.promise);
  const { client, hook } = mutation(); let a!: Promise<unknown>; let b!: Promise<unknown>;
  await act(async () => { a = hook.result.current.mutateAsync(["a"]); });
  await act(async () => { b = hook.result.current.mutateAsync(["b"]); });
  if (reverse) { await act(async () => { second.resolve({ unreadCount: 0 }); await b; }); await act(async () => { first.resolve({ unreadCount: 1 }); await a; }); }
  else { await act(async () => { first.resolve({ unreadCount: 1 }); await a; }); await act(async () => { second.resolve({ unreadCount: 0 }); await b; }); }
  expect(client.getQueryData<NotificationsData>(notificationsQueryKey)?.pages[0]?.unreadCount).toBe(0);
  expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey)).every(i => i.read)).toBe(true);
});
it("a push during the last page of a refetch also repairs its already fetched first page", async () => {
  const client = new QueryClient(); const last = deferred<NotificationPage>();
  const original = item("first");
  client.setQueryData<NotificationsData>(notificationsQueryKey, { pages: [page([original], 2, "old"), page([item("old")], 2)], pageParams: [null, "old"] });
  const list = vi.spyOn(notificationApi, "list").mockResolvedValueOnce(page([original], 2, "old")).mockReturnValueOnce(last.promise);
  const fetch = client.fetchInfiniteQuery(notificationsQueryOptions());
  await vi.waitFor(() => expect(list).toHaveBeenCalledTimes(2));
  applyNotificationsChanged(client, { upserted: [{ ...original, read: true }], unreadCount: 1 });
  last.resolve(page([item("old")], 2)); await fetch;
  const data = client.getQueryData<NotificationsData>(notificationsQueryKey)!;
  expect(notificationItems(data).find(i => i.id === "first")?.read).toBe(true);
  expect(data.pages.map(p => p.unreadCount)).toEqual([1, 1]);
  expect(data.pages.map(p => p.nextBefore)).toEqual(["old", null]);
});
it("both held keys keep the latest push by id, count-only changes, and studio membership", async () => {
  const client = new QueryClient(); const inbox = deferred<NotificationPage>(); const studio = deferred<NotificationPage>();
  vi.spyOn(notificationApi, "list").mockReturnValue(inbox.promise);
  vi.spyOn(notificationApi, "unreadStudio").mockReturnValue(studio.promise);
  const fetches = [client.fetchInfiniteQuery(notificationsQueryOptions()), client.fetchQuery(unreadStudioNotificationsQueryOptions())];
  const a = item("a"); const expired = { ...item("expired"), createdAt: new Date(Date.now() - 31 * 86_400_000).toISOString() };
  applyNotificationsChanged(client, { upserted: [a, expired, { ...item("friend"), kind: "FRIEND_REQUEST_ACCEPTED" }], unreadCount: 3 });
  applyNotificationsChanged(client, { upserted: [{ ...a, read: true }], unreadCount: 2 });
  applyNotificationsChanged(client, { upserted: [], unreadCount: 7 });
  inbox.resolve(page([a])); studio.resolve(page([a])); await Promise.all(fetches);
  expect(client.getQueryData<NotificationPage>(unreadStudioNotificationsQueryKey)).toMatchObject({ items: [], unreadCount: 7 });
  const data = client.getQueryData<NotificationsData>(notificationsQueryKey)!;
  expect(notificationItems(data).find(i => i.id === "a")?.read).toBe(true);
  expect(data.pages[0]?.unreadCount).toBe(7);
});
it("query clients do not share reconciliation state", async () => {
  const first = new QueryClient(); const second = new QueryClient(); const a = deferred<NotificationPage>(); const b = deferred<NotificationPage>();
  vi.spyOn(notificationApi, "list").mockReturnValueOnce(a.promise).mockReturnValueOnce(b.promise);
  const fetches = [first.fetchInfiniteQuery(notificationsQueryOptions()), second.fetchInfiniteQuery(notificationsQueryOptions())];
  applyNotificationsChanged(first, { upserted: [item("private")], unreadCount: 1 });
  a.resolve(page([])); b.resolve(page([])); await Promise.all(fetches);
  expect(notificationItems(first.getQueryData<NotificationsData>(notificationsQueryKey))).toHaveLength(1);
  expect(notificationItems(second.getQueryData<NotificationsData>(notificationsQueryKey))).toEqual([]);
});
