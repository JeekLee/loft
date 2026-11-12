import { type KeyboardEvent, useEffect, useId, useRef, useState } from "react";

import { useFriendBadge, useReceivedRequestCount } from "@/entities/friend";
import { useVisitFriend } from "@/features/friend-visit";
import { FriendsPanel } from "@/widgets/friends-panel";
import { useWorld } from "@/entities/world";
import { features } from "@/shared/config/features";
import { usePlaybackState } from "@/entities/playback";
import { usePhoneLayout } from "@/shared/lib/media";
import { useTranslation } from "@/shared/lib/i18n";
import { PeopleList, usePeopleCount } from "@/widgets/people-panel";
import { PlayQueue } from "@/widgets/play-queue";

const ALL_TABS = ["queue", "people", "friends"] as const;
type Tab = (typeof ALL_TABS)[number];

/** Shared studio / corridor / hall tabs (R12), including keyboard navigation and the received badge. */
export function HomePanelTabs({ withQueue = false, friendsSignal }: { withQueue?: boolean; friendsSignal?: number }) {
  const { t } = useTranslation();
  const world = useWorld();
  const visit = useVisitFriend();
  const equalTabs = usePhoneLayout() !== "desktop" && features.friends;
  useFriendBadge();
  const receivedCount = useReceivedRequestCount();
  const TABS: readonly Tab[] = withQueue ? (features.friends ? ALL_TABS : ["queue", "people"]) : ["people", "friends"];
  const [tab, setTab] = useState<Tab>(withQueue ? "queue" : "people");
  useEffect(() => { if (friendsSignal) setTab("friends"); }, [friendsSignal]);
  const queueCount = usePlaybackState((s) => s.state?.upcoming.length ?? 0);
  const peopleCount = usePeopleCount();
  const baseId = useId();
  const tabRefs = useRef<Record<Tab, HTMLButtonElement | null>>({ queue: null, people: null, friends: null });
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
    <div className="flex h-full min-h-0 flex-col">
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
            className={`flex ${equalTabs ? "flex-1 justify-center" : ""} ${features.friends ? "min-h-12" : "min-h-10"} items-center gap-2 border-b-2 px-3 text-sm ${
              tab === key ? "border-primary font-semibold text-text" : "border-transparent text-text-muted hover:text-text"
            }`}
          >
            {t(key === "queue" ? "playback.queue.tab" : key === "people" ? "world.people.tab" : "friends.tab")}
            {key === "friends" ? (receivedCount > 0 ? <span aria-label={t("friends.badge", { count: receivedCount })} className="bg-doorPlate-ORANGE px-1 text-xs font-semibold text-primary-on">{receivedCount}</span> : null) : <span className="text-xs font-normal text-text-muted">
              {key === "queue" ? t("playback.queue.count", { count: queueCount }) : t("world.people.count", { count: peopleCount })}
            </span>}
          </button>
        ))}
      </div>
      <div id={panelId} role="tabpanel" aria-labelledby={tabId(tab)} className="min-h-0 flex-1 overflow-hidden">
        {tab === "queue" ? (
          <PlayQueue />
        ) : tab === "friends" ? <FriendsPanel now={world.now} onVisit={visit} /> : (
          <div className="h-full overflow-y-auto p-2">
            <PeopleList />
          </div>
        )}
      </div>
    </div>
  );
}
