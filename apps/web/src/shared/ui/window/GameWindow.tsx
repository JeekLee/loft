import {
  type CSSProperties,
  type ReactNode,
  type RefObject,
  useEffect,
  useId,
  useRef,
  useState,
} from "react";
import { createPortal } from "react-dom";
import { usePhoneLayout } from "@/shared/lib/media";
import { useTranslation } from "@/shared/lib/i18n";
import { CloseIcon } from "@/shared/ui/icons";
import { pushOverlay } from "@/shared/ui/overlay";
import { tokens } from "@/shared/ui/tokens";
import "./window.css";

export type GameWindowTab = { id: string; label: string; badge?: string };
export type GameWindowTabGroup = { id: string; label: string; icon?: ReactNode; tabs: readonly GameWindowTab[] };
export type GameWindowProps = {
  title: string;
  className?: string;
  kicker?: string;
  children: ReactNode;
  footer?: ReactNode;
  tabs?: readonly GameWindowTab[];
  tabGroups?: readonly GameWindowTabGroup[];
  /** Supply from the caller to preserve category choices across window mounts. */
  tabHistoryRef?: RefObject<Record<string, string>>;
  activeTab?: string;
  onTabChange?: (id: string) => void;
  onClose: () => void;
  /** Route-backed windows already have a browser entry; only local windows push one. */
  historyOwner?: "overlay" | "route";
  returnFocusRef?: RefObject<HTMLElement | null>;
};
const {
  color,
  spacing,
  font,
  line,
  chamfer,
  shadow,
  scrim,
  space,
  focus,
  layer,
  target,
  layout,
} = tokens;
const variables = {
  "--gw-bg": color.surface.DEFAULT,
  "--gw-nav": color.bg,
  "--gw-raised": color.surface.raised,
  "--gw-border": color.border.DEFAULT,
  "--gw-primary": color.primary.DEFAULT,
  "--gw-accent": color.accent,
  "--gw-on-accent": color.bg,
  "--gw-radius": tokens.radius.full,
  "--gw-label": font.size.base[0],
  "--gw-item": font.size.sm[0],
  "--gw-text": color.text.DEFAULT,
  "--gw-muted": color.text.muted,
  "--gw-line": line.hair,
  "--gw-emphasis": line.emphasis,
  "--gw-cut": chamfer.window,
  "--gw-shadow": shadow.floating,
  "--gw-scrim": scrim.window.color,
  "--gw-opacity": scrim.window.opacity,
  "--gw-inset": space.windowInset,
  "--gw-header-block": space.windowHeaderBlock,
  "--gw-chrome-inline": space.windowChromeInline,
  "--gw-focus": focus.width,
  "--gw-offset": focus.offset,
  "--gw-layer": layer.window,
  "--gw-scrim-layer": layer.scrim,
  "--gw-target": target.windowControl,
  "--gw-width": layout.window.width,
  "--gw-height": layout.window.height,
  "--gw-nav-width": layout.window.navWidth,
  "--gw-gap": spacing[2],
  "--gw-pad": spacing[6],
  "--gw-small": spacing[4],
  "--gw-title": font.size.xl[0],
  "--gw-kicker": font.size.xs[0],
  "--gw-font": font.family.sans.join(","),
} as CSSProperties;

