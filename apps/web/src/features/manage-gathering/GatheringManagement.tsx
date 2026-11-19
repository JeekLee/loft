import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { GatheringRow, deriveGatheringState, gatheringKeys, gatheringManagementApi, refreshGatherings, systemNow, useGatheringQuery, type Gathering } from '@/entities/gathering';
import { features } from '@/shared/config/features';
import { useTranslation } from '@/shared/lib/i18n';
import { buttonClass } from '@/shared/ui/button';
import { Modal } from '@/shared/ui/modal';
import { GatheringForm } from './GatheringForm';
import { gatheringErrorKey } from './model';
const actionKeys = { cancel: { title: 'gathering.confirmTitle.cancel', body: 'gathering.confirmBody.cancel' }, end: { title: 'gathering.confirmTitle.end', body: 'gathering.confirmBody.end' }, takedown: { title: 'gathering.confirmTitle.takedown', body: 'gathering.confirmBody.takedown' } } as const;
export function GatheringManagement({ venue, studioId, now = systemNow }: { venue?: string; studioId?: string; now?: () => number }) {
  const { t } = useTranslation();
  const client = useQueryClient();
  const api = gatheringManagementApi(venue, studioId);
  const key = studioId !== undefined ? gatheringKeys.moderation(studioId) : venue !== undefined ? gatheringKeys.admin(venue) : gatheringKeys.owner;
  const query = useGatheringQuery(key, signal => api.list(signal), true, now);
  const [expanded, setExpanded] = useState(false);
  const past = useGatheringQuery([...key, 'past'], signal => api.past(signal), expanded && studioId === undefined, now);
  const [editing, setEditing] = useState<{ item: Gathering | null } | null>(null);
  const [confirm, setConfirm] = useState<{ item: Gathering; action: 'cancel' | 'end' | 'takedown' } | null>(null);
  const [message, setMessage] = useState<string | null>(null);
  const refresh = () => refreshGatherings(client);
  const stale = async (error: unknown) => {
    if (gatheringErrorKey(error) === 'gathering.errors.GTH-008') { setEditing(null); setConfirm(null); setMessage(t(gatheringErrorKey(error))); await refresh(); }
  };
  const action = useMutation({ mutationFn: ({ item, action }: NonNullable<typeof confirm>) => api.action(item.id, item.version, action), onError: stale, onSuccess: async () => { setConfirm(null); setMessage(t('gathering.done')); await refresh(); } });
  if (!features.studioEvents) return null;
  const offset = query.data?.clockOffset ?? 0;
  const items = query.data?.items ?? [];
  const scheduled = items.filter(item => deriveGatheringState(item, now(), offset) === 'SCHEDULED').length;
  const live = items.filter(item => deriveGatheringState(item, now(), offset) === 'LIVE').length;
  const moderation = studioId !== undefined;
  const row = (item: Gathering, past = false) => {
    const state = deriveGatheringState(item, now(), offset);
    return <GatheringRow key={item.id} item={item} now={now()} offset={offset} compact={venue !== undefined || moderation} detail={!moderation && !past && venue === undefined ? <p className="mt-2 text-xs text-primary">{t(item.notifyFriends ? 'gathering.notified' : 'gathering.notNotified', { count: item.invitedCount ?? 0 })}</p> : undefined}>
      {!moderation && !past && (state === 'LIVE' || state === 'SCHEDULED') ? <>
        <div className="flex flex-wrap gap-2">
          <button type="button" className={`${buttonClass('secondary')} min-h-11`} onClick={() => { setMessage(null); setEditing({ item: { ...item, state } }); }}>{t('gathering.edit')}</button>
          <button type="button" className={`${buttonClass('secondary')} min-h-11`} onClick={() => { action.reset(); setConfirm({ item, action: state === 'LIVE' ? 'end' : 'cancel' }); }}>{t(state === 'LIVE' ? 'gathering.endAction' : 'gathering.cancelAction')}</button>
        </div>
      </> : moderation && item.cancelReason !== 'TAKEDOWN' ? <button type="button" className={`${buttonClass('secondary')} min-h-11`} onClick={() => { action.reset(); setConfirm({ item, action: 'takedown' }); }}>{t('gathering.takedown')}</button> : null}
    </GatheringRow>;
  };
  return <section className="flex min-w-0 flex-col gap-4">
    {message ? <p role="status" className="text-sm">{message}</p> : null}
    {query.isPending ? <p role="status">{t('admin.loading')}</p> : null}
    {query.isError ? <p role="alert" className="text-sm text-danger">{t(gatheringErrorKey(query.error))}</p> : null}
    {query.data ? <>
      {!moderation ? <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-text-muted">{t(venue === undefined ? 'gathering.count' : 'gathering.adminCount', { count: scheduled, live })}</p>
        <button type="button" disabled={scheduled >= 5} aria-describedby={scheduled >= 5 ? 'gathering-cap' : undefined} className={`${buttonClass('primary')} min-h-11`} onClick={() => { setMessage(null); setEditing({ item: null }); }}>{t('gathering.create')}</button>
      </div> : null}
      {scheduled >= 5 && !moderation ? <p id="gathering-cap" className="text-sm text-text-muted">{t('gathering.errors.GTH-006')}</p> : null}
      {items.length ? <ul>{items.map(item => row(item))}</ul> : <p className="text-sm text-text-muted">{t('gathering.empty')}</p>}
      {!moderation && (query.data.pastCount ?? 0) > 0 ? <>
        <button type="button" className="min-h-11 self-start text-sm text-primary" aria-expanded={expanded} onClick={() => setExpanded(!expanded)}>{t(expanded ? 'gathering.hidePast' : 'gathering.past', { count: query.data.pastCount })}</button>
        {expanded ? past.isError ? <p role="alert" className="text-danger">{t(gatheringErrorKey(past.error))}</p> : past.data ? <ul>{past.data.items.map(item => row(item, true))}</ul> : <p role="status">{t('admin.loading')}</p> : null}
      </> : null}
    </> : null}
    {editing ? <GatheringForm items={items} item={editing.item} friendCount={query.data?.friendCount ?? 0} admin={venue !== undefined} api={api} now={() => now() + offset} onClose={() => setEditing(null)} onStale={stale} onSaved={async () => { setEditing(null); setMessage(t('gathering.saved')); await refresh(); }} /> : null}
    {confirm ? <Modal hideCloseButton title={t(actionKeys[confirm.action].title)} onClose={() => { if (!action.isPending) setConfirm(null); }}>
      <p className="break-words text-sm text-text-muted">{t(actionKeys[confirm.action].body, { title: confirm.item.title })}</p>
      {action.isError ? <p role="alert" className="text-sm text-danger">{t(gatheringErrorKey(action.error))}</p> : null}
      <div className="flex justify-end gap-3"><button type="button" disabled={action.isPending} className={`${buttonClass('secondary')} min-h-11`} onClick={() => setConfirm(null)}>{t('gathering.cancel')}</button><button type="button" disabled={action.isPending} className={`${buttonClass('dangerSolid')} min-h-11`} onClick={() => action.mutate(confirm)}>{t(confirm.action === 'end' ? 'gathering.endAction' : confirm.action === 'cancel' ? 'gathering.cancelAction' : 'gathering.takedown')}</button></div>
    </Modal> : null}
  </section>;
}
