import { type Insets, zeroInsets } from "@/shared/lib/geometry";
import { type CSSProperties, type ReactNode, useEffect, useId, useRef, useState } from "react";

import { useTranslation } from "@/shared/lib/i18n";
import { useMediaQuery } from "@/shared/lib/media";
import { tokens, wideLayoutQuery } from "@/shared/ui/tokens";

type WorldLayoutProps = {
  hud?: ReactNode;
  summary?: ReactNode;
  /** The map region (Phaser, W7); controls float over its bottom center. */
  map: ReactNode | ((insets: Insets) => ReactNode);
  controls: ReactNode;
  /** Overlays at the top center of the map (notices). */
  overlay?: ReactNode;
  panel: ReactNode;
  /** Reveal performer lyrics when a turn starts. */
  panelRequired?: boolean;
};

/** The same aside and media subtree survive disclosure and breakpoint changes. */
export function WorldLayout({ map, controls, overlay, panel, hud, summary, panelRequired }: WorldLayoutProps) {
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
  const noticesRef = useRef<HTMLDivElement>(null);
  const [noticeFrame, setNoticeFrame] = useState({ top: 0, maxHeight: 0 });
  const [compact, setCompact] = useState(false);
  const [locationLeft, setLocationLeft] = useState(0);
  const controlsRef = useRef<HTMLDivElement>(null);
  const [controlsRight, setControlsRight] = useState(0);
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
      const content = controlsRef.current?.firstElementChild;
      const naturalWidth = content ? Math.max(...[...content.children].map(child => (child as HTMLElement).scrollWidth), content.getBoundingClientRect().width) : 0;
      // Centre on the full viewport unless the open panel would cover controls.
      // In that case shift left only by the overlap, retaining 44px targets and scrolling.
      const overlap = wide && open && panel && content && bar && bar.top < panel.bottom
        ? Math.max(0, bounds.left + bounds.width / 2 + naturalWidth / 2 - panel.left + gap) : 0;
      setControlsRight(Math.ceil(Math.min(overlap * 2, panel ? bounds.right - panel.left + gap : 0)));
      const short = bounds.height < parseFloat(tokens.layout.shell.compactHeight);
      setCompact(short);
      setLocationLeft(hud ? hud.right - bounds.left + gap : gap);
      const baseTop = Math.max(hud ? hud.bottom - bounds.top + gap : gap, location ? location.bottom - bounds.top + gap : gap);
      const bottom = bar ? bounds.bottom - bar.top + gap : gap;
      const minimum = parseFloat(tokens.layout.shell.minMapHeight);
      const panelBottom = !wide && open && summaryRef.current ? bounds.bottom - summaryRef.current.getBoundingClientRect().top + gap : bottom;
      const notices = noticesRef.current?.getBoundingClientRect();
      const noticeBottom = notices && notices.height > 0 ? notices.bottom - bounds.top + gap : 0;
      // Collapse before the drawer can consume the avatar/name band. Keep the media subtree mounted.
      if (open && bounds.height - Math.max(baseTop, noticeBottom) - panelBottom < minimum) {
        if (aside.current?.contains(document.activeElement)) toggle.current?.focus();
        setOpen(false);
      }
      const top = Math.max(baseTop, !wide && !open && panel ? panel.bottom - bounds.top + gap : gap);
      const frame = { top, maxHeight: Math.max(parseFloat(tokens.target.windowControl), bounds.height - top - panelBottom - minimum - gap) };
      setNoticeFrame(previous => previous.top === frame.top && previous.maxHeight === frame.maxHeight ? previous : frame);
      const next = { top: Math.max(top, noticeBottom), left: gap,
        right: wide && panel ? bounds.right - panel.left + gap : gap,
        bottom: panelBottom };
      setInsets(previous => Object.keys(next).every(key => previous[key as keyof Insets] === next[key as keyof Insets]) ? previous : next);
    };
    const observer = new ResizeObserver(measure);
    [root, noticesRef.current, controlsRef.current, aside.current, summaryRef.current, root.querySelector("[data-shell-location]"), root.querySelector("[data-shell-hud]")].forEach(element => { if (element) observer.observe(element); });
    measure();
    window.addEventListener("resize", measure);
    return () => { observer.disconnect(); window.removeEventListener("resize", measure); };
  }, [open, wide, clearance, compact, noticeFrame.top, noticeFrame.maxHeight]);
  const close = () => { setOpen(false); toggle.current?.focus(); };
  useEffect(() => { if (open && !wide) aside.current?.focus(); }, [open, wide]);
  return <div ref={rootRef} data-compact={compact || undefined} className="game-shell relative h-full min-h-0 overflow-hidden" style={{ "--shell-target": tokens.target.windowControl, "--shell-location-left": compact ? `${locationLeft}px` : tokens.spacing[3], "--shell-location-top": compact ? tokens.spacing[3] : `calc(${tokens.spacing[24]} + ${tokens.spacing[4]})`, "--shell-cut": tokens.spacing[2], "--shell-line": tokens.line.hair, "--shell-primary": tokens.color.primary.DEFAULT } as CSSProperties}>
    <main className="absolute inset-0">{typeof map === "function" ? map({ ...insets, right: wide && open ? insets.right : 0 }) : map}</main>
    {hud}
    {overlay ? <div ref={noticesRef} data-shell-notices className="absolute flex justify-center overflow-auto" style={{ left: insets.left, right: insets.right, top: noticeFrame.top, maxHeight: noticeFrame.maxHeight || undefined, zIndex: tokens.layer.HUD }}>
      <div className="min-w-0 w-full max-w-md">{overlay}</div>
    </div> : null}
    <div ref={controlsRef} data-shell-controls className="absolute inset-x-0 bottom-3 flex justify-center px-2" style={{ right: controlsRight, zIndex: tokens.layer.HUD }}>
      {controls}
    </div>
    <div ref={summaryRef} data-shell-summary className="absolute right-3 flex min-h-12 items-center gap-2 border border-border bg-surface px-3 text-sm text-text" style={{ width: compact ? tokens.layout.shell.collapsedWidth : wide ? (open ? tokens.layout.width.drawer : tokens.layout.shell.collapsedWidth) : tokens.layout.width.drawer, top: compact ? tokens.spacing[16] : wide ? tokens.spacing[20] : open ? `calc(50% - ${tokens.spacing[12]})` : tokens.layout.shell.narrowSummaryTop, zIndex: tokens.layer.panel, boxShadow: tokens.shadow.floating }}>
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
