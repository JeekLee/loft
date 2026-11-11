import { StudioKind } from '@loft/protocol';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { useStore } from 'zustand';

import { AnnouncementBody, announcementKeys, formatAnnouncementPeriod, visitorAnnouncementApi } from '@/entities/studio-announcement';
import { useWorld, useWorldState } from '@/entities/world';
import { features } from '@/shared/config/features';
import { useTranslation } from '@/shared/lib/i18n';
import { Modal } from '@/shared/ui/modal';
import { tokens } from '@/shared/ui/tokens';

import { dismissalKey } from './dismissed';
import { createAnnouncementStore } from './store';
import './announcements.css';

/** Mounted once alongside the panel content, including while its phone drawer is collapsed. */
export function StudioAnnouncements({ now = Date.now }: { now?: () => number } = {}) {
  return features.studioNotices ? <EnabledAnnouncements now={now} /> : null;
}
function EnabledAnnouncements({ now }: { now: () => number }) {
  const { t } = useTranslation();
  const world = useWorld();
  const studio = useWorldState(state => state.studio);
  const client = useQueryClient();
  const [store] = useState(() => createAnnouncementStore(now));
  const { popup, checked, open, close, toggle } = useStore(store);
  const studioId = studio?.studioId;
  const revision = studio?.announcementsRevision;
  const query = useQuery({
    queryKey: announcementKeys.visitor(studioId ?? ''),
    queryFn: ({ signal }) => visitorAnnouncementApi.list(studioId!, { signal }),
    enabled: !!studioId,
    refetchOnWindowFocus: 'always',
  });

  useEffect(() => {
    let generation = 0;
    const unsubscribe = world.store.subscribe((next, previous) => {
      if (next.studio?.studioId !== previous.studio?.studioId) { generation++; store.getState().close(); }
    });
    const offEntry = world.onStudioEntered((_visiting, requested) => {
      if (!requested) return;
      const { studio: entered, selfUserId } = world.store.getState();
      const request = ++generation;
      store.getState().close();
      if (!entered || entered.kind === StudioKind.ALLOCATED && entered.ownerUserId === selfUserId) return;
      // Only a reply to our own entry request opens entry mode; resume replies only refresh data.
      void client.fetchQuery({ queryKey: announcementKeys.visitor(entered.studioId), queryFn: ({ signal }) => visitorAnnouncementApi.list(entered.studioId, { signal }), staleTime: 0 }).then(result => {
        if (generation !== request || world.store.getState().studio?.studioId !== entered.studioId || !result.items.length) return;
        store.getState().open(entered.studioId, 'entry');
      }).catch(() => { /* The shared HTTP client handles errors; entry remains usable. */ });
    });
    return () => { generation++; unsubscribe(); offEntry(); store.getState().close(); };
  }, [world, client, store]);

  useEffect(() => {
    if (studioId) void client.invalidateQueries({ queryKey: announcementKeys.visitor(studioId) });
  }, [client, studioId, revision]);

  useEffect(() => {
    if (!studioId) return;
    const onFocus = () => { void client.invalidateQueries({ queryKey: announcementKeys.visitor(studioId) }); };
    window.addEventListener('focus', onFocus);
    return () => window.removeEventListener('focus', onFocus);
  }, [client, studioId]);

  useEffect(() => {
    const next = query.data?.nextChangeAt;
    if (!studioId || !next) return;
    const remaining = Date.parse(next) - now();
    if (!Number.isFinite(remaining)) return;
    const timer = window.setTimeout(() => { void client.invalidateQueries({ queryKey: announcementKeys.visitor(studioId) }); }, Math.min(86400000, Math.max(0, remaining) + Math.random() * 5000));
    return () => window.clearTimeout(timer);
  }, [client, studioId, query.data?.nextChangeAt, query.dataUpdatedAt, now]);

  const items = query.data?.items ?? [];
  const visible = popup && popup.studioId === studioId ? items.filter(item => popup.mode === 'all' || !popup.dismissed[dismissalKey(item)]) : [];
  useEffect(() => { if (popup && !visible.length) close(); }, [popup, visible.length, close]);
  if (!studio || !items.length) return null;
  return <>
    <button type="button" data-announcement-strip onClick={() => open(studio.studioId, 'all')} className="m-3 flex min-h-12 w-auto max-w-full shrink-0 items-center gap-2 border border-warm bg-surface-raised px-3 text-left text-sm text-text hover:bg-surface">
      <span className="shrink-0 font-semibold text-warm">{t('studioAnnouncement.stripLabel')}</span>
      <span className="min-w-0 flex-1 truncate">{items[0]!.title}</span>
      <span className="shrink-0 text-xs text-text-muted">{t(items.length > 1 ? 'studioAnnouncement.stripMore' : 'studioAnnouncement.stripArrow', { count: items.length - 1 })}</span>
    </button>
    {popup && visible.length ? <Modal title={t('studioAnnouncement.popupTitle', { name: studio.name })} onClose={close} phoneSheet closeInHeader maxWidth={tokens.layout.inventory.linkDialog}>
      <div data-announcement-popup className="flex min-h-0 flex-col gap-3 overflow-y-auto">
        {visible.map(item => <article key={item.id} className={`flex flex-col gap-2 border border-border bg-surface p-4 ${item.pinned ? 'border-l-4 border-l-warm' : ''}`}>
          <h3 className="flex flex-wrap items-center gap-2 break-words font-semibold text-text">
            {item.pinned ? <span className="bg-warm px-2 py-1 text-xs text-bg">{t('studioAnnouncement.pinned')}</span> : null}{item.title}
          </h3>
          <AnnouncementBody body={item.body} />
          <div className="announcement-card-footer flex flex-wrap items-center justify-between gap-2">
            <p className="text-xs text-text-muted">{formatAnnouncementPeriod(item)}</p>
            <label className="flex min-h-12 cursor-pointer items-center gap-2 text-sm text-text-muted">
              <input type="checkbox" className="size-5 shrink-0 accent-primary" checked={checked.has(dismissalKey(item))} onChange={() => toggle(dismissalKey(item))} />
              {t('studioAnnouncement.dismissWeek')}
            </label>
          </div>
        </article>)}
      </div>
      <div data-announcement-confirm className="flex shrink-0 justify-end border-t border-border pt-3">
        <button type="button" onClick={close} className="min-h-12 rounded-lg bg-primary px-6 font-semibold text-bg">{t('studioAnnouncement.visitorConfirm')}</button>
      </div>
    </Modal> : null}
  </>;
}
