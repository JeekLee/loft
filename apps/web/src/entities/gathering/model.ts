import { t } from '@/shared/lib/i18n';
import type { Gathering } from './types';
export const gatheringKindKeys = { PERFORMANCE: 'gathering.kinds.PERFORMANCE', LISTENING: 'gathering.kinds.LISTENING', JAM: 'gathering.kinds.JAM', MEETUP: 'gathering.kinds.MEETUP' } as const;
export const gatheringStateKeys = { SCHEDULED: 'gathering.states.SCHEDULED', LIVE: 'gathering.states.LIVE', ENDED: 'gathering.states.ENDED', CANCELLED: 'gathering.states.CANCELLED' } as const;
const weekdayKeys = ['gathering.weekdays.0', 'gathering.weekdays.1', 'gathering.weekdays.2', 'gathering.weekdays.3', 'gathering.weekdays.4', 'gathering.weekdays.5', 'gathering.weekdays.6'] as const;
export const systemNow = () => new Date().getTime();
export const kstParts = (instant: string | number) => new Date((typeof instant === 'string' ? Date.parse(instant) : instant) + 9 * 3_600_000).toISOString();
export function deriveGatheringState(item: Pick<Gathering, 'state' | 'startsAt' | 'endsAt'>, now: number, offset = 0): Gathering['state'] {
  if (item.state === 'CANCELLED') return 'CANCELLED';
  const serverNow = now + offset;
  return serverNow < Date.parse(item.startsAt) ? 'SCHEDULED' : serverNow < Date.parse(item.endsAt) ? 'LIVE' : 'ENDED';
}
export function formatGatheringTime(item: Pick<Gathering, 'startsAt' | 'endsAt'>, now: number, calendarDate = false): string {
  const start = kstParts(item.startsAt), end = kstParts(item.endsAt);
  const date = !calendarDate && start.slice(0, 10) === kstParts(now).slice(0, 10) ? t('gathering.today') : t('gathering.dateFormat', { month: calendarDate ? start.slice(5, 7) : Number(start.slice(5, 7)), day: calendarDate ? start.slice(8, 10) : Number(start.slice(8, 10)), weekday: t(weekdayKeys[new Date(start).getUTCDay()] ?? weekdayKeys[0]) });
  const time = t('gathering.timeFormat', { date, start: start.slice(11, 16), end: end.slice(11, 16) === '00:00' ? '24:00' : end.slice(11, 16) });
  return calendarDate ? time.replace('~', ' ~') : time;
}
export function formatGatheringVenue(item: Pick<Gathering, 'venue' | 'ownerIsFriend'>): string {
  const v = item.venue;
  const venue = v.kind === 'HALL' ? t('gathering.hall') : v.studioKind === 'PUBLIC' ? t('gathering.publicStudio', { slot: v.slot ?? (v.studioId === 'public-2' ? 2 : 1) }) : t('gathering.studioVenue', { floor: v.floor, slot: v.slot, name: v.name });
  return item.ownerIsFriend ? t('gathering.friendVenue', { venue }) : venue;
}
export function scheduleGatheringRefresh(clock: { serverNow: string; nextChangeAt: string | null }, refresh: () => void): () => void {
  if (!clock.nextChangeAt) return () => {};
  let remaining = Math.max(0, Date.parse(clock.nextChangeAt) - Date.parse(clock.serverNow));
  let timer: ReturnType<typeof setTimeout>;
  // A thirty-day start exceeds JS's signed 32-bit timer limit. Consume long waits in chunks,
  // without an early refetch that leaves a detail card's unchanged boundary unarmed.
  const schedule = () => {
    const delay = Math.min(remaining, 2_147_483_647);
    remaining -= delay;
    timer = setTimeout(remaining > 0 ? schedule : refresh, delay);
  };
  schedule();
  return () => clearTimeout(timer);
}
