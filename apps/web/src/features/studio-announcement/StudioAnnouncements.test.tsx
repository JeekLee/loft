// @vitest-environment jsdom
import { StudioKind } from '@loft/protocol';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { http, HttpResponse } from 'msw';
import { setupServer } from 'msw/node';

import { createWorld, WorldProvider } from '@/entities/world';
import { announcementKeys, type AnnouncementVisitor } from '@/entities/studio-announcement';
import { features } from '@/shared/config/features';
import { worldMessages as m } from '@/shared/api/mocks';
import { StudioAnnouncements } from './StudioAnnouncements';
import { DISMISSED_STORAGE_KEY } from './dismissed';

vi.mock('@/shared/lib/telemetry', () => ({ recordClientEvent: vi.fn() }));
const server = setupServer();
const room = { studioId: 's', name: '밤 작업실', ownerUserId: 'owner', kind: StudioKind.ALLOCATED, announcementsRevision: 1n };
const notice = (id: string, title: string, version = 1) => ({ id, title, version, body: '<b>내용</b>\n다음 줄', startDate: '2026-11-11', endDate: null, pinned: id === 'a', state: 'ACTIVE' as const, endedAt: null });
let response: AnnouncementVisitor;
let requests = 0;
let time: number;
const now = () => time;
beforeEach(() => {
  time = Date.parse('2026-11-11T12:00:00Z');
  localStorage.clear(); requests = 0; Object.assign(features, { studioNotices: true });
  response = { items: [notice('a', '첫 공지'), notice('b', '둘째 공지')], revision: 1, nextChangeAt: null };
  server.use(http.get('/api/studios/:id/announcements', () => { requests++; return HttpResponse.json(response); }));
  server.listen({ onUnhandledRequest: 'error' });
});
afterEach(() => { cleanup(); server.close(); server.resetHandlers(); vi.restoreAllMocks(); });
function setup(initial = false, owner = false) {
  const world = createWorld({ now });
  world.connected(() => {});
  world.receive(m.snapshot({ presences: [], selfUserId: owner ? 'owner' : 'guest', studio: initial ? room : undefined, seq: 1 }));
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><WorldProvider world={world}><StudioAnnouncements now={now} /></WorldProvider></QueryClientProvider>);
  const resume = () => act(() => world.receive(m.studioEntered({ presences: [], studio: room, selfUserId: owner ? 'owner' : 'guest', seq: 1 })));
  const enter = () => { act(() => { world.enterStudio(room.studioId); }); resume(); };
  const exit = () => act(() => world.store.setState({ studio: null }));
  return { world, client, enter, resume, exit };
}
const dialog = () => screen.queryByRole('dialog', { name: '밤 작업실 공지' });
it('opens only on entry, persists ticks on confirmation and shows all from the strip', async () => {
  const { enter, exit, world } = setup();
  enter();
  await waitFor(() => expect(dialog()).not.toBeNull());
  expect(within(dialog()!).getAllByText('<b>내용</b> 다음 줄')[0]!.querySelector('b')).toBeNull();
  const cards = within(dialog()!).getAllByRole('article');
  fireEvent.click(within(cards[0]!).getByRole('checkbox'));
  fireEvent.click(within(dialog()!).getByRole('button', { name: '확인' }));
  expect(JSON.parse(localStorage.getItem(DISMISSED_STORAGE_KEY)!)).toHaveProperty('a:1');
  expect(screen.getByText('외 1개 ›')).toBeTruthy();
  exit(); enter();
  await waitFor(() => expect(dialog()).not.toBeNull());
  expect(within(dialog()!).queryByText('첫 공지')).toBeNull();
  expect(within(dialog()!).getByText('둘째 공지')).toBeTruthy();
  fireEvent.keyDown(document, { key: 'Escape' });
  await waitFor(() => expect(dialog()).toBeNull());
  fireEvent.click(screen.getByRole('button', { name: /공지 ·/ }));
  expect(within(dialog()!).getAllByRole('article')).toHaveLength(2);
  world.dispose();
});
it('does not open for snapshots, reconnects, redesigns or owner entry; owners retain strip access', async () => {
  const { world, enter } = setup(true, true);
  await screen.findByText('첫 공지');
  expect(dialog()).toBeNull();
  act(() => world.receive(m.snapshot({ presences: [], studio: room, selfUserId: 'owner', seq: 2 })));
  enter();
  await waitFor(() => expect(requests).toBeGreaterThan(0));
  expect(dialog()).toBeNull();
  act(() => world.receive(m.studioRedesigned({ presences: [], studio: room, selfUserId: 'owner', seq: 3 })));
  expect(dialog()).toBeNull();
  fireEvent.click(screen.getByRole('button', { name: /공지 ·/ }));
  expect(dialog()).not.toBeNull();
  world.dispose();
});
it('refetches revision updates without opening, follows edits and removals while open', async () => {
  const { world } = setup(true);
  await screen.findByText('첫 공지');
  response = { ...response, items: [notice('a', '고친 공지', 2)] };
  act(() => world.receive(m.studioUpdated({ studioId: 's', seq: 2 }, { ...room, announcementsRevision: 2n })));
  await screen.findByText('고친 공지');
  expect(dialog()).toBeNull();
  expect(screen.queryByText('외 0개 ›')).toBeNull();
  fireEvent.click(screen.getByRole('button', { name: /공지 ·/ }));
  fireEvent.click(within(dialog()!).getByRole('checkbox'));
  response = { ...response, items: [notice('a', '다시 고친 공지', 3)] };
  act(() => world.receive(m.studioUpdated({ studioId: 's', seq: 3 }, { ...room, announcementsRevision: 3n })));
  await waitFor(() => expect(within(dialog()!).getByText('다시 고친 공지')).toBeTruthy());
  expect((within(dialog()!).getByRole('checkbox') as HTMLInputElement).checked).toBe(false);
  response = { ...response, items: [] };
  act(() => world.receive(m.studioUpdated({ studioId: 's', seq: 4 }, { ...room, announcementsRevision: 4n })));
  await waitFor(() => expect(dialog()).toBeNull());
  expect(JSON.parse(localStorage.getItem(DISMISSED_STORAGE_KEY)!)).toHaveProperty('a:2');
  expect(screen.queryByRole('button', { name: /공지 ·/ })).toBeNull();
  world.dispose();
});
it('re-shows a new version, and ticks save on the close button', async () => {
  localStorage.setItem(DISMISSED_STORAGE_KEY, JSON.stringify({ 'a:1': now() + 100000 }));
  response.items = [notice('a', '새 버전', 2)];
  const { world, enter } = setup(); enter();
  await waitFor(() => expect(dialog()).not.toBeNull());
  fireEvent.click(within(dialog()!).getByRole('checkbox'));
  fireEvent.click(within(dialog()!).getByRole('button', { name: '닫기' }));
  expect(JSON.parse(localStorage.getItem(DISMISSED_STORAGE_KEY)!)).toHaveProperty('a:2');
  world.dispose();
});
it('ignores entry responses after exit', async () => {
  let release!: () => void;
  server.use(http.get('/api/studios/:id/announcements', async () => { await new Promise<void>(resolve => { release = resolve; }); return HttpResponse.json(response); }));
  const { world, enter, exit } = setup(); enter();
  await waitFor(() => expect(release).toBeDefined());
  exit(); await act(async () => { release(); });
  expect(dialog()).toBeNull();
  world.dispose();
});
it('flag off has no fetch, strip or popup even on entry', async () => {
  Object.assign(features, { studioNotices: false });
  const { world, enter, client } = setup(true); enter();
  await act(async () => { await Promise.resolve(); });
  expect(requests).toBe(0);
  expect(dialog()).toBeNull();
  expect(screen.queryByRole('button')).toBeNull();
  expect(client.getQueryData(announcementKeys.visitor('s'))).toBeUndefined();
  world.dispose();
});
it('scheduled refetch updates the strip without opening and clears its timer on exit', async () => {
  response.nextChangeAt = new Date(now() + 20000).toISOString();
  const { world, exit } = setup(true);
  await screen.findByText('첫 공지');
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
  try {
    // Re-arm the timer under the fake clock with a changed deadline.
    response = { ...response, nextChangeAt: new Date(now() + 30000).toISOString() };
    act(() => world.receive(m.studioUpdated({ studioId: 's', seq: 2 }, { ...room, announcementsRevision: 2n })));
    await act(async () => { await vi.advanceTimersByTimeAsync(100); });
    response = { ...response, items: [notice('a', '예약 게시')], nextChangeAt: null };
    await act(async () => { await vi.advanceTimersByTimeAsync(35000); });
    expect(screen.getByText('예약 게시')).toBeTruthy();
    expect(dialog()).toBeNull();
    exit();
    const count = requests;
    await act(async () => { await vi.advanceTimersByTimeAsync(86400000); });
    expect(requests).toBe(count);
  } finally { vi.useRealTimers(); world.dispose(); }
});
it('blocked browser storage keeps showing the same notices on re-entry', async () => {
  vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => { throw new Error('blocked'); });
  vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new Error('blocked'); });
  const { world, enter, exit } = setup(); enter();
  await waitFor(() => expect(dialog()).not.toBeNull());
  fireEvent.click(within(dialog()!).getAllByRole('checkbox')[0]!);
  fireEvent.keyDown(document, { key: 'Escape' });
  exit(); enter();
  await waitFor(() => expect(dialog()).not.toBeNull());
  expect(within(dialog()!).getAllByRole('article')).toHaveLength(2);
  world.dispose();
});
it('no popup remains when every entry notice is dismissed or the server list is empty', async () => {
  localStorage.setItem(DISMISSED_STORAGE_KEY, JSON.stringify({ 'a:1': now() + 100000, 'b:1': now() + 100000 }));
  const { world, enter, exit } = setup(); enter();
  await screen.findByText('첫 공지');
  await act(async () => { await Promise.resolve(); });
  expect(dialog()).toBeNull();
  response = { ...response, items: [] };
  exit(); enter();
  await waitFor(() => expect(screen.queryByRole('button')).toBeNull());
  expect(dialog()).toBeNull();
  world.dispose();
});
it('snapshot revision changes refetch without opening a reconnect popup', async () => {
  const { world } = setup(true);
  await screen.findByText('첫 공지');
  response = { ...response, items: [notice('a', '스냅숏 갱신')] };
  act(() => world.receive(m.snapshot({ presences: [], studio: { ...room, announcementsRevision: 9n }, selfUserId: 'guest', seq: 9 })));
  await screen.findByText('스냅숏 갱신');
  expect(dialog()).toBeNull();
  world.dispose();
});
it('caps distant scheduled refetches at one day and cancels the timer on a studio change', async () => {
  response.nextChangeAt = new Date(now() + 20 * 86400000).toISOString();
  const timer = vi.spyOn(window, 'setTimeout');
  const clear = vi.spyOn(window, 'clearTimeout');
  const { world } = setup(true);
  await screen.findByText('첫 공지');
  const deadline = timer.mock.calls.findIndex(([, delay]) => delay === 86400000);
  expect(deadline).toBeGreaterThanOrEqual(0);
  const handle = timer.mock.results[deadline]!.value;
  act(() => world.store.setState({ studio: { ...world.store.getState().studio!, studioId: 'another' } }));
  expect(clear).toHaveBeenCalledWith(handle);
  world.dispose();
});
it('refetches on window focus without re-opening the popup', async () => {
  const { world } = setup(true);
  await screen.findByText('첫 공지');
  response = { ...response, items: [notice('a', '포커스 갱신')] };
  fireEvent.focus(window);
  await screen.findByText('포커스 갱신');
  expect(dialog()).toBeNull();
  world.dispose();
});
it('a visitor relayout and movement never open an entry popup', async () => {
  const { world } = setup(true);
  await screen.findByText('첫 공지');
  act(() => world.receive(m.studioRedesigned({ presences: [{ userId: 'guest' }], studio: room, selfUserId: 'guest', seq: 2 })));
  act(() => world.sendMove({ x: 210, y: 112, facing: 1, moving: true }));
  await act(async () => { await Promise.resolve(); });
  expect(dialog()).toBeNull();
  world.dispose();
});

