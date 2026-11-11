import type { AnnouncementCreate } from '@/entities/studio-announcement';

const DAY = 86_400_000;
export const textLength = (value: string) => [...value.normalize('NFC').trim()].length;
export const normalizeAnnouncement = (value: AnnouncementCreate): AnnouncementCreate => ({ title: value.title.normalize('NFC').trim(), body: value.body.replace(/\r\n?/gu, '\n').normalize('NFC').trim(), startDate: value.startDate, endDate: value.endDate, pinned: value.pinned });
export const kstToday = (now: number) => new Date(now + 9 * 3_600_000).toISOString().slice(0, 10);
export const addDays = (date: string, count: number) => new Date(Date.parse(`${date}T00:00:00Z`) + count * DAY).toISOString().slice(0, 10);
export function validateAnnouncement(raw: AnnouncementCreate, today: string): 'text' | 'period' | null {
  const value = normalizeAnnouncement(raw);
  if (textLength(value.title) < 1 || textLength(value.title) > 40 || textLength(value.body) > 300 || /[\p{Cc}\p{Zl}\p{Zp}]/u.test(value.title) || /[\p{Cc}\p{Zl}\p{Zp}]/u.test(value.body.replace(/\n/gu, ''))) return 'text';
  const validDate = (date: string) => /^\d{4}-\d{2}-\d{2}$/u.test(date) && Number.isFinite(Date.parse(`${date}T00:00:00Z`)) && new Date(`${date}T00:00:00Z`).toISOString().slice(0, 10) === date;
  if (!validDate(value.startDate) || value.startDate > addDays(today, 60)) return 'period';
  if (value.endDate !== null && (!validDate(value.endDate) || value.endDate < value.startDate || value.endDate < today || value.endDate > addDays(value.startDate, 29))) return 'period';
  return null;
}
export function repostAnnouncement(value: AnnouncementCreate, today: string): AnnouncementCreate {
  const days = value.endDate === null ? null : Math.min(29, Math.max(0, (Date.parse(value.endDate) - Date.parse(value.startDate)) / DAY));
  return { ...value, startDate: today, endDate: days === null ? null : addDays(today, days) };
}
const errorKeys = {
  'STU-032': 'studioAnnouncement.errors.STU-032', 'STU-033': 'studioAnnouncement.errors.STU-033',
  'STU-034': 'studioAnnouncement.errors.STU-034', 'STU-035': 'studioAnnouncement.errors.STU-035',
  'STU-036': 'studioAnnouncement.errors.STU-036', 'STU-037': 'studioAnnouncement.errors.STU-037',
  'STU-038': 'studioAnnouncement.errors.STU-038', 'STU-039': 'studioAnnouncement.errors.STU-039',
} as const;
export function announcementErrorKey(error: unknown) {
  const code = error && typeof error === 'object' && 'code' in error ? String(error.code) : '';
  return errorKeys[code as keyof typeof errorKeys] ?? 'studioAnnouncement.errors.other';
}
