import { useId, useMemo, useState, useSyncExternalStore } from "react";

import { useWorldState, type WorldPerson } from "@/entities/world";
import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";

import { RelationChip } from "./PersonActions";
import { PersonMenu } from "./PersonMenu";
import { BlockedBadge, MutedMark, PersonMic } from "./PersonVoice";

/**
 * Right panel outside a studio (spec §8 B안, user decisions): only the 사람 tab — no chat tab, no chat
 * history (speech bubbles only). People on the same floor by name only; the `#tag` shows on hover,
 * keyboard focus or a tap (nothing essential is hover-only). Selects `people`, never `positions`, so
 * movement doesn't re-render it. With voice on (M3 V7, `VITE_FEATURE_VOICE`) each row also shows the mic
 * (꺼짐 / 켜짐 / 말하는 중), "차단됨" for someone I block, and — except on my own row — the `⋯` menu.
 */
export function PeoplePanel() {
  const { t } = useTranslation();
  const count = usePeopleCount();
  const tabId = useId();
  const panelId = useId();

  return (
    <div className="flex h-full min-h-0 flex-col">
      <div role="tablist" aria-label={t("world.panel.tabs")} className="flex border-b border-border px-2">
        <button
          id={tabId}
          type="button"
          role="tab"
          aria-selected="true"
          aria-controls={panelId}
          className="flex min-h-10 items-center gap-2 border-b-2 border-primary px-3 text-sm font-semibold text-text"
        >
          {t("world.people.tab")}
          <span className="text-xs font-normal text-text-muted">{t("world.people.count", { count })}</span>
        </button>
      </div>
      <div id={panelId} role="tabpanel" aria-labelledby={tabId} className="min-h-0 flex-1 overflow-y-auto p-2">
        <PeopleList />
      </div>
    </div>
  );
}

/** Me first, then by name (Korean collation) and tag. */
function usePeopleSorted() {
  const people = useWorldState((s) => s.people);
  const selfUserId = useWorldState((s) => s.selfUserId);
  return useMemo(() => {
    const collator = new Intl.Collator("ko");
    return Object.values(people).sort((a, b) => {
      if (a.userId === selfUserId) return -1;
      if (b.userId === selfUserId) return 1;
      return collator.compare(a.name, b.name) || a.tag.localeCompare(b.tag);
    });
  }, [people, selfUserId]);
}

/** How many people the 사람 tab lists (its label's count). */
export function usePeopleCount(): number {
  return useWorldState((s) => Object.keys(s.people).length);
}

/**
 * The 사람 tab's content without the tab itself: the studio panel (M5 P8) puts it under its own 큐 / 사람 tabs.
 */
export function PeopleList() {
  const { t } = useTranslation();
  const sorted = usePeopleSorted();
  const selfUserId = useWorldState((s) => s.selfUserId);
  /** M4: inside a studio the people are the room's (its snapshot replaced the floor's). */
  const inStudio = useWorldState((s) => s.studio !== null);
  return sorted.length === 0 ? (
    <p className="p-2 text-sm text-text-muted">{t(inStudio ? "world.people.emptyStudio" : "world.people.empty")}</p>
  ) : (
    <ul aria-label={t(inStudio ? "world.people.listLabelStudio" : "world.people.listLabel")} className="flex flex-col gap-0.5">
      {sorted.map((person) => (
        <li key={person.userId}>
          <PersonRow person={person} self={person.userId === selfUserId} />
        </li>
      ))}
    </ul>
  );
}

function subscribeVisibility(notify: () => void) {
  document.addEventListener("visibilitychange", notify);
  window.addEventListener("focus", notify);
  window.addEventListener("pageshow", notify);
  return () => {
    document.removeEventListener("visibilitychange", notify);
    window.removeEventListener("focus", notify);
    window.removeEventListener("pageshow", notify);
  };
}
const pageVisible = () => document.visibilityState === "visible";

function PersonRow({ person, self }: { person: WorldPerson; self: boolean }) {
  const { t } = useTranslation();
  const [hovered, setHovered] = useState(false);
  const [focused, setFocused] = useState(false);
  const [pinned, setPinned] = useState(false);
  const showTag = hovered || focused || pinned;
  const visible = useSyncExternalStore(subscribeVisibility, pageVisible);
  const connected = useWorldState((s) => s.status === "joined" || s.status === "joining" || s.status === "resyncing");
  // Render safety while the idempotent SetAway(false) travels to the server.
  const away = person.away && !(self && visible && connected);

  const nameButton = (
    <button
      type="button"
      aria-pressed={pinned}
      onClick={() => setPinned((p) => !p)}
      onPointerEnter={() => setHovered(true)}
      onPointerLeave={() => setHovered(false)}
      onFocus={() => setFocused(true)}
      onBlur={() => setFocused(false)}
      className={`flex ${features.friends ? "min-h-12" : "min-h-10"} w-full min-w-0 items-center gap-2 rounded-lg px-3 text-left transition-colors hover:bg-surface-raised aria-pressed:bg-surface-raised`}
    >
      <span className="flex min-w-0 items-baseline font-sans font-medium text-tag">
        <span data-person-name className={away ? "truncate font-sans text-tag text-text" : "truncate text-text"}>
          {person.name}
        </span>
        {showTag ? <span className="text-primary">{`#${person.tag}`}</span> : null}
      </span>
      {!self && features.friends ? <RelationChip userId={person.userId} /> : null}
      {away ? <span className="shrink-0 text-xs text-text-muted">{t("world.people.away")}</span> : null}
      {self ? <span className="ml-auto shrink-0 text-xs text-text-muted">{t("world.people.self")}</span> : null}
    </button>
  );

  // Read at render (a build-time value; tests mock the module per case).
  if (!features.voice && !features.friends) return nameButton;
  return (
    <div className="flex items-center gap-1">
      {features.voice ? <PersonMic userId={person.userId} /> : null}
      <div className="min-w-0 flex-1">{nameButton}</div>
      {self ? null : (
        <>
          {features.voice ? <><MutedMark userId={person.userId} /><BlockedBadge userId={person.userId} /></> : null}
          <PersonMenu person={person} />
        </>
      )}
    </div>
  );
}
