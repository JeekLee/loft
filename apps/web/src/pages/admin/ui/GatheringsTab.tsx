import { useState } from 'react';
import { gatheringApi, gatheringKeys, useGatheringQuery } from '@/entities/gathering';
import { GatheringManagement, gatheringErrorKey } from '@/features/manage-gathering';
import { useTranslation } from '@/shared/lib/i18n';
export function GatheringsTab() {
  const { t } = useTranslation();
  const query = useGatheringQuery(gatheringKeys.venues, gatheringApi.venues);
  const [selected, setSelected] = useState('hall');
  return <div className="flex min-w-0 flex-col gap-6 md:flex-row">
    {query.isPending ? <p role="status">{t('admin.loading')}</p> : null}
    {query.isError ? <p role="alert" className="text-danger">{t(gatheringErrorKey(query.error))}</p> : null}
    <nav aria-label={t('gathering.tab')} className="flex shrink-0 flex-col gap-1 md:basis-1/4 md:border-r md:border-border md:pr-4">
      {query.data?.items.map(item => <button key={item.venue} type="button" aria-pressed={item.venue === selected} onClick={() => setSelected(item.venue)} className={`flex min-h-14 min-w-0 flex-col justify-center border-l-2 px-4 py-2 text-left text-sm ${item.venue === selected ? 'border-primary bg-surface-raised' : 'border-transparent hover:bg-surface'}`}>
        <span className="font-semibold">{t(item.venue === 'hall' ? 'gathering.hall' : 'gathering.publicStudio', { slot: item.venue === 'public-2' ? 2 : 1 })}</span>
        <span className="text-xs text-text-muted">{t(item.liveCount || item.scheduledCount ? 'gathering.venueCounts' : 'gathering.noEvents', { live: item.liveCount, scheduled: item.scheduledCount })}</span>
      </button>)}
    </nav>
    {query.data ? <div className="min-w-0 flex-1"><GatheringManagement key={selected} venue={selected} /></div> : null}
  </div>;
}
