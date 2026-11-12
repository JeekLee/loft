import type { QueryClient } from "@tanstack/react-query";
import { applyNotificationPush, notificationsQueryKey, notificationsQueryOptions, unreadStudioNotificationsQueryOptions } from "@/entities/notification";
import type { SocketClient } from "@/shared/api/realtime";
import { features } from "@/shared/config/features";

/** Direct personal pushes bypass world sequence admission; reconnect always repairs missed delivery. */
export function bindNotificationsSession(client: QueryClient, socket: Pick<SocketClient, "onMessage" | "onStatus">): () => void {
  if (!features.notifications) return () => {};
  let disposed = false;
  let generation = 0;
  const offMessage = socket.onMessage(message => {
    if (message.body.case === "notificationsChanged") applyNotificationPush(client, message.body.value);
  });
  const offStatus = socket.onStatus(status => {
    if (status !== "open" || disposed) return;
    const version = ++generation;
    // Drop old cursors: a reconnect loads a fresh first page, rather than replaying pages or events.
    void client.cancelQueries({ queryKey: notificationsQueryKey }).then(() => {
      if (disposed || generation !== version) return;
      return client.resetQueries({ queryKey: notificationsQueryKey }).then(() => {
        if (!disposed && generation === version) return Promise.all([client.fetchInfiniteQuery(notificationsQueryOptions()), client.fetchQuery(unreadStudioNotificationsQueryOptions())]);
      });
    }).catch(() => {});
  });
  return () => { disposed = true; offMessage(); offStatus(); };
}
