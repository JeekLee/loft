// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { useConnectionStore } from '@/entities/connection';
import { gatheringApi, gatheringKeys, refreshGatherings, type Gathering, type GatheringDetail } from '@/entities/gathering';
import { createWorld, WorldProvider } from '@/entities/world';
import { activeWindowStore } from '@/features/game-shell';
import { ApiError } from '@/shared/api/http';
import { features } from '@/shared/config/features';
import { GatheringInviteCard } from './GatheringInviteCard';
const BODY = '보낼 때 제목';
const NOW = Date.parse('2026-11-19T12:30:00Z');
const item: Gathering = { id: 'g1', title: '새벽 어쿠스틱 라이브', description: '직접 만든 곡을 불러요.', kind: 'PERFORMANCE', venue: { kind: 'STUDIO', studioId: 'studio-1', studioKind: 'ALLOCATED', floor: 3, slot: 2, name: '비밀 작업실' }, startsAt: '2026-11-19T13:00:00Z', endsAt: '2026-11-19T14:00:00Z', scheduledEndsAt: '2026-11-19T14:00:00Z', state: 'SCHEDULED', version: 1, cancelReason: null, ownerIsFriend: false };
let client: QueryClient;
function setup(value: GatheringDetail | Promise<GatheringDetail> = item, body = '보낼 때 제목', copies = 1) {
  const load = vi.spyOn(gatheringApi, 'detail').mockResolvedValue(value as GatheringDetail);
  const world = createWorld({ now: () => Date.now() });
  const visit = vi.spyOn(world, 'visitGatheringStudio').mockReturnValue(true);
  const wrapper = ({ children }: { children: React.ReactNode }) => <QueryClientProvider client={client}><WorldProvider world={world}>{children}</WorldProvider></QueryClientProvider>;
  const view = render(<>{Array.from({ length: copies }, (_, i) => <GatheringInviteCard key={i} gatheringId={item.id} body={body} />)}</>, { wrapper });
  return { ...view, load, visit, wrapper };
}
beforeEach(() => { client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } }); vi.spyOn(Date, 'now').mockReturnValue(NOW); useConnectionStore.setState({ clockOffsetMs: 0 }); activeWindowStore.setState({ active: null }); });
afterEach(() => { cleanup(); client.clear(); vi.restoreAllMocks(); vi.useRealTimers(); Object.assign(features, { studioEvents: true }); });
it('scheduled: renders current detail, kind, place and opens board focused on the event', async () => {
  setup(); await screen.findByText(item.title); expect(screen.getByText(/3층 2번/).textContent).toContain('비밀 작업실'); expect(screen.getByText(item.description)).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: '이벤트 보기 ›' })); expect(activeWindowStore.getState().active).toEqual({ kind: 'board', tab: 'gatherings', focusGatheringId: 'g1' });
});
it('live studio visits; live hall opens board', async () => {
  const live = { ...item, startsAt: '2026-11-19T12:00:00Z', state: 'LIVE' as const };
  const view = setup(live); fireEvent.click(await screen.findByRole('button', { name: '이벤트 보기 ›' })); expect(view.visit).toHaveBeenCalledWith('g1');
  await act(async () => { client.setQueryData(gatheringKeys.detail('g1'), { ...live, venue: { ...live.venue, kind: 'HALL' } }); });
  await screen.findByText(/1층 홀/); fireEvent.click(screen.getByRole('button', { name: '이벤트 보기 ›' })); expect(activeWindowStore.getState().active?.kind).toBe('board'); expect(view.visit).toHaveBeenCalledTimes(1);
});
it.each(['OWNER', 'STUDIO_CLOSED', 'OWNER_DELETED'] as const)('cancelled %s keeps title and time but removes description, place and action', async cancelReason => {
  setup({ ...item, state: 'CANCELLED', cancelReason }); await screen.findByText('취소됐어요'); expect(screen.getByText(item.title)).toBeTruthy(); expect(screen.queryByText(item.description)).toBeNull(); expect(screen.queryByRole('button')).toBeNull();
});
it('a takedown replaces a previously cached title without displaying its body snapshot', async () => {
  const view = setup(); await screen.findByText(item.title);
  view.load.mockResolvedValue({ id: 'g1', state: 'CANCELLED', takenDown: true }); await act(async () => { await refreshGatherings(client); });
  await screen.findByText('취소됐어요'); expect(screen.queryByText(item.title)).toBeNull(); expect(screen.queryByText('보낼 때 제목')).toBeNull(); expect(screen.queryByRole('button')).toBeNull();
});
it('empty redacted body suppresses a full cached gathering and makes no request', () => {
  client.setQueryData(gatheringKeys.detail('g1'), item); const { load } = setup(item, ''); expect(screen.getByText('취소됐어요')).toBeTruthy(); expect(screen.queryByText(item.title)).toBeNull(); expect(load).not.toHaveBeenCalled();
});
it('ended readable gathering keeps title without an action', async () => {
  setup({ ...item, startsAt: '2026-11-19T10:00:00Z', endsAt: '2026-11-19T11:00:00Z', state: 'ENDED' }); await screen.findByText('끝났어요'); expect(screen.getByText(item.title)).toBeTruthy(); expect(screen.queryByRole('button')).toBeNull();
});
it.each([404, 500])('unreadable %s is neutral even with cached title and retries only on reopening', async status => {
  const view = setup(); await screen.findByText(item.title); view.load.mockRejectedValue(new ApiError(status, 'GTH-009'));
  await act(async () => { await refreshGatherings(client); }); await screen.findByText('끝났어요'); expect(screen.queryByText(item.title)).toBeNull(); expect(screen.queryByText('보낼 때 제목')).toBeNull(); expect(screen.queryByRole('button')).toBeNull();
  const calls = view.load.mock.calls.length; view.unmount(); render(<GatheringInviteCard gatheringId={item.id} body={BODY} />, { wrapper: view.wrapper }); await waitFor(() => expect(view.load.mock.calls.length).toBe(calls + 1));
});
it('loading shows compact placeholders, deduplicating requests for the same id', async () => {
  let resolve!: (value: GatheringDetail) => void; const pending = new Promise<GatheringDetail>(r => { resolve = r; });
  const { load } = setup(pending, '제목', 2); expect(screen.getAllByRole('status')).toHaveLength(2); expect(screen.queryByText(item.title)).toBeNull(); expect(load).toHaveBeenCalledTimes(1);
  await act(async () => { resolve(item); }); expect(await screen.findAllByText(item.title)).toHaveLength(2);
});
it('uses server offset and refetches on start then end boundaries with a fake clock', async () => {
  vi.useFakeTimers(); vi.spyOn(Date, 'now').mockRestore(); vi.setSystemTime(new Date('2026-11-19T11:59:50Z')); useConnectionStore.setState({ clockOffsetMs: 3_600_000 });
  const { load } = setup(); await act(async () => { await vi.advanceTimersByTimeAsync(1); }); expect(load).toHaveBeenCalledTimes(1);
  await act(async () => { await vi.advanceTimersByTimeAsync(10_000); }); expect(load).toHaveBeenCalledTimes(2); expect(document.querySelector('[data-invite-state="LIVE"]')).toBeTruthy();
  await act(async () => { await vi.advanceTimersByTimeAsync(3_600_000); }); expect(load).toHaveBeenCalledTimes(3); expect(screen.getByText('끝났어요')).toBeTruthy();
});

