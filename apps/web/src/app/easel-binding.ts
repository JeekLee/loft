import type { QueryClient, QueryKey } from '@tanstack/react-query';
import type { SocketClient } from '@/shared/api/realtime';
import { easelKey } from '@/widgets/easel-board';

/** Hints contain no world state; reconnect refetches REST after any missed hints. */
export function bindEaselSession(client: QueryClient, socket: Pick<SocketClient, 'onMessage' | 'onStatus'>): () => void {
  let disposed = false;
  const refresh = async (queryKey: QueryKey) => {
    // An in-flight response may predate the commit: do not let it restore stale content.
    await client.cancelQueries({ queryKey });
    if (!disposed) await client.invalidateQueries({ queryKey });
  };
  const offMessage = socket.onMessage(message => {
    if (message.body.case === 'studioAnnouncementsChanged') {
      void refresh(easelKey(message.body.value.studioId)).catch(() => {});
    }
  });
  const offStatus = socket.onStatus(status => {
    if (status === 'open') void refresh(['studio-easel']).catch(() => {});
  });
  return () => { disposed = true; offMessage(); offStatus(); };
}
