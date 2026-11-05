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
    <p data-shell-location className="pointer-events-none absolute left-3 border-l border-primary bg-surface px-3 py-2 text-sm text-text" style={{ top: `var(--shell-location-top, calc(${tokens.spacing[24]} + ${tokens.spacing[4]}))`, left: `var(--shell-location-left, ${tokens.spacing[3]})`, zIndex: tokens.layer.HUD }}><span>{floor ? t("shell.floorLocation", { floor: floor.number }) : null}</span>{studio ? <><span aria-hidden="true"> / </span><span>{studio.name}</span></> : null}{studio?.locked ? <svg role="img" aria-label={t("world.studio.locked")} className="ml-2 inline size-4 text-warm" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2}><rect x={5} y={10} width={14} height={11} rx={2} /><path d="M8 10V7a4 4 0 0 1 8 0v3" /></svg> : null}</p>
    <Link to={routePaths.settings} aria-label={t("settingsWindow.title")} className="absolute right-3 top-3 flex size-12 items-center justify-center border border-border bg-surface text-text hover:border-primary" style={{ zIndex: tokens.layer.HUD }}>
      <GearIcon />
    </Link>
  </>;
}
