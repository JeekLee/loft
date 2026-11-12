import { type Insets, zeroInsets } from "@/shared/lib/geometry";
import { type CSSProperties, type ReactNode, useEffect, useId, useRef, useState } from "react";

import { useTranslation } from "@/shared/lib/i18n";
import { useMediaQuery, usePhoneLayout } from "@/shared/lib/media";
import { pushOverlay } from "@/shared/ui/overlay";
import { PanelDisclosureProvider } from "@/shared/ui/panel-disclosure";
import "./phone-shell.css";
import { attachPhoneViewport } from "../model/phone-viewport";
import { tokens, wideLayoutQuery } from "@/shared/ui/tokens";

type WorldLayoutProps = {
  closePanelSignal?: number;
  openPanelSignal?: number;
  hud?: ReactNode;
  summary?: ReactNode;
  miniPlayer?: (onOpen: () => void) => ReactNode;
  panelTitle?: ReactNode;
  /** The map region (Phaser, W7); controls float over its bottom center. */
  map: ReactNode | ((insets: Insets) => ReactNode);
  controls: ReactNode;
  /** Floating audio/perform controls below the HUD. */
  overlay?: ReactNode;
  notices?: ReactNode;
  panel: ReactNode;
  /** Reveal performer stage when a turn starts. */
  panelRequired?: boolean;
};

