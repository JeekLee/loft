import type { Gathering } from '@/entities/gathering';
import { expect, it } from 'vitest';
import { gatheringErrorKey, validateGathering } from './model';
const now = Date.parse('2026-11-19T12:00:30Z');
const value = { title: '공연', description: '', kind: 'PERFORMANCE' as const, date: '2026-11-19', start: '21:00', end: '22:00' };
it('validates current minute, strict thirty-day horizon, next-day midnight and duration bounds', () => {
  expect(validateGathering(value, now)).toBeNull();
  expect(validateGathering({ ...value, start: '20:59' }, now)).toBe('GTH-002');
  expect(validateGathering({ ...value, date: '2026-12-19', start: '21:01' }, now)).toBe('GTH-003');
  expect(validateGathering({ ...value, end: '21:29' }, now)).toBe('GTH-004');
  expect(validateGathering({ ...value, end: '10:00' }, now)).toBe('GTH-005');
  expect(validateGathering({ ...value, start: '22:00', end: '00:00' }, now)).toBeNull();
});
it('validates live fixed start and future end', () => {
  const live = { startsAt: '2026-11-19T11:00:00Z', state: 'LIVE' as const };
  expect(validateGathering({ ...value, start: '20:00' }, now, live)).toBeNull();
  expect(validateGathering(value, now, live)).toBe('GTH-014');
  expect(validateGathering({ ...value, start: '20:00', end: '21:00' }, now, live)).toBe('GTH-015');
});
it('maps server GTH refusals and fallback', () => {
  for (let n = 1; n <= 16; n++) { const code = `GTH-${String(n).padStart(3, '0')}`; expect(gatheringErrorKey({ code })).toBe(`gathering.errors.${code}`); }
  expect(gatheringErrorKey(new Error())).toBe('gathering.errors.other');
});

it('rejects overlaps and the sixth scheduled event, excludes the edited event and allows touching bounds', () => {
  const other: Gathering = { id: 'other', title: '다른 모임', description: '', kind: 'MEETUP', startsAt: '2026-11-19T13:00:00Z', endsAt: '2026-11-19T14:00:00Z', scheduledEndsAt: '2026-11-19T14:00:00Z', state: 'SCHEDULED', version: 0, cancelReason: null, ownerIsFriend: false, venue: { kind: 'STUDIO', studioId: 'public-1', studioKind: 'PUBLIC', floor: 1, slot: 1, name: '공개 작업실 1' } };
  expect(validateGathering({ ...value, end: '22:30' }, now, null, [other])).toBe('GTH-007');
  expect(validateGathering(value, now, null, [other])).toBeNull();
  expect(validateGathering(value, now, null, Array.from({ length: 5 }, (_, n) => ({ ...other, id: String(n) })))).toBe('GTH-006');
  expect(validateGathering({ ...value, end: '22:30' }, now, { ...other, id: 'other' }, [other])).toBeNull();
  expect(validateGathering({ ...value, end: '22:30' }, now, null, [{ ...other, state: 'CANCELLED' }])).toBeNull();
});
it('normalizes text and rejects multiline titles, controls, excessive code points, and invalid calendar dates', () => {
  expect(validateGathering({ ...value, title: '  모임  ', description: '첫 줄\r\n둘째 줄' }, now)).toBeNull();
  expect(validateGathering({ ...value, title: '한 줄\n두 줄' }, now)).toBe('GTH-001');
  expect(validateGathering({ ...value, title: '😀'.repeat(41) }, now)).toBe('GTH-001');
  expect(validateGathering({ ...value, description: 'a'.repeat(301) }, now)).toBe('GTH-001');
  expect(validateGathering({ ...value, date: '2026-02-30' }, now)).toBe('GTH-013');
});
