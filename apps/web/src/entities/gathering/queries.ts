import { useEffect } from 'react';
import { useQuery, useQueryClient, type QueryClient, type QueryKey } from '@tanstack/react-query';
import { features } from '@/shared/config/features';
import type { SocketClient } from '@/shared/api/realtime';
import { systemNow, scheduleGatheringRefresh } from './model';

/** Includes card, owner, public, past, moderation and venue-count queries. */
export function isGatheringQuery(key: QueryKey): boolean { return key.some(part => part === 'gatherings' || part === 'gathering'); }
export async function refreshGatherings(client: QueryClient) {
  const predicate = (query: { queryKey: QueryKey }) => isGatheringQuery(query.queryKey);
  await client.cancelQueries({ predicate });
  return client.invalidateQueries({ predicate });
}
export function bindGatheringsSession(client: QueryClient, socket: Pick<SocketClient, 'onMessage' | 'onStatus'>): () => void {
  let disposed = false;
  const refresh = () => { if (!disposed) void refreshGatherings(client).catch(() => {}); };
  const offMessage = socket.onMessage(message => { if (message.body.case === 'gatheringsChanged') refresh(); });
  const offStatus = socket.onStatus(status => { if (status === 'open') refresh(); });
  return () => { disposed = true; offMessage(); offStatus(); };
}
/** Clock offset is captured when the HTTP response arrives, never when a component mounts over cached data. */
export function useGatheringQuery<T extends { serverNow: string; nextChangeAt: string | null }>(key: QueryKey, load: (signal: AbortSignal) => Promise<T>, enabled = true, now = systemNow) {
  const client = useQueryClient();
  const query = useQuery({ queryKey: key, enabled: features.studioEvents && enabled, queryFn: async ({ signal }) => {
    const value = await load(signal);
    return { ...value, clockOffset: Date.parse(value.serverNow) - now() };
  } });
  useEffect(() => {
    if (!query.data || !enabled || !features.studioEvents) return;
    return scheduleGatheringRefresh({ nextChangeAt: query.data.nextChangeAt, serverNow: new Date(now() + query.data.clockOffset).toISOString() }, () => { void client.invalidateQueries({ predicate: query => isGatheringQuery(query.queryKey) }, { cancelRefetch: false }); });
  }, [query.data, enabled, client, now]);
  return query;
}
