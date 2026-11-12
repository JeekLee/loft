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
  queryFn: ({ pageParam, signal }) => notificationApi.list({ before: pageParam, signal }),
  initialPageParam: null as string | null,
  getNextPageParam: (last: NotificationPage) => last.nextBefore,
});
export const unreadStudioNotificationsQueryOptions = () => queryOptions({ queryKey: unreadStudioNotificationsQueryKey, queryFn: ({ signal }) => notificationApi.unreadStudio(signal) });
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
export function applyNotificationsChanged(client: QueryClient, change: { upserted: NotificationItem[]; unreadCount: number }): void {
  pushListeners.get(client)?.forEach(listener => listener(change.upserted));
  client.setQueryData<NotificationPage>(unreadStudioNotificationsQueryKey, previous => {
    const items = new Map((previous?.items ?? []).map(item => [item.id, item]));
    for (const item of change.upserted) {
      if (!item.kind.startsWith("STUDIO_")) continue;
      if (item.read) items.delete(item.id); else items.set(item.id, item);
    }
    return { items: [...items.values()].sort((a, b) => a.createdAt.localeCompare(b.createdAt) || a.id.localeCompare(b.id)).slice(0, 50), unreadCount: change.unreadCount, nextBefore: null };
  });
  client.setQueryData<NotificationsData>(notificationsQueryKey, previous => {
    const pages = previous?.pages ?? [{ items: [], unreadCount: 0, nextBefore: null }];
    const incoming = new Map(change.upserted.map(item => [item.id, item]));
    const seen = new Set<string>();
    const next = pages.map(page => ({ ...page, unreadCount: change.unreadCount, items: page.items.map(item => incoming.get(item.id) ?? item).filter(item => { if (seen.has(item.id)) return false; seen.add(item.id); return true; }) }));
    next[0]!.items.push(...change.upserted.filter(item => !seen.has(item.id)));
    next[0]!.items.sort((a, b) => b.createdAt.localeCompare(a.createdAt) || b.id.localeCompare(a.id));
    return { pages: next, pageParams: previous?.pageParams ?? [null] };
  });
}
export function applyNotificationPush(client: QueryClient, change: NotificationsChanged): void {
  const kinds = [null, "STUDIO_APPROVED", "STUDIO_REJECTED", "STUDIO_REVOKED", "FRIEND_REQUEST_RECEIVED", "FRIEND_REQUEST_ACCEPTED"] as const;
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
        friendRequest: state ? { state } : null }];
    }),
  });
}
export function useReadNotifications() {
  const client = useQueryClient();
  return useMutation({ mutationFn: async (ids: string[]) => {
    let result = { unreadCount: 0 };
    for (let index = 0; index < ids.length; index += 100) result = await notificationApi.read(ids.slice(index, index + 100));
    return result;
  }, onSuccess: (result, ids) => {
    const read = new Set(ids);
    client.setQueryData<NotificationPage>(unreadStudioNotificationsQueryKey, previous => previous ? { ...previous, unreadCount: result.unreadCount, items: previous.items.filter(item => !read.has(item.id)) } : previous);
    client.setQueryData<NotificationsData>(notificationsQueryKey, previous => previous ? { ...previous, pages: previous.pages.map(page => ({ ...page, unreadCount: result.unreadCount, items: page.items.map(item => read.has(item.id) ? { ...item, read: true } : item) })) } : previous);
  } });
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
  const location = item.studio?.floor != null && item.studio.slot != null ? t("notification.location", { floor: item.studio.floor, slot: item.studio.slot }) : "";
  return t(`notification.kind.${item.kind}`, { name, location }).replace(/ · $/, "");
}
