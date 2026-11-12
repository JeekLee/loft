import type { QueryClient } from "@tanstack/react-query";
import { applyNotificationPush, notificationsQueryKey, notificationsQueryOptions } from "@/entities/notification";
import type { SocketClient } from "@/shared/api/realtime";
import { features } from "@/shared/config/features";

/** Direct personal pushes bypass world sequence admission; reconnect always repairs missed delivery. */
export function bindNotificationsSession(client: QueryClient, socket: Pick<SocketClient, "onMessage" | "onStatus">): () => void {
  if (!features.notifications) return () => {};
  const offMessage = socket.onMessage(message => {
    if (message.body.case === "notificationsChanged") applyNotificationPush(client, message.body.value);
  });
  const offStatus = socket.onStatus(status => {
    if (status !== "open") return;
    // Drop old cursors: a reconnect loads a fresh first page, rather than replaying pages or events.
    void client.cancelQueries({ queryKey: notificationsQueryKey }).then(() => {
      return client.resetQueries({ queryKey: notificationsQueryKey }).then(() => client.fetchInfiniteQuery(notificationsQueryOptions()));
    }).catch(() => {});
  });
  return () => { offMessage(); offStatus(); };
}
