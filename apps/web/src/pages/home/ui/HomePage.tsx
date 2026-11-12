import { useEffect, useState } from "react";
import { notificationItems, useNotifications } from "@/entities/notification";
import { useMyStudio } from "@/entities/studio";
import { usePerformState } from "@/entities/perform";
import { usePlaybackState } from "@/entities/playback";
import { useWorld, useWorldState } from "@/entities/world";

import { ElevatorDialog } from "@/features/elevator";
import { StartAudioPill } from "@/features/mic-toggle";
import { openReportDoorPhoto, ReportDialogHost } from "@/features/report-user";
import { StudioAnnouncements } from "@/features/studio-announcement";
import { StudioPasswordDialog } from "@/features/studio-entry";

import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";

import { NotificationInbox } from "@/widgets/notification-inbox";
import { GameHud } from "@/widgets/game-hud";
import { QuickBar } from "@/widgets/quick-bar";
import { BoardWindow } from "@/widgets/board-window";
import { StudioComputer } from "@/widgets/studio-computer";
import { InventoryWindowHost } from "@/widgets/inventory-window";
import { ConnectionIndicator } from "@/widgets/connection-indicator";
import { MiniPlayer } from "@/widgets/now-playing";
import { PerformTurnNotice } from "@/widgets/perform-stage";
import { StudioNoticeCards } from "@/widgets/studio-notice";
import { WorldLayout } from "@/widgets/world-layout";
import { WorldMap } from "@/widgets/world-map";
import { PersonPopover, type PersonClick } from "@/widgets/people-panel";
import { WorldNotice } from "@/widgets/world-notice";

import { FloorPanel } from "./FloorPanel";
import { StudioPanel } from "./StudioPanel";

/** Full-screen world with HUD, quick bar and a floating media/people panel. */
export function HomePage() {
  const { t } = useTranslation();
  const world = useWorld();
  const [friendsSignal, setFriendsSignal] = useState(0);
  const [personClick, setPersonClick] = useState<PersonClick | null>(null);
  const [entrySuccess, setEntrySuccess] = useState(0);
  useEffect(() => world.onStudioEntered(visit => { setPersonClick(null); if (features.friends && visit) setEntrySuccess(value => value + 1); }), [world]);
  const notifications = useNotifications(features.notifications);
  const hasStudioNotifications = notificationItems(notifications.data).some(item => !item.read && item.kind.startsWith("STUDIO_"));
  const studioNotices = useMyStudio(features.studios).data?.notices ?? [];
  const stage = usePerformState((s) => s.active);
  const self = useWorldState((s) => s.selfUserId);
  const performing = features.perform && stage !== null && stage.performerUserId === self;
  const inStudio = useWorldState((s) => s.studio !== null);

  const studioName = useWorldState(s => s.studio?.name);
  const floorNumber = useWorldState(s => s.floor?.number);
  const title = usePlaybackState(s => s.presentedNowPlaying?.item.title);
  const people = useWorldState(s => Object.keys(s.people).length);
  const panelContent = !features.playback || !inStudio ? <FloorPanel friendsSignal={friendsSignal} /> : <StudioPanel friendsSignal={friendsSignal} />;

  return (
    <>
      <WorldLayout openPanelSignal={friendsSignal} closePanelSignal={entrySuccess}
        hud={<GameHud connection={<ConnectionIndicator />} notification={features.notifications ? <NotificationInbox onOpenFriends={() => setFriendsSignal(n => n + 1)} /> : undefined} />}
        summary={title ?? (inStudio ? studioName : floorNumber === 1 ? t("shell.hall") : t("shell.people", { count: people }))}
        miniPlayer={onOpen => <MiniPlayer onOpen={onOpen} />}
        panelTitle={t(inStudio ? "shell.studioPanel" : floorNumber === 1 ? "shell.hallPanel" : "world.people.tab")}
        panelRequired={performing}
        map={insets => <WorldMap onPersonClicked={features.friends ? (userId, anchor) => setPersonClick({ userId, anchor }) : undefined} safeInsets={insets} onReportDoorPhoto={features.studioManagement ? openReportDoorPhoto : undefined} />}
        overlay={
          <div className="flex flex-col items-center gap-2">
            {features.voice || features.playback ? <StartAudioPill /> : null}
            {features.perform ? <PerformTurnNotice /> : null}
          </div>
        }
        notices={<WorldNotice hasPersistent={features.studios && (features.notifications ? hasStudioNotifications : studioNotices.length > 0)} persistent={<StudioNoticeCards />} />}
        controls={<QuickBar />}
        panel={features.studioNotices ? <div className="flex h-full min-h-0 flex-col">
          <StudioAnnouncements />
          <div className="min-h-0 flex-1">{panelContent}</div>
        </div> : panelContent}
      />
      {features.friends && personClick ? <PersonPopover {...personClick} onClose={() => setPersonClick(null)} /> : null}
      <InventoryWindowHost />
      <BoardWindow />
      {features.studios ? <StudioComputer /> : null}
      <ElevatorDialog />
      {features.studios ? <StudioPasswordDialog /> : null}
      {features.voice || features.friends ? <ReportDialogHost /> : null}
    </>
  );
}
