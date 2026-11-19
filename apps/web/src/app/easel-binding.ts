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
      const { studioId, studioIds } = message.body.value;
      // Field 1 remains readable for older single-studio hints; field 2 batches current senders.
      for (const id of new Set([...studioIds, studioId].filter(Boolean))) {
        void refresh(easelKey(id)).catch(() => {});
      }
    }
  });
  const offStatus = socket.onStatus(status => {
    if (status === 'open') void refresh(['studio-easel']).catch(() => {});
  });
  return () => { disposed = true; offMessage(); offStatus(); };
}
