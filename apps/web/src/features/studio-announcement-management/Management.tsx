import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { type FormEvent, useId, useRef, useState } from 'react';

import { AnnouncementBody, adminAnnouncementApi, announcementKeys, formatAnnouncementPeriod, ownerAnnouncementApi, type AnnouncementCreate, type StudioAnnouncement } from '@/entities/studio-announcement';
import { useTranslation } from '@/shared/lib/i18n';
import { buttonClass } from '@/shared/ui/button';
import { Modal } from '@/shared/ui/modal';
import { tokens } from '@/shared/ui/tokens';

import './management.css';

import { addDays, announcementErrorKey, kstToday, normalizeAnnouncement, repostAnnouncement, textLength, validateAnnouncement } from './model';

type Mode = 'owner' | 'admin' | 'moderation';
const systemNow = () => new Date().getTime();
export function AnnouncementManagement({ studioId, mode = 'owner', now = systemNow }: { studioId: string; mode?: Mode; now?: () => number }) {
  const { t } = useTranslation();
  const client = useQueryClient();
  const api = mode === 'owner' ? ownerAnnouncementApi : adminAnnouncementApi(studioId);
  const queryKey = mode === 'owner' ? announcementKeys.owner : announcementKeys.admin(studioId);
  const query = useQuery({ queryKey, queryFn: ({ signal }) => api.list({ signal }) });
  const [editing, setEditing] = useState<{ item: StudioAnnouncement | null; repost: boolean } | null>(null);
  const [down, setDown] = useState<StudioAnnouncement | null>(null);
  const [expanded, setExpanded] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const refresh = async () => {
    await Promise.all([
      client.invalidateQueries({ queryKey }),
      client.invalidateQueries({ queryKey: announcementKeys.visitor(studioId) }),
      client.invalidateQueries({ queryKey: announcementKeys.summaries }),
      client.invalidateQueries({ queryKey: ['admin', 'studios'] }),
    ]);
  };
  const stale = async (error: unknown) => {
    if (announcementErrorKey(error) === 'studioAnnouncement.errors.STU-039') {
      await refresh(); setEditing(null); setDown(null);
      setMessage(t('studioAnnouncement.errors.STU-039'));
    }
  };
  const takeDown = useMutation({
    mutationFn: (item: StudioAnnouncement) => api.takeDown(item.id, item.version),
    onSuccess: async () => { setDown(null); setMessage(t('studioAnnouncement.takenDown')); await refresh(); },
    onError: stale,
  });
  const items = query.data?.items ?? [];
  const canWrite = mode !== 'moderation';
  const row = (item: StudioAnnouncement, ended = false) => <li data-announcement-row key={item.id} className="flex min-w-0 flex-col gap-3 border-b border-border px-2 py-4 sm:flex-row">
    <div className="min-w-0 flex-1 break-words">
      <div className="flex flex-wrap items-center gap-2">
        {item.pinned ? <span className="rounded-lg bg-warm px-2 text-xs font-semibold text-bg">{t('studioAnnouncement.pinned')}</span> : null}
        {item.state === 'SCHEDULED' ? <span className="rounded-lg border border-primary px-2 text-xs text-primary">{t('studioAnnouncement.scheduled')}</span> : null}
        <h3 className="min-w-0 break-words font-semibold text-text" style={{ overflowWrap: 'anywhere' }}>{item.title}</h3>
      </div>
      <div className="mt-1 text-sm text-text-muted"><AnnouncementBody body={item.body} /></div>
      <p className="mt-1 text-xs text-text-muted">{formatAnnouncementPeriod(item)}</p>
    </div>
    <div className="flex shrink-0 flex-wrap self-start justify-end gap-2">
      {canWrite ? <button type="button" disabled={ended && items.length >= 10} className={`${buttonClass('secondary')} min-h-11`} onClick={() => { setMessage(null); setEditing({ item, repost: ended }); }}>{t(ended ? 'studioAnnouncement.repost' : 'studioAnnouncement.edit')}</button> : null}
      {!ended ? <button type="button" className={`${buttonClass('secondary')} min-h-11`} onClick={() => { takeDown.reset(); setDown(item); }}>{t('studioAnnouncement.takeDown')}</button> : null}
    </div>
  </li>;
  return <section className="flex min-w-0 flex-col gap-4">
    {mode === 'owner' ? <p className="text-sm leading-relaxed text-text-muted">{t('studioAnnouncement.explanation')}</p> : null}
    {message ? <p role="status" className="text-sm text-text">{message}</p> : null}
    {query.isError ? <p role="alert" className="text-sm text-danger">{t(announcementErrorKey(query.error))}</p> : null}
    {query.isPending ? <p role="status">{t('admin.loading')}</p> : query.data ? <>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-text-muted">{t(canWrite ? 'studioAnnouncement.count' : 'studioAnnouncement.activeCount', { count: items.length })}</p>
        {canWrite ? <button type="button" disabled={items.length >= 10} aria-describedby={items.length >= 10 ? 'announcement-limit' : undefined} className={`${buttonClass('primary')} min-h-11`} onClick={() => { setMessage(null); setEditing({ item: null, repost: false }); }}>{t('studioAnnouncement.create')}</button> : null}
      </div>
      {canWrite && items.length >= 10 ? <p id="announcement-limit" className="text-sm text-text-muted">{t('studioAnnouncement.errors.STU-033')}</p> : null}
      {items.length ? <ul className="min-w-0 border-t border-border">{items.map(item => row(item))}</ul> : <p className="text-sm text-text-muted">{t('studioAnnouncement.empty')}</p>}
      {query.data.ended.length ? <>
        <button type="button" aria-expanded={expanded} className="min-h-11 self-start text-sm text-primary" onClick={() => setExpanded(!expanded)}>{t(expanded ? 'studioAnnouncement.hideEnded' : 'studioAnnouncement.ended', { count: query.data.ended.length })}</button>
        {expanded ? <ul>{query.data.ended.map(item => row(item, true))}</ul> : null}
      </> : null}
    </> : null}
    {editing ? <AnnouncementForm key={editing.item?.id ?? 'new'} item={editing.item} repost={editing.repost} items={items} now={now} api={api} onClose={() => setEditing(null)} onStale={stale} onSaved={async () => { setEditing(null); setMessage(t('studioAnnouncement.saved')); await refresh(); }} /> : null}
    {down ? <Modal hideCloseButton title={t('studioAnnouncement.confirmTitle')} onClose={() => { if (!takeDown.isPending) setDown(null); }}>
      <p className="break-words text-sm text-text-muted">{t('studioAnnouncement.confirmBody', { title: down.title })}</p>
      {takeDown.isError ? <p role="alert" className="text-sm text-danger">{t(announcementErrorKey(takeDown.error))}</p> : null}
      <div className="flex justify-end gap-3">
        <button type="button" disabled={takeDown.isPending} className={`${buttonClass('secondary')} min-h-11`} onClick={() => setDown(null)}>{t('studioAnnouncement.cancel')}</button>
        <button type="button" disabled={takeDown.isPending} className={`${buttonClass('dangerSolid')} min-h-11`} onClick={() => takeDown.mutate(down)}>{t('studioAnnouncement.confirm')}</button>
      </div>
    </Modal> : null}
  </section>;
}

