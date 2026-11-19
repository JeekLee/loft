import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useReducer, type CSSProperties } from 'react';
import { useClockOffset } from '@/entities/connection';
import { gatheringApi, gatheringKeys, deriveGatheringState, formatGatheringTime, formatGatheringVenue, gatheringKindKeys, scheduleGatheringRefresh } from '@/entities/gathering';
import { useWorld } from '@/entities/world';
import { closeMessages, openGatheringBoard } from '@/features/game-shell';
import { useTranslation } from '@/shared/lib/i18n';
import { afterPhoneSheetClose } from '@/shared/ui/overlay';
import { tokens } from '@/shared/ui/tokens';
import { useCardVisibility } from './use-card-visibility';
import './messages-window.css';

/** Detail responses have no list clock envelope: reuse the same Pong offset as the playback engine (R17a). */
export function GatheringInviteCard({ gatheringId, body }: { gatheringId: string; body: string }) {
  const { t } = useTranslation();
  const world = useWorld();
  const { ref, visible } = useCardVisibility();
  const enabled = visible && body !== '';
  const offset = useClockOffset() ?? 0;
  const client = useQueryClient();
  const [, tick] = useReducer((n: number) => n + 1, 0);
  const query = useQuery({ queryKey: gatheringKeys.detail(gatheringId), queryFn: ({ signal }) => gatheringApi.detail(gatheringId, signal), enabled, retry: false, refetchOnMount: 'always', refetchOnWindowFocus: false });
  // A failed refresh must not expose data retained by React Query from an earlier successful read.
  const detail = query.isError ? undefined : query.data;
  const takenDown = body === '' || (detail !== undefined && ('takenDown' in detail || detail.cancelReason === 'TAKEDOWN'));
  const item = !takenDown && detail && 'title' in detail ? detail : undefined;
  const now = Date.now();
  const state = item ? deriveGatheringState(item, now, offset) : takenDown ? 'CANCELLED' : 'ENDED';
  const active = item !== undefined && (state === 'SCHEDULED' || state === 'LIVE');
  const boundary = active ? state === 'SCHEDULED' ? item.startsAt : item.endsAt : null;
  useEffect(() => {
    if (!boundary || !enabled) return;
    return scheduleGatheringRefresh({ serverNow: new Date(Date.now() + offset).toISOString(), nextChangeAt: boundary }, () => {
      // Re-derive immediately, even if this HTTP response is slow or fails; same-id requests dedupe.
      tick();
      void client.invalidateQueries({ queryKey: gatheringKeys.detail(gatheringId), exact: true }, { cancelRefetch: false });
    });
  }, [boundary, offset, client, gatheringId, enabled]);
  const loading = body !== '' && query.isPending;
  return <article ref={ref} data-invite-id={gatheringId} data-invite-state={loading ? 'LOADING' : takenDown ? 'TAKEDOWN' : state} className={`message-invite-card ${active ? 'message-invite-active' : 'message-invite-inactive'}`} style={{ '--invite-neon': tokens.color.neon } as CSSProperties}>
    {loading ? <div role="status" aria-label={t('message.loading')} className="flex flex-col gap-3" aria-busy="true"><span className="h-4 w-24 bg-border" /><span className="h-4 w-3/4 bg-border" /></div> : <>
      <p className={`text-xs font-semibold ${active ? 'text-primary' : 'text-text-muted'}`}>{t('message.invite.label')}</p>
      {item ? <>
        <h3 className="mt-2 text-base font-semibold">{item.title}</h3>
        <p className="mt-2 text-xs leading-relaxed text-text-muted">{formatGatheringTime(item, now + offset, true)} · {t(gatheringKindKeys[item.kind])}{active ? ` · ${formatGatheringVenue(item)}` : ''}</p>
        {active && item.description ? <p className="mt-3 whitespace-pre-wrap text-sm leading-relaxed text-text-muted">{item.description}</p> : null}
      </> : null}
      {active ? <button type="button" className="mt-3 min-h-12 w-full border border-primary/50 px-3 text-sm font-semibold text-primary hover:bg-primary/20" onClick={() => {
        if (state === 'LIVE' && item.venue.kind === 'STUDIO') world.visitGatheringStudio(item.id);
        else afterPhoneSheetClose(closeMessages, () => openGatheringBoard(item.id));
      }}>{t('message.invite.view')}</button> : <p className="mt-3 text-xs text-text-muted">{t(state === 'CANCELLED' ? 'message.invite.cancelled' : 'message.invite.ended')}</p>}
    </>}
  </article>;
}
