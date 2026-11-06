import { useComputerWindow, useWorldWindowShortcut } from "@/features/game-shell";
import { useTranslation } from "@/shared/lib/i18n";
import { GameWindow } from "@/shared/ui/window";

/** M11 N2 shell: N4 replaces the empty panel. */
export function StudioComputer() {
  const state = useComputerWindow();
  const { t } = useTranslation();
  useWorldWindowShortcut("computer");
  if (!state.open) return null;
  return (
    <GameWindow title={t("computer.title")} onClose={state.closeComputer}>
      {null}
    </GameWindow>
  );
}
