// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { setupServer } from 'msw/node';
import { afterAll, afterEach, beforeAll, expect, it } from 'vitest';

import type { StudioAnnouncement } from '@/entities/studio-announcement';

import { AnnouncementManagement } from './index';
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(() => { cleanup(); server.resetHandlers(); });
afterAll(() => server.close());
const item: StudioAnnouncement = { id: 'one', title: '기존 공지', body: '<b>안녕</b>\n둘째 줄', startDate: '2026-11-11', endDate: null, pinned: true, state: 'ACTIVE', version: 3, endedAt: null };
const now = () => Date.parse('2026-11-11T03:00:00Z');
function setup(items = [item], ended: StudioAnnouncement[] = [], readOnly = false) {
  let reads = 0;
  server.use(http.get('*/api/me/studio/announcements', () => { reads++; return HttpResponse.json({ items, ended }); }));
  server.use(http.get('*/api/admin/studios/a/announcements', () => HttpResponse.json({ items, ended })));
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  const studioId = 'a';
  const mode = readOnly ? 'moderation' : 'owner';
  render(<QueryClientProvider client={client}><AnnouncementManagement studioId={studioId} mode={mode} now={now} /></QueryClientProvider>);
  return { reads: () => reads };
}
it('renders plain text and disables conflicting flags with their holder title; counts code points', async () => {
  setup(); await screen.findByText(item.title);
  fireEvent.click(screen.getByRole('button', { name: '+ 공지 쓰기' }));
  const dialog = screen.getByRole('dialog');
  expect((within(dialog).getByRole('checkbox', { name: /기간 없이/ }) as HTMLInputElement).disabled).toBe(true);
  expect((within(dialog).getByRole('checkbox', { name: /맨 위에/ }) as HTMLInputElement).disabled).toBe(true);
  expect(within(dialog).getAllByText(/지금은 '기존 공지'/)).toHaveLength(2);
  fireEvent.change(within(dialog).getByLabelText('제목'), { target: { value: '😀가' } });
  expect(within(dialog).getByText('2 / 40')).toBeTruthy();
  expect(document.querySelector('b')).toBeNull();
});
it('keeps its own flags editable and disables end date for open-ended notices', async () => {
  setup(); await screen.findByText(item.title);
  fireEvent.click(screen.getByRole('button', { name: '고치기' }));
  const dialog = screen.getByRole('dialog');
  expect((within(dialog).getByRole('checkbox', { name: /맨 위에/ }) as HTMLInputElement).disabled).toBe(false);
  expect((within(dialog).getByLabelText('끝일') as HTMLInputElement).disabled).toBe(true);
});
it('prefills reposts with today and the previous inclusive duration', async () => {
  setup([], [{ ...item, state: 'ENDED', startDate: '2026-10-01', endDate: '2026-10-03' }]);
  fireEvent.click(await screen.findByRole('button', { name: '지난 공지 1개 보기 ›' }));
  fireEvent.click(screen.getByRole('button', { name: '다시 걸기' }));
  expect((screen.getByLabelText('시작일') as HTMLInputElement).value).toBe('2026-11-11');
  expect((screen.getByLabelText('끝일') as HTMLInputElement).value).toBe('2026-11-13');
});
it('refetches and closes stale editor with the Korean conflict message', async () => {
  const mock = setup(); await screen.findByText(item.title);
  server.use(http.put('*/api/me/studio/announcements/one', () => HttpResponse.json({ code: 'STU-039' }, { status: 409 })));
  fireEvent.click(screen.getByRole('button', { name: '고치기' }));
  fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '고치기' }));
  await screen.findByText('다른 곳에서 고쳐졌어요. 다시 확인해 주세요.');
  expect(mock.reads()).toBeGreaterThan(1);
  expect(screen.queryByRole('dialog')).toBeNull();
});
it('disables creation at ten non-ended notices', async () => {
  setup(Array.from({ length: 10 }, (_, n) => ({ ...item, id: String(n) })));
  await screen.findByText('게시 중 10개 · 최대 10개');
  expect((screen.getByRole('button', { name: '+ 공지 쓰기' }) as HTMLButtonElement).disabled).toBe(true);
  expect(screen.getByText('공지는 최대 10개까지 걸 수 있어요. 기존 공지를 내려 주세요.')).toBeTruthy();
});
it('moderation permits only confirmed, versioned take-down and no edit/create/repost', async () => {
  setup([item], [], true); await screen.findByText(item.title);
  expect(screen.getByText('게시 중 1개', { exact: true })).toBeTruthy();
  expect(screen.queryByText(/최대 10개/)).toBeNull();
  let version: unknown;
  server.use(http.post('*/api/admin/studios/a/announcements/one/take-down', async ({ request }) => { version = await request.json(); return HttpResponse.json({ ...item, state: 'ENDED' }); }));
  expect(screen.queryByRole('button', { name: '고치기' })).toBeNull();
  expect(screen.queryByRole('button', { name: '+ 공지 쓰기' })).toBeNull();
  fireEvent.click(screen.getByRole('button', { name: '내리기' }));
  expect(version).toBeUndefined();
  fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '내리기' }));
  await screen.findByText('공지를 내렸어요.');
  expect(version).toEqual({ version: 3 });
});
it('does not submit invalid text or invalid periods and retains the draft', async () => {
  setup([]); await screen.findByText('공지 없음');
  let requests = 0;
  server.use(http.post('*/api/me/studio/announcements', () => { requests++; return HttpResponse.json(item); }));
  fireEvent.click(screen.getByRole('button', { name: '+ 공지 쓰기' }));
  fireEvent.click(screen.getByRole('button', { name: '올리기' }));
  await screen.findByText('제목은 한 줄로 1~40자, 내용은 300자까지 쓸 수 있어요.');
  fireEvent.change(screen.getByLabelText('제목'), { target: { value: '유지할 초안' } });
  fireEvent.change(screen.getByLabelText('끝일'), { target: { value: '2026-12-11' } });
  fireEvent.click(screen.getByRole('button', { name: '올리기' }));
  await screen.findByText('시작일은 오늘부터 60일 안으로, 끝일은 오늘 이후이면서 시작일부터 30일 안으로 골라 주세요.');
  expect(requests).toBe(0);
  expect((screen.getByLabelText('제목') as HTMLInputElement).value).toBe('유지할 초안');
});
it('lets a repost release its old flags when another notice holds them', async () => {
  setup([item], [{ ...item, id: 'old', title: '지난 고정 공지', state: 'ENDED' }]);
  fireEvent.click(await screen.findByRole('button', { name: '지난 공지 1개 보기 ›' }));
  fireEvent.click(screen.getByRole('button', { name: '다시 걸기' }));
  const checkbox = screen.getByRole('checkbox', { name: /맨 위에/ }) as HTMLInputElement;
  expect(checkbox.disabled).toBe(false);
  fireEvent.click(checkbox);
  expect(checkbox.checked).toBe(false);
  expect(checkbox.disabled).toBe(true);
});