it.each(['Escape', 'backdrop'])('persists the shown version on %s close at the injected close time', async method => {
  const { world, enter } = setup(); enter();
  await waitFor(() => expect(dialog()).not.toBeNull());
  fireEvent.click(within(dialog()!).getAllByRole('checkbox')[0]!);
  time += 60000;
  if (method === 'Escape') fireEvent.keyDown(document, { key: 'Escape' });
  else fireEvent.mouseDown(screen.getByTestId('modal-backdrop'));
  await waitFor(() => expect(dialog()).toBeNull());
  expect(JSON.parse(localStorage.getItem(DISMISSED_STORAGE_KEY)!)).toEqual({ 'a:1': now() + 7 * 86400000 });
  world.dispose();
});

it('loads the strip on a guest resume StudioEntered without opening a popup', async () => {
  const { world, resume } = setup();
  expect(world.store.getState().entry).toBeNull();
  resume();
  await screen.findByText('첫 공지');
  expect(requests).toBeGreaterThan(0);
  expect(screen.getByRole('button', { name: /공지 ·/ })).toBeTruthy();
  expect(dialog()).toBeNull();
  world.dispose();
});

it('owner teleport into own studio never opens an announcement popup', async () => {
  const { world, resume } = setup(false, true);
  act(() => { expect(world.visitOwnStudio()).toBe(true); });
  resume();
  await screen.findByText('첫 공지');
  expect(requests).toBeGreaterThan(0);
  expect(dialog()).toBeNull();
  world.dispose();
});
