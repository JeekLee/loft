import { type Insets, zeroInsets } from "@/shared/lib/geometry";
import { type CSSProperties, type KeyboardEvent, type ReactNode, useEffect, useId, useRef, useState } from "react";

import { useTranslation } from "@/shared/lib/i18n";
import { useMediaQuery } from "@/shared/lib/media";
import { tokens, wideLayoutQuery } from "@/shared/ui/tokens";

type WorldLayoutProps = {
  header: ReactNode;
  floating?: boolean;
  hud?: ReactNode;
  summary?: ReactNode;
  /** The map region (Phaser, W7); controls float over its bottom center. */
  map: ReactNode | ((insets: Insets) => ReactNode);
  controls: ReactNode;
  /** Overlays at the top center of the map (notices). */
  overlay?: ReactNode;
  panel: ReactNode;
  /** Keep hall video or the performer lyrics visible below the drawer breakpoint. */
  panelRequired?: boolean;
};

/**
 * The home shell (spec §8 B안, responsive-ready user decision): a grid of the map and a side panel from
 * `layout.breakpoint.panel` (900px) up. Below it the map takes the full width and the panel is a drawer
 * opened by a toggle (Escape or the close button closes it); a closed drawer stays mounted off-canvas (M5 ruling R30).
 * No fixed px widths: columns and the drawer width come from layout tokens.
 */
export function WorldLayout(props: WorldLayoutProps) {
  return props.floating ? <FloatingWorldLayout {...props} /> : <LegacyWorldLayout {...props} />;
}

function LegacyWorldLayout({ header, map, controls, overlay, panel, panelRequired = false }: WorldLayoutProps) {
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
            <div className="relative min-h-0 flex-1">{typeof map === "function" ? map(zeroInsets) : map}</div>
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


/** The same aside and media subtree survive disclosure and breakpoint changes. */
function FloatingWorldLayout({ map, controls, overlay, panel, hud, summary, panelRequired }: WorldLayoutProps) {
  const { t } = useTranslation();
  const wide = useMediaQuery(wideLayoutQuery, true);
  const [open, setOpen] = useState(wide || panelRequired === true);
  // A performer sees their lyrics when their turn starts; disclosure remains available afterward.
  useEffect(() => { if (panelRequired) setOpen(true); }, [panelRequired]);
  const id = useId();
  const toggle = useRef<HTMLButtonElement>(null);
  const aside = useRef<HTMLElement>(null);
  const rootRef = useRef<HTMLDivElement>(null);
  const summaryRef = useRef<HTMLDivElement>(null);
  const [insets, setInsets] = useState<Insets>(zeroInsets);
  const controlsRef = useRef<HTMLDivElement>(null);
  const [clearance, setClearance] = useState<number>(parseFloat(tokens.spacing[32]));
  useEffect(() => {
    const element = controlsRef.current;
    if (!element || typeof ResizeObserver === "undefined") return;
    const measure = () => setClearance(Math.max(parseFloat(tokens.spacing[32]), element.getBoundingClientRect().height + parseFloat(tokens.spacing[3]) * 2));
    const observer = new ResizeObserver(measure);
    observer.observe(element);
    measure();
    return () => observer.disconnect();
  }, []);
  useEffect(() => {
    const root = rootRef.current;
    if (!root || typeof ResizeObserver === "undefined") return;
    const measure = () => {
      const bounds = root.getBoundingClientRect();
      const hud = root.querySelector<HTMLElement>("[data-shell-hud]")?.getBoundingClientRect();
      const location = root.querySelector<HTMLElement>("[data-shell-location]")?.getBoundingClientRect();
      const bar = controlsRef.current?.getBoundingClientRect();
      const panel = (open ? aside.current : summaryRef.current)?.getBoundingClientRect();
      const gap = parseFloat(tokens.spacing[3]);
      const next = { top: Math.max(hud ? hud.bottom - bounds.top + gap : gap, location ? location.bottom - bounds.top + gap : gap, !wide && !open && panel ? panel.bottom - bounds.top + gap : gap), left: gap,
        right: wide && panel ? bounds.right - panel.left + gap : gap,
        bottom: !wide && open && summaryRef.current ? bounds.bottom - summaryRef.current.getBoundingClientRect().top + gap : bar ? bounds.bottom - bar.top + gap : gap };
      setInsets(previous => Object.keys(next).every(key => previous[key as keyof Insets] === next[key as keyof Insets]) ? previous : next);
    };
    const observer = new ResizeObserver(measure);
    [root, controlsRef.current, aside.current, summaryRef.current, root.querySelector("[data-shell-location]"), root.querySelector("[data-shell-hud]")].forEach(element => { if (element) observer.observe(element); });
    measure();
    window.addEventListener("resize", measure);
    return () => { observer.disconnect(); window.removeEventListener("resize", measure); };
  }, [open, wide, clearance]);
  const close = () => { setOpen(false); toggle.current?.focus(); };
  useEffect(() => { if (open && !wide) aside.current?.focus(); }, [open, wide]);
  return <div ref={rootRef} className="game-shell relative h-full min-h-0 overflow-hidden" style={{ "--shell-target": tokens.target.windowControl, "--shell-cut": tokens.spacing[2], "--shell-line": tokens.line.hair, "--shell-primary": tokens.color.primary.DEFAULT } as CSSProperties}>
    <main className="absolute inset-0">{typeof map === "function" ? map(insets) : map}</main>
    {hud}
    {overlay ? <div className="pointer-events-none absolute inset-x-0 top-32 flex justify-center px-4" style={{ zIndex: tokens.layer.HUD }}>
      <div className="pointer-events-auto">{overlay}</div>
    </div> : null}
    <div ref={controlsRef} data-shell-controls className="absolute inset-x-0 bottom-3 flex justify-center px-2" style={{ right: wide ? insets.right : 0, zIndex: tokens.layer.HUD }}>
      {controls}
    </div>
    <div ref={summaryRef} data-shell-summary className="absolute right-3 flex min-h-12 items-center gap-2 border border-border bg-surface px-3 text-sm text-text" style={{ width: wide ? (open ? tokens.layout.width.drawer : tokens.layout.shell.collapsedWidth) : tokens.layout.width.drawer, top: wide ? tokens.spacing[20] : open ? `calc(50% - ${tokens.spacing[12]})` : tokens.layout.shell.narrowSummaryTop, zIndex: tokens.layer.panel, boxShadow: tokens.shadow.floating }}>
      <div className="min-w-0 flex-1 truncate">{summary}</div>
      <button ref={toggle} type="button" aria-expanded={open} aria-controls={id} onClick={() => setOpen(value => !value)}
        className="min-h-12 shrink-0 px-2 text-primary hover:bg-surface-raised">
        {t(open ? "shell.panelClose" : "shell.panelOpen")}
      </button>
    </div>
    <aside ref={aside} id={id} data-shell-panel tabIndex={-1} aria-label={t("shell.panelRegion")}
      aria-hidden={!open || undefined} inert={!open}
      onKeyDown={event => {
        if (event.key === "Escape" && event.currentTarget.contains(event.target as Node)) { event.stopPropagation(); close(); }
      }}
      className={`absolute right-3 flex w-drawer flex-col overflow-auto border border-border bg-surface outline-none ${open ? "" : "pointer-events-none invisible"}`}
      style={{ bottom: wide ? tokens.spacing[6] : clearance, top: wide ? tokens.spacing[32] : "50%", zIndex: tokens.layer.panel, boxShadow: tokens.shadow.floating }}>
      <div className="min-h-0 flex-1">{panel}</div>
    </aside>
  </div>;
}
