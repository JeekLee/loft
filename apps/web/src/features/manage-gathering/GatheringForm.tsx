import { useMutation } from '@tanstack/react-query';
import { useId, useRef, useState, type FormEvent, type CSSProperties } from 'react';
import { deriveGatheringState, gatheringKindKeys, kstParts, systemNow, type Gathering, type GatheringFormValue, type gatheringManagementApi } from '@/entities/gathering';
import { features } from '@/shared/config/features';
import { useTranslation } from '@/shared/lib/i18n';
import { buttonClass } from '@/shared/ui/button';
import { Modal } from '@/shared/ui/modal';
import { tokens } from '@/shared/ui/tokens';
import './form.css';
import { gatheringErrorKey, gatheringTextLength, normalizeGathering, validateGathering } from './model';
const scheduleFields = [{ id: 'date', key: 'gathering.date' }, { id: 'start', key: 'gathering.start' }, { id: 'end', key: 'gathering.end' }] as const;
const kinds = ['PERFORMANCE', 'LISTENING', 'JAM', 'MEETUP'] as const;
export function GatheringForm({ item, items = [], friendCount, admin = false, api, now = systemNow, onClose, onSaved, onStale }: {
  item: Gathering | null; items?: Gathering[]; friendCount: number; admin?: boolean; api: ReturnType<typeof gatheringManagementApi>; now?: () => number;
  onClose: () => void; onSaved: () => Promise<void>; onStale: (error: unknown) => Promise<void>;
}) {
  const { t } = useTranslation();
  const id = useId();
  const titleRef = useRef<HTMLInputElement>(null);
  const [clientId] = useState(() => crypto.randomUUID());
  const [value, setValue] = useState<GatheringFormValue>(() => ({ title: item?.title ?? '', kind: item?.kind ?? 'PERFORMANCE', description: item?.description ?? '', date: kstParts(item?.startsAt ?? now()).slice(0, 10), start: item ? kstParts(item.startsAt).slice(11, 16) : '', end: item ? kstParts(item.scheduledEndsAt).slice(11, 16) : '', notifyFriends: false }));
  const [touched, setTouched] = useState(false);
  const save = useMutation({ mutationFn: async () => { if (item) await api.edit(item.id, { ...normalizeGathering(value), version: item.version }); else await api.create({ ...normalizeGathering(value), notifyFriends: !admin && features.messages && friendCount > 0 && value.notifyFriends, clientId }); }, onSuccess: onSaved, onError: onStale });
  const currentNow = now();
  const currentItem = item ? { ...item, state: deriveGatheringState(item, currentNow) } : null;
  const validation = validateGathering(value, currentNow, currentItem, items);
  const close = () => { if (!save.isPending) onClose(); };
  const submit = (event: FormEvent) => {
    event.preventDefault(); setTouched(true);
    const at = now();
    const current = item ? { ...item, state: deriveGatheringState(item, at) } : null;
    const error = validateGathering(value, at, current, items);
    if (!error && !save.isPending) save.mutate();
  };
  const inputClass = 'min-h-11 w-full min-w-0 rounded-lg border border-border bg-bg px-3 py-2 text-base text-text focus-visible:outline-primary disabled:opacity-50';
  return <Modal maxWidth={tokens.layout.inventory.linkDialog} title={t(item ? 'gathering.editTitle' : 'gathering.createTitle')} onClose={close} closeInHeader initialFocusRef={titleRef}>
    <form noValidate onSubmit={submit} className="gathering-form flex min-w-0 flex-col gap-4" style={{ '--gathering-control': tokens.target.windowControl } as CSSProperties}>
      <div className="flex flex-col gap-2">
        <label htmlFor={`${id}-title`} className="text-sm text-text-muted">{t('gathering.title')}</label>
        <input id={`${id}-title`} ref={titleRef} value={value.title} aria-required="true" aria-invalid={touched && validation === 'GTH-001'} aria-describedby={`${id}-title-count`} disabled={save.isPending} onChange={event => setValue({ ...value, title: event.target.value })} className={inputClass} />
        <span id={`${id}-title-count`} className="self-end text-xs text-text-muted">{t('gathering.counter', { count: gatheringTextLength(value.title), max: 40 })}</span>
      </div>
      <fieldset className="gathering-segment flex flex-wrap gap-2">
        <legend className="mb-2 text-sm text-text-muted">{t('gathering.kind')}</legend>
        {kinds.map(kind => <label key={kind} className={`flex min-h-11 cursor-pointer focus-within:outline focus-within:outline-primary items-center gap-2 rounded-lg border px-3 text-sm ${value.kind === kind ? 'border-primary bg-surface-raised text-text' : 'border-border text-text-muted'}`}><input type="radio" name={`${id}-kind`} value={kind} checked={value.kind === kind} disabled={save.isPending} onChange={() => setValue({ ...value, kind })} className="sr-only" />{t(gatheringKindKeys[kind])}</label>)}
      </fieldset>
      <div className="flex flex-col gap-2">
        <label htmlFor={`${id}-description`} className="text-sm text-text-muted">{t('gathering.description')}</label>
        <textarea id={`${id}-description`} rows={3} value={value.description} aria-describedby={`${id}-description-count`} disabled={save.isPending} onChange={event => setValue({ ...value, description: event.target.value })} className={`${inputClass} resize-y`} />
        <span id={`${id}-description-count`} className="self-end text-xs text-text-muted">{t('gathering.counter', { count: gatheringTextLength(value.description), max: 300 })}</span>
      </div>
      <fieldset className="flex min-w-0 flex-col gap-3">
        <legend className="mb-2 text-sm text-text-muted">{t('gathering.when')}</legend>
        <div className="gathering-schedule grid min-w-0 gap-2">
          {scheduleFields.map(({ id: field, key }) => <label key={field} className="flex min-w-0 flex-col gap-1 text-xs text-text-muted">{t(key)}<input type={field === 'date' ? 'date' : 'time'} aria-required="true" value={value[field]} readOnly={currentItem?.state === 'LIVE' && field !== 'end'} disabled={save.isPending} onChange={event => setValue({ ...value, [field]: event.target.value })} className={inputClass} /></label>)}
        </div>
        <p className="text-xs leading-relaxed text-text-muted">{t('gathering.scheduleHint')}</p>
      </fieldset>
      {!item && !admin && features.messages ? <label className="flex min-h-11 items-start gap-3 border-t border-border pt-4 text-sm">
        <input type="checkbox" checked={!!value.notifyFriends} disabled={save.isPending || friendCount === 0} onChange={event => setValue({ ...value, notifyFriends: event.target.checked })} aria-describedby={`${id}-notify-hint`} className="size-5 shrink-0 accent-primary" />
        <span>{t('gathering.notify')}<span id={`${id}-notify-hint`} className="mt-1 block text-xs leading-relaxed text-text-muted">{t(friendCount === 0 ? 'gathering.noFriends' : 'gathering.notifyHint', { count: friendCount })}</span></span>
      </label> : null}
      {touched && validation ? <p role="alert" className="text-sm text-danger">{t(`gathering.errors.${validation}`)}</p> : null}
      {save.isError ? <p role="alert" className="text-sm text-danger">{t(gatheringErrorKey(save.error))}</p> : null}
      <div className="flex justify-end gap-3 border-t border-border pt-4">
        <button type="button" disabled={save.isPending} className={`${buttonClass('secondary')} min-h-11`} onClick={close}>{t('gathering.cancel')}</button>
        <button type="submit" disabled={save.isPending} className={`${buttonClass('primary')} min-h-11`}>{t(save.isPending ? 'gathering.saving' : item ? 'gathering.save' : 'gathering.submit')}</button>
      </div>
    </form>
  </Modal>;
}