it.each([-300_000, 300_000])('bounds reads with server offset %i when stale responses retain SCHEDULED across both boundaries', async offset => {
  vi.useFakeTimers(); vi.spyOn(Date, 'now').mockRestore();
  const serverBeforeStart = Date.parse(item.startsAt) - 10_000;
  vi.setSystemTime(serverBeforeStart - offset);
  useConnectionStore.setState({ clockOffsetMs: offset });
  // Every read deliberately returns the exact same SCHEDULED payload: the adjusted clock, rather than
  // a new server state value or object reference, must advance the card and retire each due boundary.
  const { load } = setup();
  await act(async () => { await vi.advanceTimersByTimeAsync(1); });
  expect(load).toHaveBeenCalledTimes(1);
  expect(document.querySelector('[data-invite-state="SCHEDULED"]')).toBeTruthy();
  await act(async () => { await vi.advanceTimersByTimeAsync(10_000); });
  expect(load).toHaveBeenCalledTimes(2);
  expect(document.querySelector('[data-invite-state="LIVE"]')).toBeTruthy();
  await act(async () => { await vi.advanceTimersByTimeAsync(3_600_000); });
  expect(load).toHaveBeenCalledTimes(3);
  expect(screen.getByText('끝났어요')).toBeTruthy();
  await act(async () => { await vi.advanceTimersByTimeAsync(60_000); });
  expect(load).toHaveBeenCalledTimes(3);
});

it('waits through the JavaScript timer cap for a start thirty days away', async () => {
  vi.useFakeTimers(); vi.spyOn(Date, 'now').mockRestore();
  const untilStart = 30 * 86_400_000;
  vi.setSystemTime(Date.parse(item.startsAt) - untilStart);
  const { load } = setup();
  await act(async () => { await vi.advanceTimersByTimeAsync(1); });
  expect(load).toHaveBeenCalledTimes(1);
  await act(async () => { await vi.advanceTimersByTimeAsync(2_147_483_647); });
  expect(load).toHaveBeenCalledTimes(1);
  expect(document.querySelector('[data-invite-state="SCHEDULED"]')).toBeTruthy();
  await act(async () => { await vi.advanceTimersByTimeAsync(untilStart - 2_147_483_647); });
  expect(load).toHaveBeenCalledTimes(2);
  expect(document.querySelector('[data-invite-state="LIVE"]')).toBeTruthy();
});

it('only fetches and schedules boundaries while intersecting the thread viewport', async () => {
  let notify!: IntersectionObserverCallback;
  const observe = vi.fn(), disconnect = vi.fn();
  vi.stubGlobal('IntersectionObserver', class { constructor(callback: IntersectionObserverCallback) { notify = callback; } observe = observe; disconnect = disconnect; });
  try {
    vi.useFakeTimers(); vi.spyOn(Date, 'now').mockRestore(); vi.setSystemTime(Date.parse(item.startsAt) - 10_000);
    const { load } = setup(); await act(async () => { await vi.advanceTimersByTimeAsync(1); }); expect(load).not.toHaveBeenCalled();
    const intersect = async (visible: boolean) => act(async () => { notify((visible ? [{ isIntersecting: true }] : [{ isIntersecting: true }, { isIntersecting: false }]) as IntersectionObserverEntry[], {} as IntersectionObserver); await vi.advanceTimersByTimeAsync(1); });
    await intersect(true); expect(load).toHaveBeenCalledTimes(1);
    await intersect(false); await act(async () => { await refreshGatherings(client); await vi.advanceTimersByTimeAsync(20_000); }); expect(load).toHaveBeenCalledTimes(1);
    await intersect(true); expect(load).toHaveBeenCalledTimes(2); expect(document.querySelector('[data-invite-state="LIVE"]')).toBeTruthy();
  } finally { vi.unstubAllGlobals(); }
});
