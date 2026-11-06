import { useMyStudio } from "@/entities/studio";
import { usePerformState } from "@/entities/perform";
import { HALL_CHANNEL, usePlaybackState } from "@/entities/playback";
import { useWorldState } from "@/entities/world";

import { ElevatorDialog } from "@/features/elevator";
import { StartAudioPill } from "@/features/mic-toggle";
import { openReportDoorPhoto, ReportDialogHost } from "@/features/report-user";
import { StudioPasswordDialog } from "@/features/studio-entry";

import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";

import { GameHud } from "@/widgets/game-hud";
import { QuickBar } from "@/widgets/quick-bar";
import { BoardWindow } from "@/widgets/board-window";
import { StudioComputer } from "@/widgets/studio-computer";
import { InventoryWindowHost } from "@/widgets/inventory-window";
import { ConnectionIndicator } from "@/widgets/connection-indicator";
import { HallMusicBar } from "@/widgets/hall-music-bar";
import { MiniPlayer, NowPlaying } from "@/widgets/now-playing";
import { PerformTurnNotice } from "@/widgets/perform-lyrics";
import { PeoplePanel } from "@/widgets/people-panel";
import { StudioNoticeCards } from "@/widgets/studio-notice";
import { WorldLayout } from "@/widgets/world-layout";
import { WorldMap } from "@/widgets/world-map";
import { WorldNotice } from "@/widgets/world-notice";

import { StudioPanel } from "./StudioPanel";

/** Full-screen world with HUD, quick bar and a floating media/people panel. */
export function HomePage() {
  const { t } = useTranslation();
  const studioNotices = useMyStudio(features.studios).data?.notices ?? [];
  const hallPlaying = usePlaybackState((s) => s.channelId === HALL_CHANNEL && s.presentedNowPlaying !== null);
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
        hud={<GameHud connection={<ConnectionIndicator />} />}
        summary={title ?? (inStudio ? studioName : floorNumber === 1 ? t("shell.hall") : t("shell.people", { count: people }))}
        miniPlayer={onOpen => <MiniPlayer onOpen={onOpen} />}
        panelTitle={t(inStudio ? "shell.studioPanel" : floorNumber === 1 ? "shell.hallPanel" : "world.people.tab")}
        panelRequired={performing}
        map={insets => <WorldMap safeInsets={insets} onReportDoorPhoto={features.studioManagement ? openReportDoorPhoto : undefined} />}
        overlay={
          <div className="flex flex-col items-center gap-2">
            {features.voice || features.playback ? <StartAudioPill /> : null}
            {features.perform ? <PerformTurnNotice /> : null}
          </div>
        }
        notices={<WorldNotice hasPersistent={features.studios && studioNotices.length > 0} persistent={<StudioNoticeCards />} />}
        controls={<QuickBar />}
        panel={
          !features.playback ? (
            <PeoplePanel />
          ) : inStudio ? (
            <StudioPanel />
          ) : (
            // Floor 1 outside the rooms: the hall strip on top (it hides itself elsewhere).
            <div data-floor-panel className="flex h-full min-h-0 flex-col">
              {hallPlaying ? <NowPlaying hall /> : null}
              <HallMusicBar withMetadata={false} />
              <div className="min-h-0 flex-1">
                <PeoplePanel />
              </div>
            </div>
          )
        }
      />
      <InventoryWindowHost />
      <BoardWindow />
      {features.studios ? <StudioComputer /> : null}
      <ElevatorDialog />
      {features.studios ? <StudioPasswordDialog /> : null}
      {features.voice ? <ReportDialogHost /> : null}
    </>
  );
}
