// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import { gatheringManagementApi } from '@/entities/gathering';
import { GatheringForm } from './GatheringForm';
const flags = vi.hoisted(() => ({ messages: true }));
vi.mock('@/shared/config/features', () => ({ features: flags }));
afterEach(() => { cleanup(); flags.messages = true; });
const now = () => Date.parse('2026-11-19T12:00:00Z');
function setup(friendCount = 12, admin = false) {
  const client = new QueryClient();
  return render(<QueryClientProvider client={client}><GatheringForm item={null} friendCount={friendCount} admin={admin} api={gatheringManagementApi()} now={now} onClose={() => {}} onSaved={async () => {}} onStale={async () => {}} /></QueryClientProvider>);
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
