import { GameHud } from "@/widgets/game-hud";
import { QuickBar } from "@/widgets/quick-bar";
import { InventoryWindowHost } from "@/widgets/inventory-window";
import { Link } from "react-router";

import { usePerformState } from "@/entities/perform";
import { HALL_CHANNEL, usePlaybackState } from "@/entities/playback";
import { DisplayName, isOnboarded, useViewer } from "@/entities/viewer";
import { useWorldState } from "@/entities/world";
import { BubbleInput } from "@/features/bubble-input";
import { ElevatorDialog } from "@/features/elevator";
import { EmoteBar } from "@/features/emote-bar";
import { MicButton, StartAudioPill } from "@/features/mic-toggle";
import { ReportDialogHost } from "@/features/report-user";
import { StudioPasswordDialog } from "@/features/studio-entry";
import { TalkbackButton } from "@/features/talkback";
import { features } from "@/shared/config/features";
import { routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { Toaster } from "@/shared/ui/toast";
import { Wordmark } from "@/shared/ui/wordmark";
import { ConnectionIndicator } from "@/widgets/connection-indicator";
import { HallMusicBar } from "@/widgets/hall-music-bar";
import { NowPlaying } from "@/widgets/now-playing";
import { PerformTurnNotice } from "@/widgets/perform-lyrics";
import { PeoplePanel } from "@/widgets/people-panel";
import { StudioNoticeCards } from "@/widgets/studio-notice";
import { WorldLayout } from "@/widgets/world-layout";
import { WorldMap } from "@/widgets/world-map";
import { WorldNotice } from "@/widgets/world-notice";

import { StudioPanel } from "./StudioPanel";

/**
 * The world screen (spec §8 B안): map on the left with the bubble input and emote bar under it, the 사람
 * panel on the right (a drawer below 900px), the viewer's `name#tag` top right linking to settings. With voice on
 * (M3 V7, `VITE_FEATURE_VOICE`): the mic toggle left of the emote bar, "소리 켜기" over the map while the browser
 * blocks playback, and the toasts (mic permission guidance, report filed). With playback on (M5 P8,
 * `VITE_FEATURE_PLAYBACK`) the panel inside a studio is 지금 재생 + the 큐 / 사람 tabs, and on floor 1 outside the rooms it
 * starts with the "♪ 1층 음악" strip (P9).
 */
export function HomePage() {
  const { t } = useTranslation();
  const { data: viewer } = useViewer();
  const hallPlaying = usePlaybackState((s) => s.channelId === HALL_CHANNEL && s.presentedNowPlaying !== null);
  const hallVideo = usePlaybackState((s) => s.channelId === HALL_CHANNEL && s.presentedNowPlaying?.item.source === "YOUTUBE");
  const stage = usePerformState((s) => s.active);
  const self = useWorldState((s) => s.selfUserId);
  const performing = features.perform && stage !== null && stage.performerUserId === self;
  const inStudio = useWorldState((s) => s.studio !== null);

  const studioName = useWorldState(s => s.studio?.name);
  const floorNumber = useWorldState(s => s.floor?.number);
  const title = usePlaybackState(s => s.presentedNowPlaying?.item.title);
  const people = useWorldState(s => Object.keys(s.people).length);

  return (
    <>
      <WorldLayout
        floating={features.uiV2}
        hud={<GameHud connection={<ConnectionIndicator />} />}
        summary={title ?? (inStudio ? studioName : floorNumber === 1 ? t("shell.hall") : t("shell.people", { count: people }))}
        panelRequired={performing || (!features.uiV2 && features.playback && !inStudio && hallVideo)}
        header={
          <>
            <Wordmark size="compact" as="h1" />
            <div className="flex min-w-0 items-center gap-3">
              {/* Diagnostic only; on narrow screens the name keeps the room. */}
              <div className="hidden sm:block">
                <ConnectionIndicator />
              </div>
              {features.studios && viewer?.role === "ADMIN" ? (
                <Link
                  to={routePaths.admin}
                  className="flex min-h-10 shrink-0 items-center whitespace-nowrap rounded-lg border border-border px-3 text-sm text-text-muted transition-colors hover:border-primary hover:text-text"
                >
                  {t("home.openAdmin")}
                </Link>
              ) : null}
              {isOnboarded(viewer) ? (
                <Link
                  to={routePaths.settings}
                  aria-label={t("home.openSettings", { display: viewer.nickname.display })}
                  className="flex min-h-10 shrink-0 items-center whitespace-nowrap rounded-lg border border-border bg-surface px-3 transition-colors hover:border-primary"
                >
                  <DisplayName nickname={viewer.nickname} />
                </Link>
              ) : null}
            </div>
          </>
        }
        map={insets => <WorldMap safeInsets={insets} />}
        overlay={
          <div className="flex flex-col items-center gap-2">
            {features.voice || features.playback ? <StartAudioPill /> : null}
            {features.studios ? <StudioNoticeCards /> : null}
            <WorldNotice />
            {features.perform ? <PerformTurnNotice /> : null}
          </div>
        }
        controls={features.uiV2 ? <QuickBar /> :
          <>
            {features.voice ? (
              <div className="flex flex-wrap items-start justify-center gap-2">
                <MicButton />
                <EmoteBar />
                {features.perform ? <TalkbackButton /> : null}
              </div>
            ) : (
              <EmoteBar />
            )}
            <BubbleInput />
          </>
        }
        panel={
          !features.playback ? (
            <PeoplePanel />
          ) : inStudio ? (
            <StudioPanel />
          ) : (
            // Floor 1 outside the rooms: the hall strip on top (it hides itself elsewhere).
            <div className="flex h-full min-h-0 flex-col">
              {hallPlaying ? <NowPlaying hall /> : null}
              <HallMusicBar />
              <div className="min-h-0 flex-1">
                <PeoplePanel />
              </div>
            </div>
          )
        }
      />
      {features.uiV2 ? <InventoryWindowHost /> : null}
      <ElevatorDialog />
      {features.studios ? <StudioPasswordDialog /> : null}
      {features.voice ? (
        <>
          <ReportDialogHost />
          <Toaster />
        </>
      ) : null}
    </>
  );
}
