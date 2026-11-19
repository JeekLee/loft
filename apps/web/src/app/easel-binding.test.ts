import { create, ServerMessageSchema } from '@loft/protocol';
import { QueryClient } from '@tanstack/react-query';
import { expect, it, vi } from 'vitest';
import type { SocketClient } from '@/shared/api/realtime';
import { bindEaselSession } from './easel-binding';

it('invalidates only the changed easel on a hint and all easels on reconnect', async () => {
  const client = new QueryClient();
  for (const id of ['s', 'other']) client.setQueryData(['studio-easel', id], {});
  let receive: Parameters<SocketClient['onMessage']>[0] = () => {};
  let status: Parameters<SocketClient['onStatus']>[0] = () => {};
  const stop = bindEaselSession(client, { onMessage: fn => { receive = fn; return () => {}; }, onStatus: fn => { status = fn; return () => {}; } });
  receive(create(ServerMessageSchema, { body: { case: 'studioAnnouncementsChanged', value: { studioId: 's' } } }));
  await vi.waitFor(() => expect(client.getQueryState(['studio-easel', 's'])?.isInvalidated).toBe(true));
  expect(client.getQueryState(['studio-easel', 'other'])?.isInvalidated).toBe(false);
  status('open');
  await vi.waitFor(() => expect(client.getQueryState(['studio-easel', 'other'])?.isInvalidated).toBe(true));
  stop(); client.clear();
});

it('cancels a read started before a takedown so its late response cannot restore the notice', async () => {
  const { QueryObserver } = await import('@tanstack/react-query');
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  let resolveOld: (value: { notices: string[] }) => void = () => {};
  const old = new Promise<{ notices: string[] }>(resolve => { resolveOld = resolve; });
  let reads = 0;
  const observer = new QueryObserver(client, {
    queryKey: ['studio-easel', 's'],
    queryFn: () => ++reads === 1 ? old : Promise.resolve({ notices: [] as string[] }),
  });
  const unsubscribe = observer.subscribe(() => {});
  let receive: Parameters<SocketClient['onMessage']>[0] = () => {};
  const stop = bindEaselSession(client, { onMessage: fn => { receive = fn; return () => {}; }, onStatus: () => () => {} });
  expect(reads).toBe(1);
  receive(create(ServerMessageSchema, { body: { case: 'studioAnnouncementsChanged', value: { studioId: 's' } } }));
  await vi.waitFor(() => expect(client.getQueryData(['studio-easel', 's'])).toEqual({ notices: [] }));
  resolveOld({ notices: ['taken down'] });
  await old;
  await Promise.resolve();
  expect(reads).toBe(2);
  expect(client.getQueryData(['studio-easel', 's'])).toEqual({ notices: [] });
  stop(); unsubscribe(); client.clear();
});


it('invalidates both active easels in one batch and deduplicates ids', async () => {
  const { QueryObserver } = await import('@tanstack/react-query');
  const client = new QueryClient();
  const loads = { a: vi.fn(async () => ({})), b: vi.fn(async () => ({})), other: vi.fn(async () => ({})) };
  const unsubscribes = Object.entries(loads).map(([id, load]) => new QueryObserver(client, {
    queryKey: ['studio-easel', id], queryFn: load, initialData: {}, staleTime: Infinity,
  }).subscribe(() => {}));
  let receive: Parameters<SocketClient['onMessage']>[0] = () => {};
  const stop = bindEaselSession(client, { onMessage: fn => { receive = fn; return () => {}; }, onStatus: () => () => {} });
  receive(create(ServerMessageSchema, { body: { case: 'studioAnnouncementsChanged', value: { studioIds: ['a', 'b', 'a'] } } }));
  await vi.waitFor(() => { expect(loads.a).toHaveBeenCalledOnce(); expect(loads.b).toHaveBeenCalledOnce(); });
  expect(loads.other).not.toHaveBeenCalled();
  stop(); unsubscribes.forEach(unsubscribe => unsubscribe()); client.clear();
});
