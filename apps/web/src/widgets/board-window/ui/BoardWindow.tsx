import { useBoardWindow, useWorldWindowShortcut } from "@/features/game-shell";
import { useTranslation } from "@/shared/lib/i18n";
import { GameWindow } from "@/shared/ui/window";

/** M11 N2 shell: N3 replaces the empty panel. */
export function BoardWindow() {
  const state = useBoardWindow();
  const { t } = useTranslation();
  useWorldWindowShortcut("board");
  const tabs = [
    { id: "notices", label: t("board.notices") },
    { id: "studios", label: t("board.studios") },
    { id: "apply", label: t("board.apply") },
  ];
  const changeTab = (id: string) => state.openBoard(id === "apply" ? "apply" : id === "studios" ? "studios" : "notices");
  if (!state.open) return null;
  return (
    <GameWindow title={t("board.title")} onClose={state.closeBoard} tabs={tabs}
      activeTab={state.tab} onTabChange={changeTab}>{null}</GameWindow>
  );
}