/** Mount to open. Controlled tabs use automatic activation and vertical arrow navigation. */
export function GameWindow({
  title,
  className,
  kicker,
  children,
  footer,
  tabs,
  tabGroups,
  tabHistoryRef,
  activeTab,
  onTabChange,
  onClose,
  historyOwner = "overlay",
  returnFocusRef,
}: GameWindowProps) {
  const { t } = useTranslation();
  const mode = usePhoneLayout();
  const phone = mode !== "desktop";
  const id = useId();
  const panel = useRef<HTMLDivElement>(null);
  const heading = useRef<HTMLHeadingElement>(null);
  const [container] = useState(() => document.createElement("div"));
  const closeRef = useRef(onClose);
  closeRef.current = onClose;
  const returnRef = useRef(returnFocusRef);
  returnRef.current = returnFocusRef;
  const groups = tabGroups?.filter((group) => group.tabs.length);
  const allTabs = groups ? groups.flatMap((group) => group.tabs) : tabs;
  const selected = allTabs?.find((tab) => tab.id === activeTab) ?? allTabs?.[0];
  const selectedGroup = groups?.find((group) => group.tabs.some((tab) => tab.id === selected?.id));
  const localHistory = useRef<Record<string, string>>({});
  const lastUsed = tabHistoryRef ?? localHistory;
  const itemTabs = phone && selectedGroup ? selectedGroup.tabs : allTabs;
  const selectTab = (tab: string) => {
    const group = groups?.find((group) => group.tabs.some((item) => item.id === tab));
    if (group) lastUsed.current[group.id] = tab;
    onTabChange?.(tab);
  };
  const selectGroup = (group: GameWindowTabGroup) => {
    if (selectedGroup && selected) lastUsed.current[selectedGroup.id] = selected.id;
    selectTab(group.tabs.find((tab) => tab.id === lastUsed.current[group.id])?.id ?? group.tabs[0]!.id);
  };
  const tabId = (tab: string) => `${id}-tab-${tab}`;
  function renderTab(tab: GameWindowTab, category?: GameWindowTabGroup) {
    const index = itemTabs?.findIndex((item) => item.id === tab.id) ?? 0;
    return <button type="button" role="tab" id={tabId(tab.id)} key={tab.id}
      className={category ? "game-window-category-label game-window-category-tab" : undefined}
      aria-label={tab.badge ? `${tab.label} ${tab.badge}` : undefined} aria-controls={`${id}-panel`} aria-selected={selected?.id === tab.id}
      tabIndex={selected?.id === tab.id ? 0 : -1}
      onClick={() => selectTab(tab.id)} onKeyDown={(event) => {
        if (!itemTabs?.length) return;
        let next: number;
        if (event.key === (phone ? "ArrowRight" : "ArrowDown")) next = (index + 1) % itemTabs.length;
        else if (event.key === (phone ? "ArrowLeft" : "ArrowUp")) next = (index - 1 + itemTabs.length) % itemTabs.length;
        else if (event.key === "Home") next = 0;
        else if (event.key === "End") next = itemTabs.length - 1;
        else return;
        event.preventDefault();
        const targetTab = itemTabs[next];
        if (targetTab) {
          selectTab(targetTab.id);
          document.getElementById(tabId(targetTab.id))?.focus();
        }
      }}>{category?.icon}{category?.label ?? tab.label}{tab.badge ? <span className="ml-2 bg-warm px-1 text-xs text-bg">{tab.badge}</span> : null}</button>;
  }
  function renderTabs(items: readonly GameWindowTab[], label: string) {
    return <div className="game-window-tabs" role="tablist" aria-label={label}
      aria-orientation={phone ? "horizontal" : "vertical"}>{items.map((tab) => renderTab(tab))}</div>;
  }
  useEffect(() => {
    const previous =
      document.activeElement instanceof HTMLElement
        ? document.activeElement
        : null;
    document.body.append(container);
    return pushOverlay({
      container,
      dismissOnBack: phone && historyOwner === "overlay",
      panel: panel.current!,
      baseLayer: layer.window,
      onClose: () => closeRef.current(),
      initialFocus: () => heading.current,
      returnFocus: returnRef.current?.current ?? previous,
    });
  }, [container, phone, historyOwner]);
  return createPortal(
    <div className={className ? `game-window-host ${className}` : "game-window-host"} data-phone-window={phone || undefined} style={{ ...variables, "--gw-phone-top": mode === "landscape" ? layout.phone.landscapeTop : layout.phone.top, "--gw-phone-bottom": mode === "landscape" ? layout.phone.landscapeBottom : layout.phone.bottom, "--gw-phone-target": layout.phone.target } as CSSProperties}>
      <div className="game-window-scrim" aria-hidden="true" />
      <div className="game-window-position">
        <div
          className="game-window"
          ref={panel}
          role="dialog"
          aria-modal="true"
          aria-labelledby={`${id}-title`}
        >
          <header className="game-window-header">
            <div>
              {kicker && <p className="game-window-kicker">{kicker}</p>}
              <h2 ref={heading} tabIndex={-1} id={`${id}-title`}>
                {title}
              </h2>
            </div>
            <button
              className="game-window-close"
              type="button"
              aria-label={t("common.close")}
              onClick={onClose}
            >
              <CloseIcon />
              <kbd>{t("common.escapeKey")}</kbd>
            </button>
          </header>
          <div className="game-window-body">
            {groups?.length ? (
              <div className="game-window-grouped-nav">
                {phone ? <>
                  <div className="game-window-categories" role="group" aria-label={title}>
                    {groups.map((group) => <button type="button" key={group.id}
                      id={`${id}-group-${group.id}`} aria-controls={`${id}-panel`} aria-pressed={group.id === selectedGroup?.id}
                      onClick={() => selectGroup(group)}>{group.icon}{group.label}</button>)}
                  </div>
                  {selectedGroup && selectedGroup.tabs.length > 1 ? renderTabs(selectedGroup.tabs, selectedGroup.label) : null}
                </> : <div className="game-window-tabs game-window-group-items" role="tablist" aria-label={title} aria-orientation="vertical">
                  {groups.map((group) => <div className="game-window-tab-group" role="presentation" key={group.id}>
                    {group.tabs.length === 1 && group.tabs[0]?.label === group.label ? renderTab(group.tabs[0]!, group) : <>
                      <p className="game-window-category-label">{group.icon}{group.label}</p>
                      <div className="game-window-category-items">{group.tabs.map((tab) => renderTab(tab))}</div>
                    </>}
                  </div>)}
                </div>}
              </div>
            ) : !groups && tabs?.length ? renderTabs(tabs, title) : null}
            <div
              className="game-window-content"
              id={`${id}-panel`}
              role={selected ? "tabpanel" : undefined}
              aria-labelledby={selected ? phone && selectedGroup?.tabs.length === 1 ? `${id}-group-${selectedGroup.id}` : tabId(selected.id) : undefined}
              tabIndex={selected ? 0 : undefined}
            >
              {children}
            </div>
          </div>
          {footer && <footer className="game-window-footer">{footer}</footer>}
        </div>
      </div>
    </div>,
    container,
  );
}