/** The same aside and media subtree survive disclosure and breakpoint changes. */
export function WorldLayout({ openPanelSignal, closePanelSignal, map, controls, overlay, notices, panel, hud, summary, panelTitle, panelRequired, miniPlayer }: WorldLayoutProps) {
  const { t } = useTranslation();
  const wide = useMediaQuery(wideLayoutQuery, true);
  const mode = usePhoneLayout();
  const phone = mode !== "desktop";
  const [sheet, setSheet] = useState<"collapsed" | "full">("collapsed");
  const sheetRef = useRef(sheet);
  sheetRef.current = sheet;
  const changeSheet = (next: typeof sheet) => {
    sheetRef.current = next;
    setSheet(next);
  };
  const [desktopOpen, setOpen] = useState(wide || panelRequired === true);
  const open = phone ? sheet !== "collapsed" : desktopOpen;
  const full = phone && sheet === "full";
  // A performer sees their stage when their turn starts; disclosure remains available afterward.
  useEffect(() => {
    if (!panelRequired) return;
    setOpen(true);
    if (phone && sheetRef.current === "collapsed") changeSheet("full");
  }, [panelRequired, phone]);
  useEffect(() => { if (openPanelSignal) { setOpen(true); changeSheet("full"); } }, [openPanelSignal]);
  const id = useId();
  const dragStart = useRef<number | null>(null);
  const dragged = useRef(false);
  const wasFull = useRef(false);
  const toggle = useRef<HTMLButtonElement>(null);
  const aside = useRef<HTMLElement>(null);
  const rootRef = useRef<HTMLDivElement>(null);
  const summaryRef = useRef<HTMLDivElement>(null);
  const [insets, setInsets] = useState<Insets>(zeroInsets);
  const noticesRef = useRef<HTMLDivElement>(null);
  const [noticeFrame, setNoticeFrame] = useState({ top: 0, maxHeight: 0 });
  const [compact, setCompact] = useState(false);
  const controlsRef = useRef<HTMLDivElement>(null);
  const [controlsRight, setControlsRight] = useState(0);
  const [clearance, setClearance] = useState<number>(parseFloat(tokens.spacing[32]));
  useEffect(() => {
    const root = rootRef.current;
    if (!phone || !root) return;
    const dispose = attachPhoneViewport({
      viewport: window.visualViewport, events: document,
      layoutHeight: () => root.clientHeight,
      editing: () => Boolean(root.querySelector("[data-speech-composer]:focus-within")),
      requestFrame: callback => window.requestAnimationFrame(callback),
      cancelFrame: id => window.cancelAnimationFrame(id),
      write: bottom => root.style.setProperty("--phone-keyboard", `${bottom}px`),
    });
    return () => { dispose(); root.style.removeProperty("--phone-keyboard"); };
  }, [phone]);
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
      // Full is modal; preserve the last usable camera frame behind it.
      if (phone && full) return;
      if (phone) {
        const hud = root.querySelector<HTMLElement>("[data-shell-hud]")?.getBoundingClientRect();
        root.style.setProperty("--phone-map-top", `${(hud ? hud.bottom - bounds.top : parseFloat(tokens.layout.phone.top)) + parseFloat(tokens.spacing[3])}px`);
        const panel = aside.current?.getBoundingClientRect();
        const gap = parseFloat(tokens.spacing[3]);
        // Read layout positions, not the keyboard translation. Keyboard animation
        // must not reframe the map when an unrelated shell observer runs.
        const panelTop = aside.current?.offsetTop;
        const barTop = controlsRef.current?.offsetTop;
        const next = { top: (hud ? hud.bottom - bounds.top : parseFloat(tokens.layout.phone.top)) + gap, left: gap,
          right: mode === "landscape" && open && panel ? bounds.right - panel.left + gap : gap,
          bottom: mode === "portrait" && panelTop !== undefined ? Math.max(bounds.height - panelTop + gap, barTop !== undefined ? bounds.height - barTop + gap : 0) : barTop !== undefined ? bounds.height - barTop + gap : gap };
        setInsets(previous => Object.keys(next).every(key => previous[key as keyof Insets] === next[key as keyof Insets]) ? previous : next);
        setControlsRight(mode === "landscape" && open ? next.right : 0);
        setNoticeFrame({ top: next.top, maxHeight: Math.max(0, bounds.height - next.top - next.bottom - parseFloat(tokens.layout.shell.minMapHeight)) });
        return;
      }
      const hud = root.querySelector<HTMLElement>("[data-shell-hud]")?.getBoundingClientRect();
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
      const baseTop = hud ? hud.bottom - bounds.top + gap : gap;
      const bottom = bar ? bounds.bottom - bar.top + gap : gap;
      const minimum = parseFloat(tokens.layout.shell.minMapHeight);
      const panelBottom = !wide && open && summaryRef.current ? bounds.bottom - summaryRef.current.getBoundingClientRect().top + gap : bottom;
      // Collapse before the drawer can consume the avatar/name band. Keep the media subtree mounted.
      if (open && bounds.height - baseTop - panelBottom < minimum) {
        if (aside.current?.contains(document.activeElement)) toggle.current?.focus();
        setOpen(false);
      }
      const top = Math.max(baseTop, !wide && !open && panel ? panel.bottom - bounds.top + gap : gap);
      const frame = { top: baseTop, maxHeight: Math.max(parseFloat(tokens.target.windowControl), bounds.height - top - panelBottom - minimum - gap) };
      setNoticeFrame(previous => previous.top === frame.top && previous.maxHeight === frame.maxHeight ? previous : frame);
      const next = { top, left: gap,
        right: wide && panel ? bounds.right - panel.left + gap : gap,
        bottom: panelBottom };
      setInsets(previous => Object.keys(next).every(key => previous[key as keyof Insets] === next[key as keyof Insets]) ? previous : next);
    };
    const observer = new ResizeObserver(measure);
    [root, controlsRef.current, aside.current, summaryRef.current, root.querySelector("[data-shell-hud]")].forEach(element => { if (element) observer.observe(element); });
    measure();
    window.addEventListener("resize", measure);
    return () => { observer.disconnect(); window.removeEventListener("resize", measure); };
  }, [open, wide, clearance, compact, phone, mode, sheet, full, noticeFrame.top, noticeFrame.maxHeight]);
  const expand = () => changeSheet("full");
  const close = () => { if (phone) changeSheet("collapsed"); else setOpen(false); toggle.current?.focus(); };
  const closeRef = useRef(close);
  closeRef.current = close;
  useEffect(() => { if (closePanelSignal) closeRef.current(); }, [closePanelSignal]);
  useEffect(() => {
    if (!full || !rootRef.current || !aside.current) return;
    const container = rootRef.current.closest<HTMLElement>("body > *")!;
    return pushOverlay({ container, panel: rootRef.current, preserveContainer: true, dismissOnBack: true,
      baseLayer: tokens.layer.panel, onClose: () => closeRef.current(), initialFocus: () => aside.current,
      returnFocus: toggle.current });
  }, [full]);
  useEffect(() => {
    if (open && (phone || !wide)) aside.current?.focus();
    if (phone && !open && wasFull.current) rootRef.current?.querySelector<HTMLButtonElement>("[data-mini-player] button")?.focus();
    wasFull.current = full;
  }, [open, wide, phone, full]);
  return <div ref={rootRef} data-phone={phone ? mode : undefined} data-sheet-state={phone ? sheet : undefined} data-compact={!phone && compact || undefined} className="game-shell relative h-full min-h-0 overflow-hidden" style={{ "--shell-target": phone ? tokens.layout.phone.target : tokens.target.windowControl,
      "--phone-icon": tokens.spacing[6], "--phone-top": tokens.layout.phone.top, "--phone-bottom": tokens.layout.phone.bottom, "--phone-gutter": tokens.layout.phone.gutter,
      "--phone-landscape-gutter": tokens.layout.phone.landscapeGutter, "--phone-landscape-top": tokens.layout.phone.landscapeTop, "--phone-landscape-bottom": tokens.layout.phone.landscapeBottom,
      "--phone-mini-height": tokens.layout.phone.miniHeight, "--phone-sheet-bottom": tokens.layout.phone.sheetBottom,
      "--phone-input-font": tokens.font.size.base[0], "--phone-heading-font": tokens.font.family.sans.join(","), "--phone-heading-size": tokens.font.size.xl[0], "--phone-text": tokens.color.text.DEFAULT, "--phone-min-map": tokens.layout.shell.minMapHeight, "--phone-sans": tokens.font.family.sans.join(","), "--phone-small": tokens.font.size.sm[0], "--phone-xs": tokens.font.size.xs[0], "--phone-bg": tokens.color.surface.DEFAULT, "--phone-border": tokens.color.border.DEFAULT, "--phone-muted": tokens.color.text.muted, "--phone-gap": tokens.spacing[2], "--phone-pad": tokens.spacing[4], "--shell-cut": tokens.spacing[2], "--shell-line": tokens.line.hair, "--shell-primary": tokens.color.primary.DEFAULT } as CSSProperties}>
    <main inert={full} className="absolute inset-0">{typeof map === "function" ? map({ ...insets, right: (phone ? mode === "landscape" : wide) && open ? insets.right : 0 }) : map}</main>
    <div data-shell-hud-host inert={full} className="contents">{hud}</div>
    {overlay ? <div ref={noticesRef} inert={full} data-shell-notices className="absolute flex justify-center overflow-auto" style={{ left: insets.left, right: insets.right, top: noticeFrame.top, maxHeight: noticeFrame.maxHeight || undefined, zIndex: tokens.layer.HUD }}>
      <div className="min-w-0 w-full max-w-md">{overlay}</div>
    </div> : null}
    {notices ? <div inert={full} data-centre-notices className="global-notice-host pointer-events-none absolute inset-0 flex items-center justify-center p-4" style={{ zIndex: tokens.layer.panel + 1 }}>{notices}</div> : null}
    <div ref={controlsRef} data-shell-controls className="absolute inset-x-0 bottom-3 flex justify-center px-2" style={{ right: controlsRight, zIndex: full ? tokens.layer.panel + 1 : tokens.layer.HUD }}>
      {controls}
    </div>
    <div ref={summaryRef} hidden={phone} inert={full} data-shell-summary className="absolute right-3 flex min-h-12 items-center gap-2 border border-border bg-surface px-3 text-sm text-text" style={{ width: compact ? tokens.layout.shell.collapsedWidth : wide ? (open ? tokens.layout.width.drawer : tokens.layout.shell.collapsedWidth) : tokens.layout.width.drawer, top: compact ? tokens.spacing[16] : wide ? tokens.spacing[20] : open ? `calc(50% - ${tokens.spacing[12]})` : tokens.layout.shell.narrowSummaryTop, zIndex: tokens.layer.panel, boxShadow: tokens.shadow.floating }}>
      <div className="min-w-0 flex-1 truncate">{summary}</div>
      <button ref={phone ? undefined : toggle} type="button" aria-expanded={open} aria-controls={id} onClick={() => phone ? changeSheet("full") : setOpen(value => !value)}
        className="min-h-12 shrink-0 px-2 text-primary hover:bg-surface-raised">
        {t(open ? "shell.panelClose" : "shell.panelOpen")}
      </button>
    </div>
    <aside ref={aside} id={id} data-shell-panel tabIndex={-1} aria-label={t("shell.panelRegion")}
      role={full ? "dialog" : phone && !open ? "group" : undefined} aria-modal={full || undefined}
      aria-hidden={!open && !phone || undefined} inert={!open && !phone}
      onKeyDown={event => {
        if (!full && event.key === "Escape" && !event.defaultPrevented && event.currentTarget.contains(event.target as Node)) { event.stopPropagation(); close(); }
      }}
      className={`absolute right-3 flex w-drawer flex-col overflow-auto border border-border bg-surface outline-none ${open || phone ? "" : "pointer-events-none invisible"}`}
      style={{ bottom: wide ? tokens.spacing[6] : clearance, top: wide ? tokens.spacing[32] : "50%", zIndex: tokens.layer.panel, boxShadow: tokens.shadow.floating }}>
      <div data-phone-chrome hidden={!phone} onClickCapture={event => {
        if (dragged.current) { event.preventDefault(); event.stopPropagation(); dragged.current = false; }
      }} onPointerCancel={() => { dragStart.current = null; }} onPointerDown={event => { dragged.current = false; dragStart.current = event.clientY; }} onPointerUp={event => {
        if (dragStart.current === null) return;
        const distance = event.clientY - dragStart.current;
        dragStart.current = null;
        if (Math.abs(distance) >= 32) { dragged.current = true; changeSheet(distance < 0 ? "full" : "collapsed"); }
      }}>
        <div data-sheet-handle aria-hidden="true" />
        {phone && miniPlayer ? <div data-mini-host hidden={open}>
          {miniPlayer(expand)}
        </div> : null}
        <div data-sheet-heading hidden={!open && !!miniPlayer}>
          <button ref={phone ? toggle : undefined} type="button" aria-expanded={open} aria-controls={`${id}-content`} aria-label={t(open ? "shell.panelClose" : "shell.panelOpen")} onClick={() => open ? changeSheet("collapsed") : changeSheet("full")}>
            <span className="min-w-0 flex-1 truncate">{(open ? panelTitle : undefined) ?? summary ?? t("shell.panelRegion")}</span><svg aria-hidden="true" className="size-4 shrink-0" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2}><path d={open ? "m6 9 6 6 6-6" : "m6 15 6-6 6 6"} /></svg>
          </button>
        </div>
      </div>
      <div id={`${id}-content`} data-sheet-content aria-hidden={phone && !open || undefined} inert={phone && !open} className="min-h-0 flex-1"><PanelDisclosureProvider open={open}>{panel}</PanelDisclosureProvider></div>
    </aside>
  </div>;
}
