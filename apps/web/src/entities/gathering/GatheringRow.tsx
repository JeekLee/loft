import type { CSSProperties, ReactNode } from 'react';
import { useTranslation } from '@/shared/lib/i18n';
import { tokens } from '@/shared/ui/tokens';
import { gatheringKindKeys, gatheringStateKeys, deriveGatheringState, formatGatheringTime, formatGatheringVenue } from './model';
import type { Gathering } from './types';
import './gathering.css';
export function GatheringRow({ item, now, offset = 0, venue = false, children, detail, compact = false, focused = false }: { item: Gathering; now: number; offset?: number; venue?: boolean; children?: ReactNode; detail?: ReactNode; compact?: boolean; focused?: boolean }) {
  const { t } = useTranslation();
  const state = deriveGatheringState(item, now, offset);
  const [start, end] = formatGatheringTime(item, now + offset).split('~ ');
  return <li data-gathering-id={item.id} data-focused={focused || undefined} data-state={state} className="gathering-row" style={{ '--gathering-neon': tokens.color.neon, '--gathering-time-width': compact ? tokens.layout.gathering.adminTime : tokens.layout.gathering.time, '--gathering-target': tokens.target.windowControl } as CSSProperties}>
    <p className="gathering-time"><span className="block font-semibold text-text">{start}</span><span className="block">{`~ ${end}`}</span></p>
    <div className="min-w-0">
      <div className="flex flex-wrap items-center gap-2">
        {state !== 'SCHEDULED' ? <span className={`gathering-chip ${state === 'LIVE' ? 'gathering-live' : ''}`}>{t(gatheringStateKeys[state])}</span> : null}
        <span className="gathering-chip text-primary">{t(gatheringKindKeys[item.kind])}</span>
      </div>
      <h3 className="mt-1 break-words text-base font-semibold">{item.title}</h3>
      {item.description ? <p className="mt-1 whitespace-pre-wrap break-words text-sm text-text-muted">{item.description}</p> : null}
      {detail}
      {venue ? <p className="mt-2 text-xs text-primary">{formatGatheringVenue(item)}</p> : null}
    </div>
    {children ? <div className="gathering-actions">{children}</div> : null}
  </li>;
}
