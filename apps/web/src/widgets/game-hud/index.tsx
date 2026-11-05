import type { ReactNode } from "react";
import { Link } from "react-router";
import { DisplayName, isOnboarded, useViewer } from "@/entities/viewer";
import { useWorldState } from "@/entities/world";
import { routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { GearIcon } from "@/shared/ui/icons";
import { tokens } from "@/shared/ui/tokens";
import { Wordmark } from "@/shared/ui/wordmark";

export function GameHud({ connection }: { connection: ReactNode }) {
  const { t } = useTranslation();
  const { data: viewer } = useViewer();
  const floor = useWorldState(s => s.floor);
  const studio = useWorldState(s => s.studio);
  return <>
    <div data-shell-hud className="pointer-events-none absolute left-3 top-3 flex items-center gap-4 border border-border border-t-primary bg-surface px-4 py-3 text-sm text-text" style={{ maxWidth: `calc(100% - ${tokens.spacing[20]})`, zIndex: tokens.layer.HUD, boxShadow: tokens.shadow.floating }}>
      <Wordmark size="compact" />
      <div className="flex min-w-0 flex-col gap-2 border-l border-border pl-4">
        {isOnboarded(viewer) ? <DisplayName nickname={viewer.nickname} /> : null}
        {connection}
      </div>
    </div>
    <p data-shell-location className="pointer-events-none absolute left-3 top-32 border-l border-primary bg-surface px-3 py-2 text-sm text-text" style={{ zIndex: tokens.layer.HUD }}><span>{studio?.name ?? (floor ? t("world.floor", { number: floor.number }) : null)}</span>{studio?.locked ? <span className="ml-2 text-warm">{t("world.studio.locked")}</span> : null}</p>
    <Link to={routePaths.settings} aria-label={t("settingsWindow.title")} className="absolute right-3 top-3 flex size-12 items-center justify-center border border-border bg-surface text-text hover:border-primary" style={{ zIndex: tokens.layer.HUD }}>
      <GearIcon />
    </Link>
  </>;
}
