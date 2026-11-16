import { infiniteQueryOptions, queryOptions, useQuery, useInfiniteQuery, useMutation, useQueryClient, type InfiniteData, type QueryClient } from "@tanstack/react-query";
import type { NotificationsChanged } from "@loft/protocol";
import { http, type components } from "@/shared/api/http";
import { t } from "@/shared/lib/i18n";

export type NotificationItem = components["schemas"]["NotificationItem"];
export type NotificationKind = NotificationItem["kind"];
export type NotificationPage = components["schemas"]["NotificationPage"];
export type NotificationsData = InfiniteData<NotificationPage, string | null>;
export const notificationsQueryKey = ["me", "notifications"] as const;
export const unreadStudioNotificationsQueryKey = ["me", "notifications", "unread-studio"] as const;
const pushListeners = new WeakMap<QueryClient, Set<(items: NotificationItem[]) => void>>();
export function subscribeNotificationPushes(client: QueryClient, listener: (items: NotificationItem[]) => void) {
  let listeners = pushListeners.get(client);
  if (!listeners) { listeners = new Set(); pushListeners.set(client, listeners); }
  listeners.add(listener);
  return () => { listeners.delete(listener); };
}
type Change = { upserted: NotificationItem[]; unreadCount: number };
type FetchOverlay = { items: Map<string, NotificationItem>; readIds: Set<string>; unreadCount?: number };
type Reconciliation = { pushVersion: number; mutationSequence: number; completedMutation: number; fetching: Map<string, FetchOverlay> };
const reconciliation = new WeakMap<QueryClient, Reconciliation>();
function bookkeeping(client: QueryClient): Reconciliation {
  let state = reconciliation.get(client);
  if (state) return state;
  state = { pushVersion: 0, mutationSequence: 0, completedMutation: 0, fetching: new Map() };
  reconciliation.set(client, state);
  const current = state;
  // Reconcile the committed aggregate, not individual queryFn pages: an infinite
  // refetch can receive a push after an earlier page has already resolved.
  client.getQueryCache().subscribe(event => {
    const overlay = current.fetching.get(event.query.queryHash);
    if (!overlay) return;
    if (event.type === "updated" && event.action.type === "success" && !event.action.manual) {
      current.fetching.delete(event.query.queryHash);
      if (overlay.unreadCount !== undefined || overlay.items.size || overlay.readIds.size) {
        const change = { upserted: [...overlay.items.values()], unreadCount: overlay.unreadCount };
        if (event.query.queryKey.length === 2) patchInbox(client, change);
        else patchStudio(client, change);
        patchReadCaches(client, overlay.readIds);
      }
    } else if (event.type === "removed" || (event.type === "updated" && event.query.state.fetchStatus === "idle")) {
      current.fetching.delete(event.query.queryHash);
    }
  });
  return state;
}
function trackFetch(client: QueryClient, key: readonly string[]): void {
  const state = bookkeeping(client);
  const query = client.getQueryCache().find({ queryKey: key, exact: true });
  if (query && !state.fetching.has(query.queryHash)) state.fetching.set(query.queryHash, { items: new Map(), readIds: new Set() });
}
function recordChange(client: QueryClient, change: Change): void {
  for (const overlay of bookkeeping(client).fetching.values()) {
    for (const item of change.upserted) overlay.items.set(item.id, item);
    overlay.unreadCount = change.unreadCount;
  }
}
export const notificationApi = {
  list: ({ before, limit = 20, signal }: { before?: string | null; limit?: number; signal?: AbortSignal } = {}) => {
    const params = new URLSearchParams({ limit: String(limit) });
    if (before) params.set("before", before);
    return http.get<NotificationPage>(`/api/me/notifications?${params}`, { signal });
  },
  unreadStudio: (signal?: AbortSignal) => http.get<NotificationPage>("/api/me/notifications?filter=unread-studio", { signal }),
  read: (ids: string[]) => http.post<components["schemas"]["NotificationReadResult"]>("/api/me/notifications/read", { ids }),
};
export const notificationsQueryOptions = () => infiniteQueryOptions({
  queryKey: notificationsQueryKey,
  queryFn: ({ pageParam, signal, client }) => { trackFetch(client, notificationsQueryKey); return notificationApi.list({ before: pageParam, signal }); },
  initialPageParam: null as string | null,
  getNextPageParam: (last: NotificationPage) => last.nextBefore,
});
export const unreadStudioNotificationsQueryOptions = () => queryOptions({ queryKey: unreadStudioNotificationsQueryKey, queryFn: ({ signal, client }) => { trackFetch(client, unreadStudioNotificationsQueryKey); return notificationApi.unreadStudio(signal); } });
export const useUnreadStudioNotifications = (enabled = true) => useQuery({ ...unreadStudioNotificationsQueryOptions(), enabled });
export function acknowledgeNotificationVisit(visit: () => boolean, acknowledge: () => void): boolean {
  if (!visit()) return false;
  acknowledge();
  return true;
}
export const useNotifications = (enabled = true) => useInfiniteQuery({ ...notificationsQueryOptions(), enabled });
export function notificationItems(data: InfiniteData<NotificationPage> | undefined): NotificationItem[] {
  return [...new Map(data?.pages.flatMap(p => p.items).map(item => [item.id, item]) ?? []).values()].sort((a, b) => b.createdAt.localeCompare(a.createdAt) || b.id.localeCompare(a.id));
}
function patchStudio(client: QueryClient, change: { upserted: NotificationItem[]; unreadCount?: number }, now: () => number = Date.now): void {
  client.setQueryData<NotificationPage>(unreadStudioNotificationsQueryKey, previous => {
    const items = new Map((previous?.items ?? []).map(item => [item.id, item]));
    for (const item of change.upserted) items.set(item.id, item);
    const cutoff = now() - 30 * 86_400_000;
    return { items: [...items.values()].filter(item => item.kind.startsWith("STUDIO_") && !item.read && Date.parse(item.createdAt) > cutoff).sort((a, b) => a.createdAt.localeCompare(b.createdAt) || a.id.localeCompare(b.id)).slice(0, 50), unreadCount: change.unreadCount ?? previous?.unreadCount ?? 0, nextBefore: null };
  });
}
function patchInbox(client: QueryClient, change: { upserted: NotificationItem[]; unreadCount?: number }): void {
  client.setQueryData<NotificationsData>(notificationsQueryKey, previous => {
    const pages = previous?.pages ?? [{ items: [], unreadCount: 0, nextBefore: null }];
    const incoming = new Map(change.upserted.map(item => [item.id, item]));
    const seen = new Set<string>();
    const next = pages.map(page => ({ ...page, unreadCount: change.unreadCount ?? page.unreadCount, items: page.items.map(item => incoming.get(item.id) ?? item).filter(item => { if (seen.has(item.id)) return false; seen.add(item.id); return true; }) }));
    next[0]!.items.push(...change.upserted.filter(item => !seen.has(item.id)));
    next[0]!.items.sort((a, b) => b.createdAt.localeCompare(a.createdAt) || b.id.localeCompare(a.id));
    return { pages: next, pageParams: previous?.pageParams ?? [null] };
  });
}
/** M22 R20c: ids of perform items this tab has already seen (loaded or pushed), so a toast fires once per new id. */
const performSeen = new WeakMap<QueryClient, Set<string>>();
const performListeners = new WeakMap<QueryClient, Set<(item: NotificationItem) => void>>();
function seenPerforms(client: QueryClient): Set<string> {
  let seen = performSeen.get(client);
  if (seen) return seen;
  const known = seen = new Set<string>();
  performSeen.set(client, known);
  // REST loads (first load, reconnect, resume refetch) only ever make ids known; they never alert.
  client.getQueryCache().subscribe(event => {
    if (event.type !== "updated" || event.action.type !== "success" || event.query.queryKey[0] !== notificationsQueryKey[0] || event.query.queryKey[1] !== notificationsQueryKey[1]) return;
    const data = event.query.state.data as NotificationsData | NotificationPage | undefined;
    const items = data && "pages" in data ? data.pages.flatMap(page => page.items) : data?.items ?? [];
    for (const item of items) known.add(item.id);
  });
  for (const item of notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey))) known.add(item.id);
  return known;
}
/** Pushed FRIEND_PERFORM_STARTED items that are live and whose id this tab never saw before (no re-point, no resume). */
export function subscribePerformAlerts(client: QueryClient, listener: (item: NotificationItem) => void) {
  seenPerforms(client);
  let listeners = performListeners.get(client);
  if (!listeners) { listeners = new Set(); performListeners.set(client, listeners); }
  listeners.add(listener);
  return () => { listeners.delete(listener); };
}
/**
 * A re-point (R18) keeps the existing item's `createdAt`, so a pushed perform id older than this at receipt is never a
 * new alert, even if this tab never saw it (beyond the loaded page, or pushed before the first REST load).
 */
