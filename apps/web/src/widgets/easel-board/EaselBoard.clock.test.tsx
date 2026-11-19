// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import { http } from '@/shared/api/http';
import { activeWindowStore, openEasel } from '@/features/game-shell';
import { EaselBoard } from './EaselBoard';

vi.mock('@/entities/world', async () => {
  const { createStore } = await import('zustand');
  const world = { useDoor: vi.fn(), onStudioEntered: () => () => {}, store: createStore(() => ({ floor: { floorId: '2', number: 2 }, slots: {} })) };
  return { useWorld: () => world };
});
const now = () => Date.now();
const start = Date.parse('2026-11-19T12:00:00Z');
const boundary = start + 60_000;
const announcement = { id: 'notice', title: '만료 전 공지', body: '본문', startDate: '2026-11-19', endDate: '2026-11-19', pinned: false, version: 0, state: 'ACTIVE' as const, endedAt: null };
const response = { studioId: 's', name: '작업실', floor: 2, slot: 1, intro: null, owner: { userId: 'u', displayName: '루나', tag: '1234' }, photoVersion: 0 };
const clients: QueryClient[] = [];
afterEach(() => { cleanup(); activeWindowStore.setState({ active: null }); clients.splice(0).forEach(client => client.clear()); vi.useRealTimers(); vi.restoreAllMocks(); });
const advance = (ms: number) => act(async () => { await vi.advanceTimersByTimeAsync(ms); });
function mount() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } });
  clients.push(client); openEasel('s', 1);
  render(<QueryClientProvider client={client}><EaselBoard now={now} /></QueryClientProvider>);
}
it.each([300_000, -300_000])('uses the response-relative boundary with client skew %i ms', async skew => {
  vi.useFakeTimers(); vi.setSystemTime(start + skew);
  const reads: number[] = [];
  vi.spyOn(http, 'get').mockImplementation(async url => {
    const server = now() - skew;
    if (!url.endsWith('/easel')) return { items: [], serverNow: new Date(server).toISOString(), nextChangeAt: null } as never;
    reads.push(server);
    return { ...response, serverNow: new Date(server).toISOString(), nextChangeAt: server < boundary ? new Date(boundary).toISOString() : null, announcements: server < boundary ? [announcement] : [] } as never;
  });
  mount(); await advance(1);
  fireEvent.click(screen.getByRole('tab', { name: '공지' }));
  expect(screen.getByText(announcement.title)).not.toBeNull();
  await advance(199);
  expect(reads.length).toBeLessThanOrEqual(2);
  expect(reads).toEqual([start]);
  await advance(59_799);
  expect(reads).toEqual([start]);
  expect(screen.getByText(announcement.title)).not.toBeNull();
  await advance(1);
  expect(reads).toEqual([start, boundary]);
  await advance(1);
  expect(screen.queryByText(announcement.title)).toBeNull();
  expect(screen.getByText('공지가 없어요')).not.toBeNull();
  await advance(60_000);
  expect(reads).toHaveLength(2);
});
it('does not rearm a response whose unchanged boundary is already due on the server', async () => {
  vi.useFakeTimers(); vi.setSystemTime(start + 300_000);
  let reads = 0;
  vi.spyOn(http, 'get').mockImplementation(async url => {
    if (!url.endsWith('/easel')) return { items: [], serverNow: new Date(start).toISOString(), nextChangeAt: null } as never;
    reads++;
    return { ...response, serverNow: new Date(start).toISOString(), nextChangeAt: new Date(start).toISOString(), announcements: [] } as never;
  });
  mount(); await advance(200);
  expect(reads).toBe(1);
  await advance(60_000);
  expect(reads).toBe(1);
});
it.each([undefined, 'invalid'])('leaves the timer unarmed with unavailable server time (%s)', async serverNow => {
  vi.useFakeTimers(); vi.setSystemTime(start + 300_000);
  let reads = 0;
  vi.spyOn(http, 'get').mockImplementation(async url => {
    if (!url.endsWith('/easel')) return { items: [], serverNow: new Date(start).toISOString(), nextChangeAt: null } as never;
    reads++;
    return { ...response, serverNow, nextChangeAt: new Date(boundary).toISOString(), announcements: [] } as never;
  });
  mount(); await advance(60_000);
  expect(reads).toBe(1);
  expect(screen.getByRole('heading', { name: '작업실' })).not.toBeNull();
});
