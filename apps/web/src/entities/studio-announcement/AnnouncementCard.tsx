import type { ReactNode } from 'react';
import { useTranslation } from '@/shared/lib/i18n';
import { AnnouncementBody } from './AnnouncementBody';
import { formatAnnouncementPeriod } from './period';
import type { StudioAnnouncement } from './types';

/** The active visitor card, shared by the room and its door easel. */
export function AnnouncementCard({ item, children }: { item: StudioAnnouncement; children?: ReactNode }) {
  const { t } = useTranslation();
  return <article className={`flex flex-col gap-2 border border-border bg-surface p-4 ${item.pinned ? 'border-l-4 border-l-warm' : ''}`}>
    <h3 className="flex flex-wrap items-center gap-2 font-semibold text-text">
      {item.pinned ? <span className="bg-warm px-2 py-1 text-xs text-bg">{t('studioAnnouncement.pinned')}</span> : null}{item.title}
    </h3>
    <AnnouncementBody body={item.body} />
    <div className="announcement-card-footer flex flex-wrap items-center justify-between gap-2">
      <p className="text-xs text-text-muted">{formatAnnouncementPeriod(item)}</p>{children}
    </div>
  </article>;
}