export const PERFORM_ALERT_MAX_AGE_MS = 60_000;
export const isLivePerform = (item: NotificationItem | undefined): boolean => item?.kind === "FRIEND_PERFORM_STARTED" && item.perform?.live === true;
/** `serverNow` is the receipt time on the server's clock (the socket's Pong offset), the clock `createdAt` uses. */
export function applyNotificationsChanged(client: QueryClient, change: Change, serverNow: () => number = Date.now): void {
  bookkeeping(client).pushVersion++;
  const seen = seenPerforms(client);
  const cached = new Set(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey)).map(item => item.id));
  const oldest = serverNow() - PERFORM_ALERT_MAX_AGE_MS;
  const fresh = change.upserted.filter(item => isLivePerform(item) && !seen.has(item.id) && !cached.has(item.id) && Date.parse(item.createdAt) >= oldest);
  for (const item of change.upserted) if (item.kind === "FRIEND_PERFORM_STARTED") seen.add(item.id);
  recordChange(client, change);
  pushListeners.get(client)?.forEach(listener => listener(change.upserted));
  patchStudio(client, change);
  patchInbox(client, change);
  const newest = fresh.at(-1);
  if (newest) performListeners.get(client)?.forEach(listener => listener(newest));
}
export function applyNotificationPush(client: QueryClient, change: NotificationsChanged, serverNow: () => number = Date.now): void {
  // M22 R29: kind 7 (MESSAGE_RECEIVED) stays dropped from pushes until W2 (#526) renders message rows.
  const kinds: readonly (Exclude<NotificationKind, "MESSAGE_RECEIVED"> | null)[] = [null, "STUDIO_APPROVED", "STUDIO_REJECTED", "STUDIO_REVOKED", "FRIEND_REQUEST_RECEIVED", "FRIEND_REQUEST_ACCEPTED", "FRIEND_PERFORM_STARTED"];
  const states = [null, "PENDING", "ACCEPTED", "DECLINED", "CANCELLED"] as const;
  applyNotificationsChanged(client, {
    unreadCount: change.unreadCount,
    upserted: change.upserted.flatMap(item => {
      const kind = kinds[item.kind];
      if (!kind) return [];
      const state = states[item.friendRequestState];
      return [{ id: item.id, kind, createdAt: new Date(Number(item.createdAtMs)).toISOString(), read: item.read,
        actor: item.actor ? { userId: item.actor.userId, displayName: item.actor.displayName ?? null, tag: item.actor.tag ?? null } : null,
        studio: item.studio ? { name: item.studio.name, floor: item.studio.floorNumber ?? null, slot: item.studio.slot ?? null, reason: item.studio.reason ?? null } : null,
        friendRequest: state ? { state } : null,
        perform: item.perform ? { studioId: item.perform.studioId, floor: item.perform.floorNumber, slot: item.perform.slot, live: item.perform.live } : null, message: null }];
    }),
  }, serverNow);
}
function patchReadCaches(client: QueryClient, read: Set<string>, unreadCount?: number): void {
  if (!read.size) return;
  client.setQueryData<NotificationPage>(unreadStudioNotificationsQueryKey, previous => previous ? { ...previous, unreadCount: unreadCount ?? previous.unreadCount, items: previous.items.filter(item => !read.has(item.id)) } : previous);
  client.setQueryData<NotificationsData>(notificationsQueryKey, previous => previous ? { ...previous, pages: previous.pages.map(page => ({ ...page, unreadCount: unreadCount ?? page.unreadCount, items: page.items.map(item => read.has(item.id) ? { ...item, read: true } : item) })) } : previous);
}
export function useReadNotifications() {
  const client = useQueryClient();
  return useMutation({ onMutate: () => {
    const state = bookkeeping(client);
    return { sequence: ++state.mutationSequence, pushVersion: state.pushVersion };
  }, mutationFn: async (ids: string[]) => {
    let result = { unreadCount: 0 };
    for (let index = 0; index < ids.length; index += 100) result = await notificationApi.read(ids.slice(index, index + 100));
    return result;
  }, onSuccess: (result, ids, context) => {
    const state = bookkeeping(client);
    const acceptCount = context.pushVersion === state.pushVersion && context.sequence > state.completedMutation;
    state.completedMutation = Math.max(state.completedMutation, context.sequence);
    const read = new Set(ids);
    patchReadCaches(client, read, acceptCount ? result.unreadCount : undefined);
    for (const overlay of state.fetching.values()) {
      for (const id of ids) overlay.readIds.add(id);
      if (acceptCount) overlay.unreadCount = result.unreadCount;
    }
  } });
}
export type NotificationPreferences = components["schemas"]["NotificationPreferences"];
export type NotificationPreferencesRequest = components["schemas"]["NotificationPreferencesRequest"];
export const notificationPreferencesQueryKey = ["me", "notification-preferences"] as const;
export const notificationPreferencesApi = {
  get: (signal?: AbortSignal) => http.get<NotificationPreferences>("/api/me/notification-preferences", { signal }),
  update: (next: NotificationPreferencesRequest) => http.put<NotificationPreferences>("/api/me/notification-preferences", next),
};
export const useNotificationPreferences = () => useQuery({ queryKey: notificationPreferencesQueryKey, queryFn: ({ signal }) => notificationPreferencesApi.get(signal) });
/** Optimistic switch; a failed PUT restores the previous value (M22 R20b). */
export function useUpdateNotificationPreferences() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: notificationPreferencesApi.update,
    onMutate: async (next: NotificationPreferencesRequest) => {
      await client.cancelQueries({ queryKey: notificationPreferencesQueryKey });
      const previous = client.getQueryData<NotificationPreferences>(notificationPreferencesQueryKey);
      client.setQueryData(notificationPreferencesQueryKey, next);
      return { previous };
    },
    onError: (_error, _next, context) => {
      if (context?.previous) client.setQueryData(notificationPreferencesQueryKey, context.previous);
    },
    onSettled: () => client.invalidateQueries({ queryKey: notificationPreferencesQueryKey }),
  });
}
export const notificationBadge = (count: number): string | null => count === 0 ? null : count > 9 ? "9+" : String(count);
export function notificationRelativeTime(createdAt: string, now: () => number): string {
  const timestamp = Date.parse(createdAt);
  const current = now();
  const elapsed = Math.max(0, current - timestamp);
  if (elapsed < 60_000) return t("notification.time.now");
  if (elapsed < 3_600_000) return t("notification.time.minutes", { count: Math.floor(elapsed / 60_000) });
  if (elapsed < 86_400_000) return t("notification.time.hours", { count: Math.floor(elapsed / 3_600_000) });
  const day = (ms: number) => Math.floor((ms + 9 * 3_600_000) / 86_400_000);
  if (day(current) - day(timestamp) === 1) return t("notification.time.yesterday");
  const kst = new Date(timestamp + 9 * 3_600_000);
  return t("notification.time.date", { month: kst.getUTCMonth() + 1, day: kst.getUTCDate() });
}
export function notificationSentence(item: NotificationItem): string {
  const name = item.actor?.displayName ?? t("notification.deletedActor");
  const place = item.perform ?? item.studio;
  const location = place?.floor != null && place.slot != null ? t("notification.location", { floor: place.floor, slot: place.slot }) : "";
  // M22 R29: message rows are not shown before W2 (#526), which adds their copy.
  if (item.kind === "MESSAGE_RECEIVED") return "";
  return t(`notification.kind.${item.kind}`, { name, location }).replace(/ · $/, "");
}
