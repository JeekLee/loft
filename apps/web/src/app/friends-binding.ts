import { type QueryClient } from "@tanstack/react-query";
import { refreshFriends } from "@/entities/friend";
import { type SocketClient } from "@/shared/api/realtime";
import { features } from "@/shared/config/features";

/** Unscoped personal hints never participate in floor seq admission. Batch bursts without starving updates. */
export function bindFriendsSession(queryClient: QueryClient, client: Pick<SocketClient, "onMessage">): () => void {
  if (!features.friends) return () => {};
  let timer: ReturnType<typeof setTimeout> | null = null;
  const off = client.onMessage(message => {
    if (message.body.case !== "friendsChanged" || timer !== null) return;
    timer = setTimeout(() => {
      timer = null;
      void refreshFriends(queryClient).catch(() => {}); // the shared HTTP client owns auth/network errors
    }, 1000);
  });
  return () => { off(); if (timer !== null) clearTimeout(timer); timer = null; };
}
