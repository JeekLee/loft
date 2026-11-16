import { NotificationKind } from "@loft/protocol";
import { myStudioQueryKey } from "@/entities/studio";
import type { QueryClient } from "@tanstack/react-query";
import { applyNotificationPush, notificationsQueryKey, notificationsQueryOptions, unreadStudioNotificationsQueryOptions } from "@/entities/notification";
import type { SocketClient } from "@/shared/api/realtime";

/** Direct personal pushes bypass world sequence admission; reconnect always repairs missed delivery. */
export function bindNotificationsSession(client: QueryClient, socket: Pick<SocketClient, "onMessage" | "onStatus"> & Partial<Pick<SocketClient, "onClockOffset">>, now: () => number = Date.now): () => void {
  let disposed = false;
  // Server-minus-client clock: perform alert age is judged on the server's clock (createdAt), not a skewed local one.
  let offset = 0;
  const offOffset = socket.onClockOffset?.(value => { offset = value; }) ?? (() => {});
  let generation = 0;
  const offMessage = socket.onMessage(message => {
    if (message.body.case === "notificationsChanged") {
      applyNotificationPush(client, message.body.value, () => now() + offset);
      if (message.body.value.upserted.some(item => item.kind === NotificationKind.STUDIO_APPROVED
        || item.kind === NotificationKind.STUDIO_REJECTED || item.kind === NotificationKind.STUDIO_REVOKED)) {
        void client.invalidateQueries({ queryKey: myStudioQueryKey });
      }
    }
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
  return () => { disposed = true; offMessage(); offStatus(); offOffset(); };
}
