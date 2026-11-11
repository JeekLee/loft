// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { setupServer } from 'msw/node';
import { MemoryRouter } from 'react-router';
import { afterAll, afterEach, beforeAll, expect, it } from 'vitest';

import { createStudioAnnouncementMock } from '@/shared/api/mocks';

import { AdminPage } from './AdminPage';
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(() => { cleanup(); server.resetHandlers(); });
afterAll(() => server.close());
it('shows public summary active counts and editor; allocated rows open moderation only', async () => {
  const mock = createStudioAnnouncementMock({ studioId: 'allocated', items: [{ id: 'n', title: '분양 공지', body: '내용', startDate: '2026-11-11', endDate: null, pinned: false, state: 'ACTIVE', version: 1, endedAt: null }], publicStudios: [{ studioId: 'public-1', name: '공개 작업실 1' }] });
  server.use(...mock.handlers, http.get('*/api/admin/studio-applications', () => HttpResponse.json([])), http.get('*/api/admin/studios', () => HttpResponse.json([{ id: 'allocated', kind: 'ALLOCATED', name: '분양방', floor: 2, slot: 1, locked: false, owner: null, allocatedAt: null, doorPhotoVersion: 0, announcementCount: 1 }])));
  render(<MemoryRouter><QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><AdminPage /></QueryClientProvider></MemoryRouter>);
  fireEvent.click(screen.getByRole('tab', { name: '공개 작업실 공지' }));
  await screen.findByRole('button', { name: /공개 작업실 1.*공지 없음/ });
  expect(await screen.findByRole('button', { name: '+ 공지 쓰기' })).toBeTruthy();
  fireEvent.click(screen.getByRole('tab', { name: '분양 작업실' }));
  fireEvent.click(await screen.findByRole('button', { name: '공지 1개' }));
  const dialog = screen.getByRole('dialog', { name: '분양방 공지' });
  await within(dialog).findByText('분양 공지');
  expect(within(dialog).queryByRole('button', { name: '+ 공지 쓰기' })).toBeNull();
  expect(within(dialog).queryByRole('button', { name: '고치기' })).toBeNull();
  expect(within(dialog).getByRole('button', { name: '내리기' })).toBeTruthy();
});