function AnnouncementForm({ item, repost, items, now, api, onClose, onSaved, onStale }: {
  item: StudioAnnouncement | null; repost: boolean; items: StudioAnnouncement[]; now: () => number;
  api: typeof ownerAnnouncementApi; onClose: () => void; onSaved: () => Promise<void>; onStale: (error: unknown) => Promise<void>;
}) {
  const { t } = useTranslation();
  const base = useId();
  const titleRef = useRef<HTMLInputElement>(null);
  const today = kstToday(now());
  const initial = item ? repost ? repostAnnouncement(item, today) : item : { title: '', body: '', startDate: today, endDate: today, pinned: false };
  const [value, setValue] = useState<AnnouncementCreate>(initial);
  const [endDate, setEndDate] = useState(initial.endDate ?? today);
  const [touched, setTouched] = useState(false);
  const holder = (flag: 'pin' | 'open') => items.find(other => other.id !== item?.id && (flag === 'pin' ? other.pinned : other.endDate === null));
  const pinHolder = holder('pin');
  const openHolder = holder('open');
  const validation = validateAnnouncement(value, today);
  const save = useMutation({
    mutationFn: () => item ? api.edit(item.id, { ...normalizeAnnouncement(value), version: item.version }) : api.create(normalizeAnnouncement(value)),
    onSuccess: onSaved,
    onError: onStale,
  });
  const close = () => { if (!save.isPending) onClose(); };
  const submit = (event: FormEvent) => { event.preventDefault(); setTouched(true); if (validation) titleRef.current?.focus(); else if (!save.isPending) save.mutate(); };
  const inputClass = 'min-h-11 w-full min-w-0 rounded-lg border border-border bg-bg px-3 py-2 text-base text-text focus-visible:outline-primary disabled:opacity-50';
  const hint = (owner: StudioAnnouncement | undefined) => t(owner ? 'studioAnnouncement.holder' : 'studioAnnouncement.single', { title: owner?.title ?? '' });
  return <Modal maxWidth={tokens.layout.inventory.linkDialog} title={t(item && !repost ? 'studioAnnouncement.editTitle' : 'studioAnnouncement.createTitle')} onClose={close} closeInHeader initialFocusRef={titleRef}>
    <form data-announcement-form noValidate onSubmit={submit} className="flex min-w-0 flex-col gap-4">
      <div className="flex flex-col gap-2">
        <label htmlFor={`${base}-title`} className="text-sm text-text-muted">{t('studioAnnouncement.title')}</label>
        <input ref={titleRef} id={`${base}-title`} value={value.title} disabled={save.isPending} aria-required="true" aria-invalid={touched && validation === 'text'} aria-describedby={`${base}-title-count`} onChange={event => setValue({ ...value, title: event.target.value })} className={inputClass} />
        <span id={`${base}-title-count`} className="self-end text-xs text-text-muted">{t('studioAnnouncement.counter', { count: textLength(value.title), max: 40 })}</span>
      </div>
      <div className="flex flex-col gap-2">
        <label htmlFor={`${base}-body`} className="text-sm text-text-muted">{t('studioAnnouncement.body')}</label>
        <textarea id={`${base}-body`} value={value.body} disabled={save.isPending} rows={4} aria-describedby={`${base}-body-count`} onChange={event => setValue({ ...value, body: event.target.value })} className={`${inputClass} resize-y`} />
        <span id={`${base}-body-count`} className="self-end text-xs text-text-muted">{t('studioAnnouncement.counter', { count: textLength(value.body.replace(/\r\n?/gu, '\n')), max: 300 })}</span>
      </div>
      <fieldset className="flex min-w-0 flex-col gap-3">
        <legend className="mb-2 text-sm text-text-muted">{t('studioAnnouncement.dates')}</legend>
        <div className="grid min-w-0 grid-cols-2 gap-3">
          <label className="flex min-w-0 flex-col gap-1 text-xs text-text-muted">{t('studioAnnouncement.start')}<input type="date" value={value.startDate} max={addDays(today, 60)} disabled={save.isPending} onChange={event => setValue({ ...value, startDate: event.target.value })} className={inputClass} /></label>
          <label className="flex min-w-0 flex-col gap-1 text-xs text-text-muted">{t('studioAnnouncement.end')}<input type="date" value={endDate} min={value.startDate > today ? value.startDate : today} max={value.startDate ? addDays(value.startDate, 29) : undefined} disabled={save.isPending || value.endDate === null} onChange={event => { setEndDate(event.target.value); setValue({ ...value, endDate: event.target.value }); }} className={inputClass} /></label>
        </div>
        <label className="flex min-h-11 items-center gap-3 text-sm">
          <input type="checkbox" checked={value.endDate === null} disabled={save.isPending || (!!openHolder && value.endDate !== null)} aria-describedby={`${base}-open-hint`} className="size-5 shrink-0 accent-primary" onChange={event => setValue({ ...value, endDate: event.target.checked ? null : endDate })} />
          <span>{t('studioAnnouncement.openEnded')} <span id={`${base}-open-hint`} className="text-xs text-text-muted">{hint(openHolder)}</span></span>
        </label>
        <p className="text-xs leading-relaxed text-text-muted">{t('studioAnnouncement.dateHint')}</p>
      </fieldset>
      <label className="flex min-h-11 items-center gap-3 text-sm">
        <input type="checkbox" checked={value.pinned} disabled={save.isPending || (!!pinHolder && !value.pinned)} aria-describedby={`${base}-pin-hint`} className="size-5 shrink-0 accent-primary" onChange={event => setValue({ ...value, pinned: event.target.checked })} />
        <span>{t('studioAnnouncement.pin')} <span id={`${base}-pin-hint`} className="text-xs text-text-muted">{hint(pinHolder)}</span></span>
      </label>
      {touched && validation ? <p role="alert" className="text-sm text-danger">{t(validation === 'text' ? 'studioAnnouncement.textError' : 'studioAnnouncement.periodError')}</p> : null}
      {save.isError ? <p role="alert" className="text-sm text-danger">{t(announcementErrorKey(save.error))}</p> : null}
      <div className="flex justify-end gap-3 border-t border-border pt-4">
        <button type="button" disabled={save.isPending} className={`${buttonClass('secondary')} min-h-11`} onClick={close}>{t('studioAnnouncement.cancel')}</button>
        <button type="submit" disabled={save.isPending} className={`${buttonClass('primary')} min-h-11`}>{t(save.isPending ? 'studioAnnouncement.saving' : item && !repost ? 'studioAnnouncement.edit' : 'studioAnnouncement.post')}</button>
      </div>
    </form>
  </Modal>;
}
