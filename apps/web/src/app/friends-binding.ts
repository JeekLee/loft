import { NotificationKind } from "@loft/protocol";
import { type QueryClient } from "@tanstack/react-query";
import { refreshFriends } from "@/entities/friend";
import { type SocketClient } from "@/shared/api/realtime";
import { features } from "@/shared/config/features";

/** Unscoped personal hints never participate in floor seq admission. Batch bursts without starving updates. */
export function bindFriendsSession(queryClient: QueryClient, client: Pick<SocketClient, "onMessage" | "onStatus">): () => void {
  if (!features.friends) return () => {};
  let timer: ReturnType<typeof setTimeout> | null = null;
  const scheduleRefresh = () => {
    if (timer !== null) return;
    timer = setTimeout(() => {
      timer = null;
      void refreshFriends(queryClient).catch(() => {}); // the shared HTTP client owns auth/network errors
    }, 1000);
  };
  const offMessage = client.onMessage(message => {
    if (message.body.case === "friendsChanged") scheduleRefresh();
    if (features.notifications && message.body.case === "notificationsChanged"
      && message.body.value.upserted.some(item => item.kind === NotificationKind.FRIEND_REQUEST_RECEIVED
        || item.kind === NotificationKind.FRIEND_REQUEST_ACCEPTED)) scheduleRefresh();
  });
  const offStatus = client.onStatus(status => {
    if (status === "open") scheduleRefresh();
  });
  return () => { offMessage(); offStatus(); if (timer !== null) clearTimeout(timer); timer = null; };
}
