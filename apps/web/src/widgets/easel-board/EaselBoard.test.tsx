// @vitest-environment jsdom
import { render, screen, act, cleanup, fireEvent } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { afterEach, expect, it, vi } from 'vitest';
import { createStore } from 'zustand';
import { features } from '@/shared/config/features';
import type { Gathering } from '@/entities/gathering';
import { EaselBoard } from './EaselBoard';
import { activeWindowStore, openEasel } from '@/features/game-shell';
const useDoor = vi.fn();
vi.mock('@/entities/world', () => ({ useWorld: () => ({ useDoor, onStudioEntered: () => () => {}, store: createStore(() => ({ floor: { number: 2 }, slots: {} })) }) }));
const response = { serverNow: new Date().toISOString(), studioId: 's', name: '작업실', floor: 2, slot: 1, intro: '같이 곡을 만들어요' as string | null, owner: { userId: 'u', displayName: '루나', tag: '1234' }, photoVersion: 1, announcements: [], nextChangeAt: null as string | null };
let data = { ...response };
let reads = 0;
let items: Gathering[] = [];
vi.mock('@/shared/api/http', () => ({ http: { get: (url: string) => { if (url.endsWith('/easel')) { reads++; return Promise.resolve(data); } return Promise.resolve({ items, serverNow: new Date().toISOString(), nextChangeAt: null }); } } }));
afterEach(() => { cleanup(); activeWindowStore.setState({ active: null }); vi.useRealTimers(); data = { ...response }; reads = 0; items = []; useDoor.mockClear(); });
function mount() { openEasel('s', 1); return render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><EaselBoard /></QueryClientProvider>); }
it('shows intro and photo reporting, and switches to the active announcement list', async () => {
  mount();
  expect(await screen.findByText(data.intro!)).not.toBeNull();
  expect(screen.getByText('작업실 소개 · 주인 루나#1234')).not.toBeNull();
  expect(screen.getByRole('button', { name: '문 사진 신고' })).not.toBeNull();
  expect(screen.getByRole('img', { name: '문 사진 미리보기' }).getAttribute('src')).toBe('/api/studios/s/door-photo?v=1');
  expect(screen.getByText('이벤트가 없어요')).not.toBeNull();
  fireEvent.click(screen.getByRole('tab', { name: '공지' }));
  expect(screen.getByText('공지가 없어요')).not.toBeNull();
});
it.each([0, 1])('omits an absent intro but retains reporting only with a photo (%i)', async photoVersion => {
  data = { ...response, intro: null, photoVersion };
  mount(); await screen.findByRole('heading', { name: '작업실' });
  expect(screen.queryByText(/작업실 소개 · 주인/)).toBeNull();
  expect(!!screen.queryByRole('button', { name: '문 사진 신고' })).toBe(photoVersion > 0);
  expect(!!screen.queryByRole('img', { name: '문 사진 미리보기' })).toBe(photoVersion > 0);
});
it('refetches at nextChangeAt with a fake clock', async () => {
  vi.useFakeTimers({ toFake: ['Date', 'setTimeout', 'clearTimeout'] });
  vi.setSystemTime(new Date('2026-11-19T12:00:00Z'));
  data.serverNow = new Date().toISOString();
  data.nextChangeAt = '2026-11-19T12:00:10Z';
  mount();
  await act(async () => { await vi.advanceTimersByTimeAsync(1); });
  expect(reads).toBe(1);
  data = { ...data, nextChangeAt: null };
  await act(async () => { await vi.advanceTimersByTimeAsync(10000); });
  expect(reads).toBe(2);
});

it('shows the LIVE action and uses the ordinary door entry target', async () => {
  const now = Date.now();
  items = [{ id: 'live', title: '라이브', description: '', kind: 'PERFORMANCE', state: 'LIVE', startsAt: new Date(now - 1000).toISOString(), endsAt: new Date(now + 3600000).toISOString(), scheduledEndsAt: new Date(now + 3600000).toISOString(), cancelReason: null, version: 0, ownerIsFriend: false, venue: { kind: 'STUDIO', studioId: 's', studioKind: 'ALLOCATED', floor: 2, slot: 1, name: '작업실' } }];
  mount();
  fireEvent.click(await screen.findByRole('button', { name: '작업실로 들어가기' }));
  expect(useDoor).toHaveBeenCalledExactlyOnceWith('studio:1');
});

it('keeps the intro without a photo and has no report action', async () => {
  data.photoVersion = 0;
  mount();
  expect(await screen.findByText(data.intro!)).not.toBeNull();
  expect(screen.getByText('작업실 소개 · 주인 루나#1234')).not.toBeNull();
  expect(screen.queryByRole('button', { name: '문 사진 신고' })).toBeNull();
  expect(screen.queryByRole('img', { name: '문 사진 미리보기' })).toBeNull();
});
it('has no window or easel read when studio events are off', () => {
  const enabled = features.studioEvents;
  Object.assign(features, { studioEvents: false });
  try {
    mount();
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(reads).toBe(0);
  } finally { Object.assign(features, { studioEvents: enabled }); }
});
