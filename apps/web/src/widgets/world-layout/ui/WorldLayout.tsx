import { type Insets, zeroInsets } from "@/shared/lib/geometry";
import { type CSSProperties, type ReactNode, useEffect, useId, useRef, useState } from "react";

import { useTranslation } from "@/shared/lib/i18n";
import { useMediaQuery, usePhoneLayout } from "@/shared/lib/media";
import { pushOverlay } from "@/shared/ui/overlay";
import "./phone-shell.css";
import { tokens, wideLayoutQuery } from "@/shared/ui/tokens";

type WorldLayoutProps = {
  hud?: ReactNode;
  summary?: ReactNode;
  panelTitle?: ReactNode;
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
export function WorldLayout({ map, controls, overlay, panel, hud, summary, panelTitle, panelRequired }: WorldLayoutProps) {
  const { t } = useTranslation();
  const wide = useMediaQuery(wideLayoutQuery, true);
  const mode = usePhoneLayout();
  const phone = mode !== "desktop";
  const [sheet, setSheet] = useState<"peek" | "half" | "full">("peek");
  const sheetRef = useRef(sheet);
  sheetRef.current = sheet;
  const historyId = useId();
  const changeSheet = (next: typeof sheet) => {
    const rank = { peek: 0, half: 1, full: 2 };
    if (next === sheetRef.current) return;
    const previous = sheetRef.current;
    sheetRef.current = next;
    setSheet(next);
    if (rank[next] > rank[previous]) window.history.pushState({ ...window.history.state, loftSheet: { id: historyId, state: next } }, "");
    else if (window.history.state?.loftSheet?.id === historyId) window.history.go(rank[next] - rank[previous]);
  };
  useEffect(() => {
    if (!phone) return;
    const onBack = () => {
      const entry = window.history.state?.loftSheet;
      const next = entry?.id === historyId ? entry.state as typeof sheet : "peek";
      sheetRef.current = next;
      setSheet(next);
    };
    window.addEventListener("popstate", onBack);
    return () => window.removeEventListener("popstate", onBack);
  }, [phone, historyId]);
  const [desktopOpen, setOpen] = useState(wide || panelRequired === true);
  const open = phone ? sheet !== "peek" : desktopOpen;
  const full = mode === "portrait" && sheet === "full";
  // A performer sees their lyrics when their turn starts; disclosure remains available afterward.
  useEffect(() => {
    if (!panelRequired) return;
    setOpen(true);
    if (phone && sheetRef.current === "peek") changeSheet("half");
  }, [panelRequired, phone]);
  const id = useId();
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
    if (!phone || !window.visualViewport) return;
    const viewport = window.visualViewport;
    const update = () => rootRef.current?.style.setProperty("--phone-keyboard", `${Math.max(0, window.innerHeight - viewport.height - viewport.offsetTop)}px`);
    viewport.addEventListener("resize", update);
    viewport.addEventListener("scroll", update);
    update();
    return () => { viewport.removeEventListener("resize", update); viewport.removeEventListener("scroll", update); rootRef.current?.style.removeProperty("--phone-keyboard"); };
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
        const bar = controlsRef.current?.getBoundingClientRect();
        const gap = parseFloat(tokens.spacing[3]);
        const next = { top: (hud ? hud.bottom - bounds.top : parseFloat(tokens.layout.phone.top)) + gap, left: gap,
          right: mode === "landscape" && open && panel ? bounds.right - panel.left + gap : gap,
          bottom: mode === "portrait" && panel ? Math.max(bounds.bottom - panel.top + gap, bar ? bounds.bottom - bar.top + gap : 0) : bar ? bounds.bottom - bar.top + gap : gap };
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
    [root, noticesRef.current, controlsRef.current, aside.current, summaryRef.current, root.querySelector("[data-shell-hud]")].forEach(element => { if (element) observer.observe(element); });
    measure();
    window.addEventListener("resize", measure);
    window.visualViewport?.addEventListener("resize", measure);
    return () => { observer.disconnect(); window.removeEventListener("resize", measure); window.visualViewport?.removeEventListener("resize", measure); };
  }, [open, wide, clearance, compact, phone, mode, sheet, full, noticeFrame.top, noticeFrame.maxHeight]);
  const close = () => { if (phone) changeSheet(full ? "half" : "peek"); else setOpen(false); toggle.current?.focus(); };
  const closeRef = useRef(close);
  closeRef.current = close;
  useEffect(() => {
    if (!full || !rootRef.current || !aside.current) return;
    const container = rootRef.current.closest<HTMLElement>("body > *")!;
    return pushOverlay({ container, panel: aside.current, preserveContainer: true,
      baseLayer: tokens.layer.panel, onClose: () => closeRef.current(), initialFocus: () => aside.current,
      returnFocus: toggle.current });
  }, [full]);
  useEffect(() => { if (open && (phone || !wide)) aside.current?.focus(); }, [open, wide, phone]);
  return <div ref={rootRef} data-phone={phone ? mode : undefined} data-sheet-state={phone ? sheet : undefined} data-compact={!phone && compact || undefined} className="game-shell relative h-full min-h-0 overflow-hidden" style={{ "--shell-target": phone ? tokens.layout.phone.target : tokens.target.windowControl,
      "--phone-icon": tokens.spacing[6], "--phone-top": tokens.layout.phone.top, "--phone-bottom": tokens.layout.phone.bottom, "--phone-gutter": tokens.layout.phone.gutter,
      "--phone-landscape-gutter": tokens.layout.phone.landscapeGutter, "--phone-landscape-top": tokens.layout.phone.landscapeTop, "--phone-landscape-bottom": tokens.layout.phone.landscapeBottom,
      "--phone-peek": tokens.layout.phone.peek, "--phone-half": tokens.layout.phone.half, "--phone-sheet-bottom": tokens.layout.phone.sheetBottom, "--phone-full-top": tokens.layout.phone.fullTop, "--phone-drawer": tokens.layout.phone.drawer,
      "--phone-heading-font": tokens.font.family.pixel.join(","), "--phone-heading-size": tokens.font.size.xl[0], "--phone-text": tokens.color.text.DEFAULT, "--phone-min-map": tokens.layout.shell.minMapHeight, "--phone-sans": tokens.font.family.sans.join(","), "--phone-small": tokens.font.size.sm[0], "--phone-xs": tokens.font.size.xs[0], "--phone-bg": tokens.color.surface.DEFAULT, "--phone-border": tokens.color.border.DEFAULT, "--phone-muted": tokens.color.text.muted, "--phone-gap": tokens.spacing[2], "--phone-pad": tokens.spacing[4], "--shell-cut": tokens.spacing[2], "--shell-line": tokens.line.hair, "--shell-primary": tokens.color.primary.DEFAULT } as CSSProperties}>
    <main inert={full} className="absolute inset-0">{typeof map === "function" ? map({ ...insets, right: (phone ? mode === "landscape" : wide) && open ? insets.right : 0 }) : map}</main>
    <div data-shell-hud-host inert={full} className="contents">{hud}</div>
    {overlay ? <div ref={noticesRef} inert={full} data-shell-notices className="absolute flex justify-center overflow-auto" style={{ left: insets.left, right: insets.right, top: noticeFrame.top, maxHeight: noticeFrame.maxHeight || undefined, zIndex: tokens.layer.HUD }}>
      <div className="min-w-0 w-full max-w-md">{overlay}</div>
    </div> : null}
    <div ref={controlsRef} inert={full} data-shell-controls className="absolute inset-x-0 bottom-3 flex justify-center px-2" style={{ right: controlsRight, zIndex: tokens.layer.HUD }}>
      {controls}
    </div>
    <div ref={summaryRef} hidden={phone && (mode === "portrait" || open)} inert={full} data-shell-summary className="absolute right-3 flex min-h-12 items-center gap-2 border border-border bg-surface px-3 text-sm text-text" style={{ width: compact ? tokens.layout.shell.collapsedWidth : wide ? (open ? tokens.layout.width.drawer : tokens.layout.shell.collapsedWidth) : tokens.layout.width.drawer, top: compact ? tokens.spacing[16] : wide ? tokens.spacing[20] : open ? `calc(50% - ${tokens.spacing[12]})` : tokens.layout.shell.narrowSummaryTop, zIndex: tokens.layer.panel, boxShadow: tokens.shadow.floating }}>
      <div className="min-w-0 flex-1 truncate">{summary}</div>
      <button ref={phone ? undefined : toggle} type="button" aria-expanded={open} aria-controls={id} onClick={() => phone ? changeSheet("half") : setOpen(value => !value)}
        className="min-h-12 shrink-0 px-2 text-primary hover:bg-surface-raised">
        {t(open ? "shell.panelClose" : "shell.panelOpen")}
      </button>
    </div>
    <aside ref={aside} id={id} data-shell-panel tabIndex={-1} aria-label={t("shell.panelRegion")}
      role={full ? "dialog" : phone && !open ? "group" : undefined} aria-modal={full || undefined}
      aria-hidden={!open && mode !== "portrait" || undefined} inert={!open && mode !== "portrait"}
      onKeyDown={event => {
        if (!full && event.key === "Escape" && !event.defaultPrevented && event.currentTarget.contains(event.target as Node)) { event.stopPropagation(); close(); }
      }}
      className={`absolute right-3 flex w-drawer flex-col overflow-auto border border-border bg-surface outline-none ${open || mode === "portrait" ? "" : "pointer-events-none invisible"}`}
      style={{ bottom: wide ? tokens.spacing[6] : clearance, top: wide ? tokens.spacing[32] : "50%", zIndex: tokens.layer.panel, boxShadow: tokens.shadow.floating }}>
      <div data-phone-chrome hidden={!phone}>
        <div data-sheet-handle aria-hidden="true" />
        <div data-sheet-heading>
          <button ref={phone ? toggle : undefined} type="button" aria-expanded={open} aria-controls={`${id}-content`} aria-label={t(open ? "shell.panelClose" : "shell.panelOpen")} onClick={() => open ? changeSheet("peek") : changeSheet("half")}>
            <span className="min-w-0 flex-1 truncate">{(open ? panelTitle : undefined) ?? summary ?? t("shell.panelRegion")}</span><svg aria-hidden="true" className="size-4 shrink-0" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2}><path d={open ? "m6 9 6 6 6-6" : "m6 15 6-6 6 6"} /></svg>
          </button>
          {open && mode === "portrait" ? <button type="button" aria-label={t(full ? "shell.panelHalf" : "shell.panelExpand")} onClick={() => changeSheet(full ? "half" : "full")}><span aria-hidden="true">{full ? "↙" : "↗"}</span></button> : null}
        </div>
      </div>
      <div id={`${id}-content`} data-sheet-content aria-hidden={phone && !open || undefined} inert={phone && !open} className="min-h-0 flex-1">{panel}</div>
    </aside>
  </div>;
}
