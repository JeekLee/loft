import type { CSSProperties, ReactNode } from "react";
import { Link } from "react-router";
import { DisplayName, isOnboarded, useViewer } from "@/entities/viewer";
import { useWorldState } from "@/entities/world";
import { routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { GearIcon } from "@/shared/ui/icons";
import { tokens } from "@/shared/ui/tokens";
import "./game-hud.css";

export function GameHud({ connection, notification }: { connection: ReactNode; notification?: ReactNode }) {
  const { t } = useTranslation();
  const { data: viewer } = useViewer();
  const floor = useWorldState(s => s.floor);
  const studio = useWorldState(s => s.studio);
  const location = [floor ? t("shell.floorLocation", { floor: floor.number }) : null, studio?.name].filter(Boolean).join(" / ");
  return <>
    <div data-shell-hud className="pointer-events-none absolute left-3 top-3 flex items-center gap-4 border border-border border-t-primary bg-surface px-4 py-3 text-sm text-text" style={{ maxWidth: `calc(100% - ${tokens.spacing[20]})`, zIndex: tokens.layer.HUD, boxShadow: tokens.shadow.floating }}>
      <div className="flex min-w-0 flex-col gap-2">
        {isOnboarded(viewer) ? <DisplayName nickname={viewer.nickname} /> : null}
        {connection}
      </div>
      <p data-shell-location role="group" aria-label={studio?.locked ? `${location} (${t("world.studio.locked")})` : location} title={location} className="pointer-events-auto flex min-w-0 max-w-xs self-stretch items-center gap-2 border-l border-border pl-4 text-sm text-text">
        <span className="shrink-0">{floor ? t("shell.floorLocation", { floor: floor.number }) : null}</span>
        {studio ? <><span aria-hidden="true"> / </span><span className="min-w-0 truncate" title={studio.name}>{studio.name}</span></> : null}
        {studio?.locked ? <svg role="img" aria-label={t("world.studio.locked")} className="size-4 shrink-0 text-warm" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2}><rect x={5} y={10} width={14} height={11} rx={2} /><path d="M8 10V7a4 4 0 0 1 8 0v3" /></svg> : null}
      </p>
    </div>
    <div data-shell-actions data-has-notification={!!notification || undefined} className="absolute right-3 top-3 flex gap-2" style={{ "--hud-panel-clearance": `calc(${tokens.layout.width.drawer} + ${tokens.spacing[6]})`, zIndex: notification ? tokens.layer.panel + 2 : tokens.layer.HUD } as CSSProperties}>
    {notification}
    <Link to={routePaths.settings} aria-label={t("settingsWindow.title")} className="flex size-12 items-center justify-center border border-border bg-surface text-text hover:border-primary" style={{ zIndex: tokens.layer.HUD }}>
      <GearIcon />
    </Link>
    </div>
  </>;
}
