// @vitest-environment jsdom
import { render, screen } from '@testing-library/react';
import { http as mswHttp, HttpResponse } from 'msw';
import { setupServer } from 'msw/node';
import { afterAll, afterEach, beforeAll, expect, it } from 'vitest';

import { AnnouncementBody, announcementKeys, formatAnnouncementPeriod, ownerAnnouncementApi, adminAnnouncementApi, visitorAnnouncementApi } from './index';

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());
it('formats KST calendar dates without timezone shifts, including open-ended periods', () => {
  expect(formatAnnouncementPeriod({ startDate: '2026-11-11', endDate: '2026-11-12' })).toBe('11월 11일 ~ 11월 12일');
  expect(formatAnnouncementPeriod({ startDate: '2026-11-11', endDate: null })).toBe('기간 없이 계속');
});
it('renders markup as plain text and preserves line breaks', () => {
  const body = '<img src=x>\n둘째 줄';
  const { container } = render(<AnnouncementBody body={body} />);
  expect(container.querySelector('img')).toBeNull();
  const prose = screen.getByText(/<img src=x>/);
  expect(prose.style.whiteSpace).toBe('pre-line');
  expect(prose.style.wordBreak).toBe('keep-all');
  expect(prose.style.overflowWrap).toBe('anywhere');
});
it('uses separate visitor and management cache keys', () => {
  expect(announcementKeys.visitor('a')).toEqual(['studio', 'a', 'announcements']);
  expect(announcementKeys.owner).not.toEqual(announcementKeys.visitor('a'));
  expect(announcementKeys.admin('a')).not.toEqual(announcementKeys.visitor('a'));
});
it('uses the owner/admin/visitor routes and retains versions in mutations', async () => {
  const payload = { title: '공지', body: '', startDate: '2026-11-11', endDate: null, pinned: false };
  server.use(
    mswHttp.get('/api/me/studio/announcements', () => HttpResponse.json({ items: [], ended: [] })),
    mswHttp.post('/api/me/studio/announcements', async ({ request }) => HttpResponse.json(await request.json())),
    mswHttp.put('/api/admin/studios/a%2Fb/announcements/n%2F1', async ({ request }) => HttpResponse.json(await request.json())),
    mswHttp.post('/api/admin/studios/a%2Fb/announcements/n%2F1/take-down', async ({ request }) => HttpResponse.json(await request.json())),
    mswHttp.get('/api/studios/a%2Fb/announcements', () => HttpResponse.json({ revision: 2, items: [], nextChangeAt: null })),
    mswHttp.get('/api/admin/studio-announcements', () => HttpResponse.json([])),
  );
  expect(await ownerAnnouncementApi.list()).toEqual({ items: [], ended: [] });
  expect(await ownerAnnouncementApi.create(payload)).toEqual(payload);
  expect(await adminAnnouncementApi('a/b').edit('n/1', { ...payload, version: 4 })).toEqual({ ...payload, version: 4 });
  expect(await adminAnnouncementApi('a/b').takeDown('n/1', 4)).toEqual({ version: 4 });
  expect(await visitorAnnouncementApi.list('a/b')).toMatchObject({ revision: 2 });
  expect(await visitorAnnouncementApi.summaries()).toEqual([]);
});
