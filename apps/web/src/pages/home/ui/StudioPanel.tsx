import { type KeyboardEvent, useId, useRef, useState } from "react";

import { usePerformState } from "@/entities/perform";
import { useWorldState } from "@/entities/world";
import { features } from "@/shared/config/features";
import { PerformLyrics } from "@/widgets/perform-lyrics";
import { usePlaybackState } from "@/entities/playback";
import { useTranslation } from "@/shared/lib/i18n";
import { NowPlaying } from "@/widgets/now-playing";
import { PeopleList, usePeopleCount } from "@/widgets/people-panel";
import { PlayQueue } from "@/widgets/play-queue";

const TABS = ["queue", "people"] as const;
type Tab = (typeof TABS)[number];

/**
 * The right panel inside a studio with playback on (spec §8 B안, plan P8): 지금 재생 on top, then the 큐 / 사람 tabs
 * (큐 first). 사람 is the same list as outside a studio. Arrow keys move between the tabs (WAI-ARIA tabs).
 */
export function StudioPanel() {
  const { t } = useTranslation();
  const stage = usePerformState((s) => s.active);
  const self = useWorldState((s) => s.selfUserId);
  const performing = features.perform && stage !== null && stage.performerUserId === self;
  const [tab, setTab] = useState<Tab>("queue");
  const playing = usePlaybackState(s => s.presentedNowPlaying !== null);
  const queueCount = usePlaybackState((s) => s.state?.upcoming.length ?? 0);
  const peopleCount = usePeopleCount();
  const baseId = useId();
  const tabRefs = useRef<Record<Tab, HTMLButtonElement | null>>({ queue: null, people: null });
  const tabId = (key: Tab) => `${baseId}-tab-${key}`;
  const panelId = `${baseId}-panel`;

  const onKeyDown = (event: KeyboardEvent<HTMLButtonElement>) => {
    if (event.key !== "ArrowLeft" && event.key !== "ArrowRight") return;
    event.preventDefault();
    const next = TABS[(TABS.indexOf(tab) + (event.key === "ArrowRight" ? 1 : TABS.length - 1)) % TABS.length]!;
    setTab(next);
    tabRefs.current[next]?.focus();
  };

  return (
    <div className="flex h-full min-h-0 flex-col" style={features.uiV2 ? { height: "auto", minHeight: "100%" } : undefined}>
      {!features.uiV2 || playing || performing ? <NowPlaying media={performing ? <PerformLyrics /> : undefined} /> : null}
      <div role="tablist" aria-label={t("world.panel.tabs")} className="flex border-b border-border px-2">
        {TABS.map((key) => (
          <button
            key={key}
            ref={(el) => {
              tabRefs.current[key] = el;
            }}
            id={tabId(key)}
            type="button"
            role="tab"
            aria-selected={tab === key}
            aria-controls={panelId}
            tabIndex={tab === key ? 0 : -1}
            onClick={() => setTab(key)}
            onKeyDown={onKeyDown}
            className={`flex min-h-10 items-center gap-2 border-b-2 px-3 text-sm ${
              tab === key ? "border-primary font-semibold text-text" : "border-transparent text-text-muted hover:text-text"
            }`}
          >
            {t(key === "queue" ? "playback.queue.tab" : "world.people.tab")}
            <span className="text-xs font-normal text-text-muted">
              {key === "queue" ? t("playback.queue.count", { count: queueCount }) : t("world.people.count", { count: peopleCount })}
            </span>
          </button>
        ))}
      </div>
      <div id={panelId} role="tabpanel" aria-labelledby={tabId(tab)} className="min-h-0 flex-1 overflow-hidden">
        {tab === "queue" ? (
          <PlayQueue />
        ) : (
          <div className="h-full overflow-y-auto p-2">
            <PeopleList />
          </div>
        )}
      </div>
    </div>
  );
}
