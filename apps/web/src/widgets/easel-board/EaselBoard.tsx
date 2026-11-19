import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { AnnouncementCard } from '@/entities/studio-announcement';
import { GatheringRow, gatheringApi, gatheringKeys, useGatheringQuery, deriveGatheringState, systemNow, scheduleGatheringRefresh } from '@/entities/gathering';
import { useWorld } from '@/entities/world';
import { closeEasel, useActiveWindow, useWorldWindowShortcut } from '@/features/game-shell';
import { openReportDoorPhoto } from '@/features/report-user';
import { features } from '@/shared/config/features';
import { useTranslation } from '@/shared/lib/i18n';
import { buttonClass } from '@/shared/ui/button';
import { GameWindow } from '@/shared/ui/window';
import { DoorPhoto } from '@/shared/ui/door-photo';
import { easelKey, readEasel } from './api';
import './easel.css';

export function EaselBoard({ now = systemNow }: { now?: () => number } = {}) {
  const active = useActiveWindow(s => s.active);
  if (!features.studioEvents || active?.kind !== 'easel') return null;
  return <OpenEasel key={active.studioId} studioId={active.studioId} slot={active.slot} now={now} />;
}
function OpenEasel({ studioId, slot, now: readNow }: { studioId: string; slot: number; now: () => number }) {
  const { t } = useTranslation();
  const world = useWorld();
  const client = useQueryClient();
  const [tab, setTab] = useState('gatherings');
  const query = useQuery({ queryKey: easelKey(studioId), queryFn: async ({ signal }) => {
    const data = await readEasel(studioId, signal);
    return { ...data, receivedAt: readNow() };
  } });
  const events = useGatheringQuery(gatheringKeys.studio(studioId), signal => gatheringApi.studio(studioId, signal), true, readNow);
  useWorldWindowShortcut('easel');
  useEffect(() => world.onStudioEntered((_visit, requested) => { if (requested) closeEasel(); }), [world]);
  useEffect(() => world.store.subscribe((next, prev) => {
    if (next.floor?.floorId !== prev.floor?.floorId) closeEasel();
    else {
      const current = next.slots[slot], previous = prev.slots[slot];
      // Occupancy, lock and plate changes do not alter easel REST content.
      if (current?.studioId !== previous?.studioId || current?.name !== previous?.name ||
        current?.intro !== previous?.intro || current?.photoVersion !== previous?.photoVersion) {
        void client.invalidateQueries({ queryKey: easelKey(studioId) });
      }
    }
  }), [world, slot, studioId, client]);
  useEffect(() => {
    const data = query.data;
    if (!data?.nextChangeAt) return;
    const boundary = Date.parse(data.nextChangeAt);
    const serverNow = Date.parse(data.serverNow);
    const elapsed = Math.max(0, readNow() - data.receivedAt);
    if (![boundary, serverNow, elapsed].every(Number.isFinite)) return;
    // An already-due response must not rearm an immediate invalidation loop. Focus/reconnect or
    // a slot update can refresh it later; a future boundary gets exactly one scheduled refresh.
    if (boundary <= serverNow) return;
    return scheduleGatheringRefresh({ nextChangeAt: data.nextChangeAt, serverNow: new Date(serverNow + elapsed).toISOString() }, () => {
      void client.invalidateQueries({ queryKey: easelKey(studioId) });
    });
  }, [client, studioId, query.data, query.dataUpdatedAt, readNow]);
  const data = query.data;
  const now = readNow();
  const offset = events.data?.clockOffset ?? 0;
  const items = (events.data?.items ?? []).filter(item => ['LIVE', 'SCHEDULED'].includes(deriveGatheringState(item, now, offset)))
    .sort((a, b) => Number(deriveGatheringState(b, now, offset) === 'LIVE') - Number(deriveGatheringState(a, now, offset) === 'LIVE') || Date.parse(a.startsAt) - Date.parse(b.startsAt));
  const tabs = [{ id: 'gatherings', label: t('gathering.tab') }, { id: 'announcements', label: t('easel.announcements') }];
  const report = data && data.photoVersion > 0 ? <button type="button" className="min-h-11 shrink-0 text-xs text-text-muted underline" onClick={() => openReportDoorPhoto(studioId, data.photoVersion)}>{t('easel.report')}</button> : null;
  return <GameWindow title={data?.name ?? t('easel.loading')} kicker={data ? t('easel.kicker', { floor: data.floor, slot: data.slot }) : undefined}
    className="easel-window" onClose={closeEasel} tabs={tabs}
    activeTab={tab} onTabChange={setTab} footer={<p className="text-xs text-text-muted">{t('easel.footer')}</p>}>
    {query.isError ? <p role="alert" className="text-danger">{t('easel.error')}</p> : !data ? <p role="status">{t('easel.loading')}</p> : <div className="flex min-w-0 flex-col gap-4">
      {data.intro || data.photoVersion > 0 ? <section className="flex items-start gap-4 border-b border-border pb-3">
        {data.photoVersion > 0 ? <DoorPhoto studioId={studioId} version={data.photoVersion} alt={t('report.photoPreview')} large /> : null}
        <div className="flex min-w-0 flex-1 flex-col items-start gap-2">
          {data.intro ? <>
            <p className="break-words text-base text-text">{data.intro}</p>
            <p className="text-xs text-text-muted">{t('easel.owner', { name: data.owner.displayName, tag: data.owner.tag })}</p>
          </> : null}
          {report}
        </div>
      </section> : null}
      {tab === 'announcements' ? <section className="flex flex-col gap-3">{data.announcements.map(item => <AnnouncementCard key={item.id} item={item} />)}{!data.announcements.length ? <p className="text-sm text-text-muted">{t('easel.noAnnouncements')}</p> : null}</section> : events.isError ? <p role="alert" className="text-danger">{t('gathering.errors.other')}</p> : !events.data ? <p role="status">{t('easel.loading')}</p> : <section>
        <ul>{items.map(item => <GatheringRow key={item.id} item={item} now={now} offset={offset}>
          {deriveGatheringState(item, now, offset) === 'LIVE' ? <button type="button" className={`${buttonClass('primary')} min-h-11`} onClick={() => world.useDoor(`studio:${slot}`)}>{t('easel.enter')}</button> : null}
        </GatheringRow>)}</ul>{!items.length ? <p className="text-sm text-text-muted">{t('gathering.empty')}</p> : null}
      </section>}
    </div>}
  </GameWindow>;
}
