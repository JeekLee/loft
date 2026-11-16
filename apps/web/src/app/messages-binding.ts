import type { QueryClient } from "@tanstack/react-query";
import { applyMessagePush, conversationsQueryKey } from "@/entities/message";
import type { SocketClient } from "@/shared/api/realtime";

/**
 * M22 R11: `MessagesChanged` is a direct personal push (seq 0) applied straight to the one react-query cache. A
 * (re)connect is not an event (M19 R18): it refetches whatever is on screen (the list, an open thread, an open "with
 * this person" lookup) from page one, in place: the data stays, so an open composer keeps its draft and its retry
 * clientId (W1 I2). A push during that fetch is re-applied when it commits (`applyMessagesChanged`).
 */
export function bindMessagesSession(client: QueryClient, socket: Pick<SocketClient, "onMessage" | "onStatus">): () => void {
  let disposed = false;
  let generation = 0;
  const offMessage = socket.onMessage(message => {
    if (message.body.case === "messagesChanged") applyMessagePush(client, message.body.value);
  });
  const offStatus = socket.onStatus(status => {
    if (status !== "open" || disposed) return;
    const version = ++generation;
    void client.cancelQueries({ queryKey: conversationsQueryKey }).then(() => {
      if (!disposed && generation === version) return client.invalidateQueries({ queryKey: conversationsQueryKey });
    }).catch(() => {});
  });
  return () => { disposed = true; offMessage(); offStatus(); };
}
