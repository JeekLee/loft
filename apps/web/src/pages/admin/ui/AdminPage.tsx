import { StudioAnnouncementsTab } from "./StudioAnnouncementsTab";
import { StudioPlaylistsTab } from "./StudioPlaylistsTab";
import { type KeyboardEvent, useId, useRef, useState } from "react";
import { Link } from "react-router";

import { features } from "@/shared/config/features";
import { routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { Wordmark } from "@/shared/ui/wordmark";

import { ApplicationsTab } from "./ApplicationsTab";
import { HallPlaylistTab } from "./HallPlaylistTab";
import { NoticesTab } from "./NoticesTab";
import { PublicStudiosTab } from "./PublicStudiosTab";
import { ReportsTab } from "./ReportsTab";
import { StudiosTab } from "./StudiosTab";

const ALL_TABS = ["applications", "studios", "public", "hall", "studioPlaylists", "studioAnnouncements", "reports", "notices"] as const;
type Tab = (typeof ALL_TABS)[number];
/** Only the 1층 플레이리스트 tab depends on playback (M5 P9); notices are always available. */
const TABS: readonly Tab[] = ALL_TABS.filter(tab => (tab !== "studioAnnouncements" || features.studioNotices) && (tab !== "hall" || features.playback) && (tab !== "studioPlaylists" || features.playback && features.studioPlaylist));

/**
 * `/admin` (ADMIN only, behind the admin guard): 신청 (approve / reject with a reason), 분양 작업실 (revoke
 * with a reason), 공개 작업실 (playback on: now playing, queue, skip / delete any song, D; off: the M4 placeholder),
 * 1층 플레이리스트 (playback on), 신고 and 공지 (M11 N6). Tabs follow the WAI-ARIA tabs pattern (arrow keys, Home/End).
 */
export function AdminPage() {
  const { t } = useTranslation();
  const baseId = useId();
  const [tab, setTab] = useState<Tab>("applications");
  const tabRefs = useRef(new Map<Tab, HTMLButtonElement>());

  const select = (next: Tab) => {
    setTab(next);
    tabRefs.current.get(next)?.focus();
  };

  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    const index = TABS.indexOf(tab);
    const target =
      event.key === "ArrowRight"
        ? TABS[(index + 1) % TABS.length]
        : event.key === "ArrowLeft"
          ? TABS[(index - 1 + TABS.length) % TABS.length]
          : event.key === "Home"
            ? TABS[0]
            : event.key === "End"
              ? TABS[TABS.length - 1]
              : undefined;
    if (target === undefined) return;
    event.preventDefault();
    select(target);
  };

  const tabId = (name: Tab) => `${baseId}-tab-${name}`;
  const panelId = (name: Tab) => `${baseId}-panel-${name}`;

  return (
    <div className="flex min-h-full flex-col bg-bg">
      <header className="flex items-center justify-between gap-4 border-b border-border px-6 py-4">
        <Wordmark size="compact" as="span" />
        <Link to={routePaths.home} className="flex min-h-10 items-center text-sm text-text-muted hover:text-text">
          {t("admin.backHome")}
        </Link>
      </header>
      <main className={`mx-auto flex w-full ${features.studioNotices || tab === "studioPlaylists" ? "max-w-6xl" : "max-w-3xl"} flex-col gap-6 px-4 py-8 sm:px-6 sm:py-10`}>
        <h1 className="font-sans font-semibold text-xl text-text">{t("admin.title")}</h1>
        <div
          role="tablist"
          aria-label={t("admin.tabs.label")}
          onKeyDown={onKeyDown}
          className="flex flex-wrap gap-1 border-b border-border"
        >
          {TABS.map((name) => {
            const selected = name === tab;
            return (
              <button
                key={name}
                ref={(element) => {
                  if (element) tabRefs.current.set(name, element);
                  else tabRefs.current.delete(name);
                }}
                type="button"
                role="tab"
                id={tabId(name)}
                aria-selected={selected}
                // Only the selected tab's panel is rendered (final review M18).
                aria-controls={selected ? panelId(name) : undefined}
                tabIndex={selected ? 0 : -1}
                onClick={() => setTab(name)}
                className={`-mb-px min-h-11 border-b-2 px-4 text-sm transition-colors ${
                  selected ? "border-primary font-semibold text-text" : "border-transparent text-text-muted hover:text-text"
                }`}
              >
                {t(`admin.tabs.${name}`)}
              </button>
            );
          })}
        </div>
        <div role="tabpanel" id={panelId(tab)} aria-labelledby={tabId(tab)} tabIndex={0} className={`mx-auto w-full outline-none ${tab === "studioPlaylists" || tab === "studioAnnouncements" ? "max-w-6xl" : "max-w-3xl"}`}>
          {tab === "applications" ? <ApplicationsTab /> : null}
          {tab === "studios" ? <StudiosTab /> : null}
          {tab === "public" ? (
            features.playback ? (
              <PublicStudiosTab />
            ) : (
              <p className="text-sm text-text-muted">{t("admin.public.placeholder")}</p>
            )
          ) : null}
          {tab === "hall" ? <HallPlaylistTab /> : null}
          {tab === "studioPlaylists" ? <StudioPlaylistsTab /> : null}
          {tab === "studioAnnouncements" ? <StudioAnnouncementsTab /> : null}
          {tab === "reports" ? <ReportsTab /> : null}
          {tab === "notices" ? <NoticesTab /> : null}
        </div>
      </main>
    </div>
  );
}
