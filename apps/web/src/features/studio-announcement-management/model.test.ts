import { expect, it } from 'vitest';

import { kstToday, validateAnnouncement, repostAnnouncement, announcementErrorKey, textLength, normalizeAnnouncement } from './model';
const value = { title: '공지', body: '', startDate: '2026-11-11', endDate: '2026-12-10', pinned: false };
it('uses KST midnight and counts normalized Unicode code points', () => {
  expect(kstToday(Date.parse('2026-11-10T15:00:00Z'))).toBe('2026-11-11');
  expect(textLength(' 😀가 ')).toBe(2);
  expect(textLength('가')).toBe(1);
});
it('validates inclusive 30 days, ordering, past ends, +60 start, title/body/control characters', () => {
  expect(validateAnnouncement(value, '2026-11-11')).toBeNull();
  for (const patch of [{ endDate: '2026-12-11' }, { endDate: '2026-11-10' }, { startDate: '2027-01-11', endDate: null }]) {
    expect(validateAnnouncement({ ...value, ...patch }, '2026-11-11')).toBe('period');
  }
  for (const patch of [{ title: ' ' }, { title: '😀'.repeat(41) }, { title: 'a\nb' }, { body: 'a\tb' }, { body: '가'.repeat(301) }]) {
    expect(validateAnnouncement({ ...value, ...patch }, '2026-11-11')).toBe('text');
  }
  expect(validateAnnouncement({ ...value, title: '😀'.repeat(40), body: '가'.repeat(300) }, '2026-11-11')).toBeNull();
});
it('reposts from today retaining inclusive duration capped at 30 days or no end', () => {
  expect(repostAnnouncement({ ...value, startDate: '2026-10-01', endDate: '2026-10-03' }, '2026-11-11')).toMatchObject({ startDate: '2026-11-11', endDate: '2026-11-13' });
  expect(repostAnnouncement({ ...value, startDate: '2026-10-01', endDate: '2026-12-03' }, '2026-11-11').endDate).toBe('2026-12-10');
  expect(repostAnnouncement({ ...value, endDate: null }, '2026-11-11').endDate).toBeNull();
});
it('maps every announcement server code', () => {
  for (let n = 32; n <= 39; n++) expect(announcementErrorKey({ code: `STU-0${n}` })).toBe(`studioAnnouncement.errors.STU-0${n}`);
});

it('sends only editable fields when prefilling from a server item', () => {
  const serverItem = { ...value, id: 'n', version: 5, state: 'ACTIVE', endedAt: null };
  expect(normalizeAnnouncement(serverItem)).toEqual(value);
});
