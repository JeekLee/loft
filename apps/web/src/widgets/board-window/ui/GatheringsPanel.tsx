import { useEffect, useRef, useState } from 'react';
import { GatheringRow, deriveGatheringState, systemNow, type Gathering } from '@/entities/gathering';
import { useWorld } from '@/entities/world';
import { useTranslation } from '@/shared/lib/i18n';
import { buttonClass } from '@/shared/ui/button';
export function GatheringsPanel({ items, offset, focusId }: { items: Gathering[]; offset: number; focusId?: string }) {
  const { t } = useTranslation();
  const world = useWorld();
  const list = useRef<HTMLUListElement>(null);
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    const row = Array.from(list.current?.querySelectorAll<HTMLElement>('[data-gathering-id]') ?? []).find(row => row.dataset.gatheringId === focusId);
    row?.scrollIntoView({ block: 'center' });
  }, [focusId, items]);
  const now = systemNow();
  const sorted = [...items].filter(item => ['SCHEDULED', 'LIVE'].includes(deriveGatheringState(item, now, offset))).sort((a, b) => Number(deriveGatheringState(b, now, offset) === 'LIVE') - Number(deriveGatheringState(a, now, offset) === 'LIVE') || Date.parse(a.startsAt) - Date.parse(b.startsAt));
  return <section className="flex min-w-0 flex-col gap-3">
    <p className="text-sm leading-relaxed text-text-muted">{t('gathering.caption')}</p>
    {failed ? <p role="alert" className="text-danger">{t('world.offline')}</p> : null}
    <ul ref={list}>{sorted.map(item => <GatheringRow key={item.id} item={item} now={now} offset={offset} venue focused={focusId === item.id}>
      {deriveGatheringState(item, now, offset) === 'LIVE' ? item.venue.kind === 'HALL' ? <p className="text-xs text-text-muted">{t('gathering.here')}</p> : <button type="button" className={`${buttonClass('primary')} min-h-11`} onClick={() => setFailed(!world.visitGatheringStudio(item.id))}>{t('gathering.visit')}</button> : null}
    </GatheringRow>)}</ul>
    {!sorted.length ? <p className="text-sm text-text-muted">{t('gathering.empty')}</p> : null}
  </section>;
}
