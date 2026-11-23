// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import { gatheringManagementApi, type Gathering } from '@/entities/gathering';
import { GatheringForm } from './GatheringForm';
const flags = vi.hoisted(() => ({ messages: true }));
vi.mock('@/shared/config/features', () => ({ features: flags }));
afterEach(() => { cleanup(); flags.messages = true; });
const now = () => Date.parse('2026-11-19T12:00:00Z');
function setup(friendCount = 12, admin = false, item: Gathering | null = null) {
  const client = new QueryClient();
  return render(<QueryClientProvider client={client}><GatheringForm item={item} friendCount={friendCount} admin={admin} api={gatheringManagementApi()} now={now} onClose={() => {}} onSaved={async () => {}} onStale={async () => {}} /></QueryClientProvider>);
}
it('defaults notifications off and explains one-time friend fanout', () => {
  setup(); const checkbox = screen.getByRole('checkbox', { name: /친구들에게/ }) as HTMLInputElement;
  expect(checkbox.checked).toBe(false); expect(checkbox.disabled).toBe(false);
  fireEvent.click(checkbox); expect(checkbox.checked).toBe(true);
  expect(screen.getByText(/친구 12명에게 지금 한 번/)).toBeTruthy();
});
it('disables notifications for no friends', () => {
  setup(0); expect((screen.getByRole('checkbox') as HTMLInputElement).disabled).toBe(true);
  expect(screen.getByText('친구가 아직 없어요')).toBeTruthy();
});
it('hides notifications for admin', () => { setup(12, true); expect(screen.queryByRole('checkbox')).toBeNull(); });
it('hides notifications when messages are off', () => { flags.messages = false; setup(); expect(screen.queryByRole('checkbox')).toBeNull(); });
it('counts code points and validates before issuing a request', () => {
  setup(); fireEvent.change(screen.getByLabelText('제목'), { target: { value: '😀가' } });
  expect(screen.getByText('2 / 40')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: '만들기' }));
  expect(screen.getByRole('alert').textContent).toBe('이벤트 요청이 올바르지 않아요');
});

it('makes a formerly scheduled start read-only as its instant becomes live', () => {
  const item: Gathering = { id: 'one', title: '시작한 모임', description: '', kind: 'MEETUP', startsAt: '2026-11-19T11:00:00Z', endsAt: '2026-11-19T13:00:00Z', scheduledEndsAt: '2026-11-19T13:00:00Z', state: 'SCHEDULED', version: 0, cancelReason: null, ownerIsFriend: false, venue: { kind: 'STUDIO', studioId: 'public-1', studioKind: 'PUBLIC', floor: 1, slot: 1, name: '공개 작업실 1' } };
  setup(12, false, item);
  expect((screen.getByLabelText('시작') as HTMLInputElement).readOnly).toBe(true);
  expect((screen.getByLabelText('날짜') as HTMLInputElement).readOnly).toBe(true);
  expect(screen.queryByRole('checkbox')).toBeNull();
});
