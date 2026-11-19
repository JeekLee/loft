import { useEffect } from "react";
import { useWorld } from "@/entities/world";
import { gatheringApi, gatheringKeys, useGatheringQuery, deriveGatheringState, systemNow } from "@/entities/gathering";
import { features } from "@/shared/config/features";
import { GatheringsPanel } from "./GatheringsPanel";
import { useBoardWindow, useWorldWindowShortcut } from "@/features/game-shell";
import { useTranslation } from "@/shared/lib/i18n";
import { GameWindow } from "@/shared/ui/window";
import { NoticePanel } from "./NoticePanel";
import { StudiosPanel } from "./StudiosPanel";
import { ApplyPanel } from "./ApplyPanel";
import "./board.css";

export function BoardWindow() {
  const state = useBoardWindow();
  const { t } = useTranslation();
  const world = useWorld();
  useEffect(() => world.onStudioEntered((visit, requested) => { if (visit && requested) state.closeBoard(); }), [world, state.closeBoard]);
  useWorldWindowShortcut("board");
  const gatherings = useGatheringQuery(gatheringKeys.all, gatheringApi.list, state.open);
  const live = gatherings.data?.items.some(item => deriveGatheringState(item, systemNow(), gatherings.data?.clockOffset ?? 0) === "LIVE");
  const tabs = [
    { id: "notices", label: t("board.notices") },
      ...(features.studioEvents ? [{ id: "gatherings", label: t("gathering.tab"), badge: live ? t("gathering.new") : undefined }] : []),
      { id: "studios", label: t("board.studios") },
      { id: "apply", label: t("board.apply") },
  ];
  const tab = !features.studioEvents && state.tab === "gatherings" ? "notices" : state.tab;
  const changeTab = (id: string) => state.openBoard(id === "gatherings" && features.studioEvents ? "gatherings" : id === "apply" ? "apply" : id === "studios" ? "studios" : "notices");
  if (!state.open) return null;
  return (
    <GameWindow title={t("board.title")} kicker={t("board.kicker")} className={features.studioEvents ? "gathering-board-window" : undefined} footer={<p className="text-xs text-text-muted">{t("board.footer")}</p>} onClose={state.closeBoard} tabs={tabs}
      activeTab={tab} onTabChange={changeTab}>
      {tab === "gatherings" ? <>{gatherings.isError ? <p role="alert" className="text-danger">{t("gathering.errors.other")}</p> : gatherings.data ? <GatheringsPanel items={gatherings.data.items} offset={gatherings.data.clockOffset} focusId={state.focusGatheringId} /> : <p role="status">{t("admin.loading")}</p>}</> : tab === "notices" ? <NoticePanel /> : tab === "studios" ? <StudiosPanel /> : <ApplyPanel />}
    </GameWindow>
  );
}
