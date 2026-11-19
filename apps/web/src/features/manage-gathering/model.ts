import { kstParts, type Gathering, type GatheringFormValue } from '@/entities/gathering';
export const normalizeGathering = (value: GatheringFormValue): GatheringFormValue => ({ ...value, title: value.title.normalize('NFC').trim(), description: value.description.replace(/\r\n?/gu, '\n').normalize('NFC').trim() });
export const gatheringTextLength = (text: string) => [...text.normalize('NFC').trim()].length;
const errorKeys = { 'GTH-001': 'gathering.errors.GTH-001', 'GTH-002': 'gathering.errors.GTH-002', 'GTH-003': 'gathering.errors.GTH-003', 'GTH-004': 'gathering.errors.GTH-004', 'GTH-005': 'gathering.errors.GTH-005', 'GTH-006': 'gathering.errors.GTH-006', 'GTH-007': 'gathering.errors.GTH-007', 'GTH-008': 'gathering.errors.GTH-008', 'GTH-009': 'gathering.errors.GTH-009', 'GTH-010': 'gathering.errors.GTH-010', 'GTH-011': 'gathering.errors.GTH-011', 'GTH-012': 'gathering.errors.GTH-012', 'GTH-013': 'gathering.errors.GTH-013', 'GTH-014': 'gathering.errors.GTH-014', 'GTH-015': 'gathering.errors.GTH-015', 'GTH-016': 'gathering.errors.GTH-016' } as const;
export type GatheringErrorCode = keyof typeof errorKeys;
export function validateGathering(raw: GatheringFormValue, now: number, item?: Pick<Gathering, 'startsAt' | 'state'> & { id?: string } | null, items: Gathering[] = []): GatheringErrorCode | null {
  const value = normalizeGathering(raw);
  if (!value.title || gatheringTextLength(value.title) > 40 || gatheringTextLength(value.description) > 300 || /[\p{Cc}\p{Zl}\p{Zp}]/u.test(value.title) || /[\p{Cc}\p{Zl}\p{Zp}]/u.test(value.description.replace(/\n/gu, ''))) return 'GTH-001';
  if (!/^\d{4}-\d{2}-\d{2}$/u.test(value.date) || !/^([01]\d|2[0-3]):[0-5]\d$/u.test(value.start) || !/^([01]\d|2[0-3]):[0-5]\d$/u.test(value.end)) return 'GTH-013';
  const start = Date.parse(`${value.date}T${value.start}:00+09:00`);
  if (!Number.isFinite(start) || kstParts(start).slice(0, 10) !== value.date) return 'GTH-013';
  const live = item?.state === 'LIVE';
  if (live && start !== Date.parse(item.startsAt)) return 'GTH-014';
  if (!live && start < Math.floor(now / 60_000) * 60_000) return 'GTH-002';
  if (!live && start >= now + 30 * 86_400_000) return 'GTH-003';
  let end = Date.parse(`${value.date}T${value.end}:00+09:00`);
  if (end <= start) end += 86_400_000;
  if (live && end <= now) return 'GTH-015';
  if (end - start < 30 * 60_000) return 'GTH-004';
  if (end - start > 12 * 3_600_000) return 'GTH-005';
  const others = items.filter(other => other.id !== item?.id && other.state !== 'CANCELLED');
  if (!live && others.filter(other => Date.parse(other.startsAt) > now).length >= 5) return 'GTH-006';
  if (others.some(other => start < Date.parse(other.endsAt) && end > Date.parse(other.startsAt))) return 'GTH-007';
  return null;
}
export function gatheringErrorKey(error: unknown) {
  const code = error && typeof error === 'object' && 'code' in error ? String(error.code) : '';
  return errorKeys[code as GatheringErrorCode] ?? 'gathering.errors.other';
}
