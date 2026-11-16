import { http, HttpResponse } from "msw";
import { create, ServerMessageSchema } from "@loft/protocol";
import type { components } from "../http";
type Item = components["schemas"]["NotificationItem"];
/** Same REST/push state for dev, component and hermetic scenarios. */
export function createNotificationMock(options: { items?: Item[]; enabled?: boolean; onChanged?: (message: ReturnType<typeof notificationChangedMessage>) => void } = {}) {
  let items = structuredClone(options.items ?? []);
  let preferences = { friendPerform: true };
  const sorted = () => [...items].sort((a, b) => b.createdAt.localeCompare(a.createdAt) || b.id.localeCompare(a.id));
  const unreadCount = () => items.filter(i => !i.read).length;
  const notify = (upserted: Item[]) => options.onChanged?.(notificationChangedMessage(upserted, unreadCount()));
  return {
    items: () => sorted(),
    upsert: (item: Item) => { items = items.filter(i => i.id !== item.id); items.push(item); notify([item]); },
    preferences: () => preferences,
    handlers: [
      http.get("/api/me/notification-preferences", () => HttpResponse.json(preferences)),
      http.put("/api/me/notification-preferences", async ({ request }) => {
        const body = await request.json() as { friendPerform?: unknown };
        if (typeof body.friendPerform !== "boolean") return HttpResponse.json({ code: "NTF-003" }, { status: 400 });
        preferences = { friendPerform: body.friendPerform };
        return HttpResponse.json(preferences);
      }),
      http.get("/api/me/notifications", ({ request }) => {
        if (options.enabled === false) return new HttpResponse(null, { status: 404 });
        const url = new URL(request.url);
        if (url.searchParams.get("filter") === "unread-studio") return HttpResponse.json({ items: sorted().filter(item => !item.read && item.kind.startsWith("STUDIO_")).reverse().slice(0, 50), unreadCount: unreadCount(), nextBefore: null });
        const limit = Number(url.searchParams.get("limit") ?? 20);
        const before = url.searchParams.get("before");
        const all = sorted();
        const index = before ? all.findIndex(i => i.id === before) : -1;
        if (!Number.isInteger(limit) || limit < 1 || limit > 50 || before && index < 0) return HttpResponse.json({ code: "NTF-002" }, { status: 400 });
        const page = all.slice(index + 1, index + 1 + limit);
        return HttpResponse.json({ items: page, unreadCount: unreadCount(), nextBefore: all.length > index + 1 + limit ? page.at(-1)!.id : null });
      }),
      http.post("/api/me/notifications/read", async ({ request }) => {
        if (options.enabled === false) return new HttpResponse(null, { status: 404 });
        const { ids } = await request.json() as { ids: string[] };
        if (!Array.isArray(ids) || !ids.length || ids.length > 100) return HttpResponse.json({ code: "NTF-001" }, { status: 400 });
        const changed = items.filter(i => ids.includes(i.id) && !i.read).map(i => ({ ...i, read: true }));
        items = items.map(i => changed.find(read => read.id === i.id) ?? i);
        notify(changed);
        return HttpResponse.json({ unreadCount: unreadCount() });
      }),
    ],
  };
}
export function notificationChangedMessage(items: Item[], unreadCount: number) {
  const kinds = { STUDIO_APPROVED: 1, STUDIO_REJECTED: 2, STUDIO_REVOKED: 3, FRIEND_REQUEST_RECEIVED: 4, FRIEND_REQUEST_ACCEPTED: 5, FRIEND_PERFORM_STARTED: 6, MESSAGE_RECEIVED: 7 } as const;
  const states = { PENDING: 1, ACCEPTED: 2, DECLINED: 3, CANCELLED: 4 } as const;
  return create(ServerMessageSchema, { body: { case: "notificationsChanged", value: { unreadCount, upserted: items.map(i => ({ id: i.id, kind: kinds[i.kind], createdAtMs: BigInt(Date.parse(i.createdAt)), read: i.read, actor: i.actor ? { userId: i.actor.userId, displayName: i.actor.displayName ?? undefined, tag: i.actor.tag ?? undefined } : undefined, studio: i.studio ? { name: i.studio.name, floorNumber: i.studio.floor ?? undefined, slot: i.studio.slot ?? undefined, reason: i.studio.reason ?? undefined } : undefined, friendRequestState: i.friendRequest ? states[i.friendRequest.state] : 0, perform: i.perform ? { studioId: i.perform.studioId, floorNumber: i.perform.floor, slot: i.perform.slot, live: i.perform.live } : undefined, message: i.message ? { conversationId: i.message.conversationId, count: i.message.count, preview: i.message.preview } : undefined })) } } });
}
