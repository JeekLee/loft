import { t } from '@/shared/lib/i18n';

import type { StudioAnnouncement } from './types';

/** REST dates are already KST calendar dates; do not parse them in the browser timezone. */
export function formatAnnouncementPeriod(item: Pick<StudioAnnouncement, 'startDate' | 'endDate'>): string {
  if (item.endDate === null) return t('studioAnnouncement.openPeriod');
  const date = (value: string) => {
    const [, month, day] = value.split('-');
    return t('studioAnnouncement.calendarDate', { month: Number(month), day: Number(day) });
  };
  return t('studioAnnouncement.period', { start: date(item.startDate), end: date(item.endDate) });
}
