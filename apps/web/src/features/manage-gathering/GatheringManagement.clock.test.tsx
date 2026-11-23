// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import { gatheringKeys, type Gathering, type GatheringPage } from '@/entities/gathering';
import { http } from '@/shared/api/http';
import { GatheringManagement } from './GatheringManagement';

const now = () => new Date().getTime();
afterEach(() => { cleanup(); vi.useRealTimers(); vi.restoreAllMocks(); });
it('keeps an open editor draft while its deadline refetch makes date and start read-only', async () => {
  vi.useFakeTimers(); vi.setSystemTime(new Date('2026-11-19T11:59:50Z'));
  const item: Gathering = { id: 'one', title: '곧 시작할 모임', description: '원래 내용', kind: 'MEETUP', startsAt: '2026-11-19T12:00:00Z', endsAt: '2026-11-19T13:00:00Z', scheduledEndsAt: '2026-11-19T13:00:00Z', state: 'SCHEDULED', version: 0, cancelReason: null, ownerIsFriend: false, venue: { kind: 'STUDIO', studioId: 'public-1', studioKind: 'PUBLIC', floor: 1, slot: 1, name: '공개 작업실 1' } };
  const before: GatheringPage = { items: [item], serverNow: '2026-11-19T11:59:50Z', nextChangeAt: item.startsAt, friendCount: 0, pastCount: 0 };
  const after: GatheringPage = { ...before, items: [{ ...item, state: 'LIVE' }], serverNow: item.startsAt, nextChangeAt: item.endsAt };
  const read = vi.spyOn(http, 'get').mockResolvedValueOnce(before).mockResolvedValueOnce(after);
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } });
  render(<QueryClientProvider client={client}><GatheringManagement now={now} /></QueryClientProvider>);
  await act(async () => { await vi.advanceTimersByTimeAsync(1); });
  fireEvent.click(screen.getByRole('button', { name: '고치기' }));
  const title = screen.getByLabelText('제목') as HTMLInputElement;
  const description = screen.getByLabelText('내용') as HTMLTextAreaElement;
  const date = screen.getByLabelText('날짜') as HTMLInputElement;
  const start = screen.getByLabelText('시작') as HTMLInputElement;
  expect(date.readOnly).toBe(false); expect(start.readOnly).toBe(false);
  fireEvent.change(title, { target: { value: '계속 쓰던 제목' } });
  fireEvent.change(description, { target: { value: '보존할 초안 내용' } });
  await act(async () => { await vi.advanceTimersByTimeAsync(10_000); });
  expect(read).toHaveBeenCalledTimes(2);
  expect(client.getQueryData<GatheringPage>(gatheringKeys.owner)?.items[0]?.state).toBe('LIVE');
  expect(screen.getByLabelText('제목')).toBe(title);
  expect(title.value).toBe('계속 쓰던 제목'); expect(description.value).toBe('보존할 초안 내용');
  expect(date.readOnly).toBe(true); expect(start.readOnly).toBe(true);
  client.clear();
});
