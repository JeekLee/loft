import { describe, expect, it, vi } from 'vitest';
import { deriveGatheringState, formatGatheringTime, formatGatheringVenue, scheduleGatheringRefresh } from './model';
const item = { state: 'SCHEDULED' as const, startsAt: '2026-11-19T12:00:00Z', endsAt: '2026-11-19T15:00:00Z' };
describe('gathering clocks and copy', () => {
  it('derives transitions with server offset and preserves cancellation', () => {
    const local = Date.parse('2026-11-19T11:00:00Z');
    expect(deriveGatheringState(item, local, 3_600_000)).toBe('LIVE');
    expect(deriveGatheringState(item, local, 0)).toBe('SCHEDULED');
    expect(deriveGatheringState(item, local, 4 * 3_600_000)).toBe('ENDED');
    expect(deriveGatheringState({ ...item, state: 'CANCELLED' }, local, 0)).toBe('CANCELLED');
  });
  it('formats KST today, date, midnight and friend venue', () => {
    expect(formatGatheringTime(item, Date.parse(item.startsAt))).toBe('오늘 21:00~ 24:00');
    expect(formatGatheringTime(item, Date.parse('2026-11-18T00:00:00Z'))).toBe('11/19 (목) 21:00~ 24:00');
    expect(formatGatheringVenue({ venue: { kind: 'STUDIO', studioKind: 'ALLOCATED', studioId: 's', floor: 3, slot: 2, name: '비밀 작업실' }, ownerIsFriend: true })).toBe('3층 2번 · 비밀 작업실 · 친구');
    expect(formatGatheringVenue({ venue: { kind: 'STUDIO', studioKind: 'PUBLIC', studioId: 'public-1', floor: 1, slot: 1, name: '공개 작업실 1' }, ownerIsFriend: false })).toBe('공개 작업실 1');
  });
  it('refetches exactly at nextChangeAt using the server offset and cleans up', () => {
    vi.useFakeTimers();
    const refresh = vi.fn();
    const stop = scheduleGatheringRefresh({ serverNow: '2026-11-19T11:59:50Z', nextChangeAt: item.startsAt }, refresh);
    vi.advanceTimersByTime(9_999); expect(refresh).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1); expect(refresh).toHaveBeenCalledOnce();
    stop(); vi.useRealTimers();
  });
});

it('can cancel a long boundary wait after the first timer chunk without a refresh', () => {
  vi.useFakeTimers();
  try {
    const refresh = vi.fn();
    const start = Date.parse('2026-11-19T12:00:00Z');
    const stop = scheduleGatheringRefresh({ serverNow: new Date(start).toISOString(), nextChangeAt: new Date(start + 30 * 86_400_000).toISOString() }, refresh);
    vi.advanceTimersByTime(2_147_483_647);
    expect(refresh).not.toHaveBeenCalled();
    stop(); vi.advanceTimersByTime(30 * 86_400_000);
    expect(refresh).not.toHaveBeenCalled();
  } finally { vi.useRealTimers(); }
});
