import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';

import { announcementKeys, visitorAnnouncementApi } from '@/entities/studio-announcement';
import { AnnouncementManagement } from '@/features/studio-announcement-management';
import { useTranslation } from '@/shared/lib/i18n';

const ANNOUNCEMENT_MODE = "admin";
export function StudioAnnouncementsTab() {
  const { t } = useTranslation();
  const query = useQuery({ queryKey: announcementKeys.summaries, queryFn: ({ signal }) => visitorAnnouncementApi.summaries({ signal }) });
  const [selected, setSelected] = useState<string | null>(null);
  const current = query.data?.find(studio => studio.studioId === selected) ?? query.data?.[0];
  return <div className="flex min-w-0 flex-col gap-6 md:flex-row">
    {query.isPending ? <p role="status">{t('admin.loading')}</p> : null}
    {query.isError ? <p role="alert" className="text-danger">{t('studioAnnouncement.errors.other')}</p> : null}
    <nav aria-label={t('admin.tabs.studioAnnouncements')} className="flex shrink-0 flex-col gap-1 md:basis-1/4 md:border-r md:border-border md:pr-4">
      {query.data?.map(studio => <button key={studio.studioId} type="button" aria-pressed={studio.studioId === current?.studioId} onClick={() => setSelected(studio.studioId)} className={`flex min-h-14 min-w-0 flex-col justify-center border-l-2 px-4 py-2 text-left text-sm ${studio.studioId === current?.studioId ? 'border-primary bg-surface-raised' : 'border-transparent hover:bg-surface'}`}>
        <span className="break-words font-semibold">{studio.name}</span>
        <span className="text-xs text-text-muted">{t(studio.activeCount ? 'studioAnnouncement.activeCount' : 'studioAnnouncement.empty', { count: studio.activeCount })}</span>
      </button>)}
    </nav>
    {current ? <div className="min-w-0 flex-1"><AnnouncementManagement key={current.studioId} studioId={current.studioId} mode={ANNOUNCEMENT_MODE} /></div> : null}
  </div>;
}
