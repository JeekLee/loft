// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { setupServer } from 'msw/node';
import { MemoryRouter } from 'react-router';
import { afterAll, afterEach, beforeAll, expect, it, vi } from 'vitest';

vi.mock('@/shared/config/features', async importOriginal => {
  const actual = await importOriginal<typeof import('@/shared/config/features')>();
  return { features: { ...actual.features, studioNotices: false } };
});
import { AdminPage } from './AdminPage';
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(cleanup);
afterAll(() => server.close());
it('hides announcement admin tab and allocated link with the flag off without fetching announcements', async () => {
  server.use(http.get('*/api/admin/studio-applications', () => HttpResponse.json([])), http.get('*/api/admin/studios', () => HttpResponse.json([{ id: 'a', kind: 'ALLOCATED', name: '분양방', floor: 2, slot: 1, locked: false, owner: null, allocatedAt: null, doorPhotoVersion: 0, announcementCount: 2 }])));
  render(<MemoryRouter><QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><AdminPage /></QueryClientProvider></MemoryRouter>);
  expect(screen.queryByRole('tab', { name: '공개 작업실 공지' })).toBeNull();
  fireEvent.click(screen.getByRole('tab', { name: '분양 작업실' }));
  await screen.findByText('분양방');
  expect(screen.queryByRole('button', { name: '공지 2개' })).toBeNull();
});
