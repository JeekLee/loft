// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, renderHook } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import { gatheringKeys } from './api';
import { deriveGatheringState } from './model';
import { useGatheringQuery } from './queries';
afterEach(() => { cleanup(); vi.useRealTimers(); });
it('keeps HTTP server offset in cached data and refetches an open query on its boundary', async () => {
  vi.useFakeTimers(); vi.setSystemTime(new Date('2026-11-19T10:59:50Z'));
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } });
  const now = () => new Date().getTime();
  const item = { state: 'SCHEDULED' as const, startsAt: '2026-11-19T12:00:00Z', endsAt: '2026-11-19T13:00:00Z' };
  const load = vi.fn(async () => ({ items: [item], serverNow: new Date(now() + 3_600_000).toISOString(), nextChangeAt: now() < Date.parse('2026-11-19T11:00:00Z') ? item.startsAt : item.endsAt }));
  const hook = renderHook(() => useGatheringQuery(gatheringKeys.all, load, true, now), { wrapper: ({ children }) => <QueryClientProvider client={client}>{children}</QueryClientProvider> });
  await act(async () => { await vi.advanceTimersByTimeAsync(1); });
  expect(hook.result.current.data?.clockOffset).toBe(3_600_000);
  expect(deriveGatheringState(item, now(), hook.result.current.data?.clockOffset)).toBe('SCHEDULED');
  await act(async () => { await vi.advanceTimersByTimeAsync(10_000); });
  expect(load).toHaveBeenCalledTimes(2);
  expect(deriveGatheringState(item, now(), hook.result.current.data?.clockOffset)).toBe('LIVE');
  hook.unmount(); await vi.advanceTimersByTimeAsync(3_600_000); expect(load).toHaveBeenCalledTimes(2);
  client.clear();
});
