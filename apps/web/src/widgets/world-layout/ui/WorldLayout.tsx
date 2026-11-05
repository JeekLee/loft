import { type KeyboardEvent, type ReactNode, useEffect, useId, useRef, useState } from "react";

import { useTranslation } from "@/shared/lib/i18n";
import { useMediaQuery } from "@/shared/lib/media";
import { wideLayoutQuery } from "@/shared/ui/tokens";

type WorldLayoutProps = {
  header: ReactNode;
  /** The map region (Phaser, W7); controls float over its bottom center. */
  map: ReactNode;
  controls: ReactNode;
  /** Overlays at the top center of the map (notices). */
  overlay?: ReactNode;
  /** Lower map card, above controls; reserves canvas space so in-world prompts cannot be covered. */
  mapOverlay?: ReactNode;
  panel: ReactNode;
  /** Hall YouTube playback requires an on-screen player even below the drawer breakpoint. */
  panelRequired?: boolean;
};

/**
 * The home shell (spec §8 B안, responsive-ready user decision): a grid of the map and a side panel from
 * `layout.breakpoint.panel` (900px) up. Below it the map takes the full width and the panel is a drawer
 * opened by a toggle (Escape or the close button closes it); a closed drawer stays mounted off-canvas (M5 ruling R30).
 * No fixed px widths: columns and the drawer width come from layout tokens.
 */
export function WorldLayout({ header, map, controls, overlay, mapOverlay, panel, panelRequired = false }: WorldLayoutProps) {
  const { t } = useTranslation();
  const wide = useMediaQuery(wideLayoutQuery, true);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const panelId = useId();
  const toggleRef = useRef<HTMLButtonElement>(null);
  const drawerRef = useRef<HTMLElement>(null);

  useEffect(() => {
    if (wide) setDrawerOpen(false);
  }, [wide]);

  useEffect(() => {
    if (drawerOpen) drawerRef.current?.focus();
  }, [drawerOpen]);

  const visible = drawerOpen || panelRequired;

  const closeDrawer = () => {
    if (panelRequired) return;
    setDrawerOpen(false);
    toggleRef.current?.focus();
  };

  const onDrawerKeyDown = (event: KeyboardEvent<HTMLElement>) => {
    if (event.key !== "Escape") return;
    // React bubbles portal events through the React tree: a dialog opened from the drawer closes itself.
    if (!event.currentTarget.contains(event.target as Node)) return;
    event.stopPropagation();
    closeDrawer();
  };

  return (
    <div className="flex h-full min-h-0 flex-col">
      <header className="flex shrink-0 items-center justify-between gap-3 border-b border-border px-4 py-2">{header}</header>
      <div className={`relative min-h-0 flex-1 ${wide ? "grid grid-cols-world" : "flex flex-col overflow-hidden"}`}>
        <main className="relative flex min-h-0 min-w-0 flex-1 flex-col">
          <div className="relative flex min-h-0 flex-1 flex-col">
            <div className="relative min-h-0 flex-1">{map}</div>
            {mapOverlay ? (
              // H2b keeps its below-avatar prompt inside the canvas. Give the lyrics their own lower band instead
              // of painting over that viewport; empty:hidden returns the full canvas when PerformLyrics is inert.
              <div className="pointer-events-none mx-auto mb-32 w-3/4 shrink-0 empty:hidden">{mapOverlay}</div>
            ) : null}
          </div>
          {overlay ? (
            <div className="pointer-events-none absolute inset-x-0 top-3 flex justify-center px-4">
              <div className="pointer-events-auto">{overlay}</div>
            </div>
          ) : null}
          <div className="absolute inset-x-0 bottom-3 flex justify-center px-4">
            <div className="flex w-full max-w-xl flex-col items-center gap-2">{controls}</div>
          </div>
          {!wide && !panelRequired ? (
            <button
              ref={toggleRef}
              type="button"
              aria-expanded={visible}
              aria-controls={panelId}
              onClick={() => setDrawerOpen((open) => !open)}
              className="absolute right-3 top-3 min-h-10 rounded-lg border border-border bg-surface-raised px-4 text-sm text-text hover:border-primary"
            >
              {t("world.panel.open")}
            </button>
          ) : null}
        </main>
        {wide ? (
          <aside id={panelId} aria-label={t("world.panel.label")} className="min-h-0 border-l border-border bg-surface">
            {panel}
          </aside>
        ) : (
          // Mounted while closed (M5 ruling R30): moved off-canvas, not unmounted or display:none, so what the panel
          // holds keeps running — a studio's YouTube player needs a mounted, full-size container to play. Closed, it
          // is `inert` and `aria-hidden`: no focus, no pointer, not read.
          <aside
            ref={drawerRef}
            id={panelId}
            tabIndex={-1}
            aria-label={t("world.panel.label")}
            aria-hidden={visible ? undefined : true}
            inert={!visible}
            onKeyDown={onDrawerKeyDown}
            className={`absolute inset-y-0 right-0 z-10 flex w-drawer flex-col border-l border-border bg-surface shadow-lg outline-none transition-transform motion-reduce:transition-none ${
              visible ? "" : "pointer-events-none translate-x-full"
            }`}
          >
            <div className="flex justify-end border-b border-border p-1">
              <button
                type="button"
                disabled={panelRequired}
                onClick={closeDrawer}
                className="min-h-10 rounded-lg px-4 text-sm text-text-muted hover:text-text"
              >
                {t("world.panel.close")}
              </button>
            </div>
            <div className="min-h-0 flex-1">{panel}</div>
          </aside>
        )}
      </div>
    </div>
  );
}
