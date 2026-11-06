import { features } from "@/shared/config/features";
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
  useWorldWindowShortcut("board");
  const tabs = [
    { id: "notices", label: t("board.notices") },
    ...(features.studios ? [
      { id: "studios", label: t("board.studios") },
      { id: "apply", label: t("board.apply") },
    ] : []),
  ];
  const tab = features.studios ? state.tab : "notices";
  const changeTab = (id: string) => state.openBoard(id === "apply" ? "apply" : id === "studios" ? "studios" : "notices");
  if (!state.open) return null;
  return (
    <GameWindow title={t("board.title")} kicker={t("board.kicker")} footer={<p className="text-xs text-text-muted">{t("board.footer")}</p>} onClose={state.closeBoard} tabs={tabs}
      activeTab={tab} onTabChange={changeTab}>
      {tab === "notices" ? <NoticePanel /> : tab === "studios" ? <StudiosPanel /> : <ApplyPanel />}
    </GameWindow>
  );
}
