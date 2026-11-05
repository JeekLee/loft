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

export type GameWindowTab = { id: string; label: string };
export type GameWindowProps = {
  title: string;
  kicker?: string;
  children: ReactNode;
  footer?: ReactNode;
  tabs?: readonly GameWindowTab[];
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
  "--gw-font": font.family.pixel.join(","),
} as CSSProperties;

/** Mount to open. Controlled tabs use automatic activation and vertical arrow navigation. */
export function GameWindow({
  title,
  kicker,
  children,
  footer,
  tabs,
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
  const selected = tabs?.find((tab) => tab.id === activeTab) ?? tabs?.[0];
  const tabId = (tab: string) => `${id}-tab-${tab}`;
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
    <div className="game-window-host" data-phone-window={phone || undefined} style={{ ...variables, "--gw-phone-top": mode === "landscape" ? layout.phone.landscapeTop : layout.phone.top, "--gw-phone-bottom": mode === "landscape" ? layout.phone.landscapeBottom : layout.phone.bottom, "--gw-phone-target": layout.phone.target } as CSSProperties}>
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
            {tabs?.length ? (
              <div
                className="game-window-tabs"
                role="tablist"
                aria-label={title}
                aria-orientation={phone ? "horizontal" : "vertical"}
              >
                {tabs.map((tab, index) => (
                  <button
                    type="button"
                    role="tab"
                    id={tabId(tab.id)}
                    key={tab.id}
                    aria-controls={`${id}-panel`}
                    aria-selected={selected?.id === tab.id}
                    tabIndex={selected?.id === tab.id ? 0 : -1}
                    onClick={() => onTabChange?.(tab.id)}
                    onKeyDown={(event) => {
                      let next: number;
                      if (event.key === (phone ? "ArrowRight" : "ArrowDown"))
                        next = (index + 1) % tabs.length;
                      else if (event.key === (phone ? "ArrowLeft" : "ArrowUp"))
                        next = (index - 1 + tabs.length) % tabs.length;
                      else if (event.key === "Home") next = 0;
                      else if (event.key === "End") next = tabs.length - 1;
                      else return;
                      event.preventDefault();
                      const targetTab = tabs[next];
                      if (targetTab) {
                        onTabChange?.(targetTab.id);
                        document.getElementById(tabId(targetTab.id))?.focus();
                      }
                    }}
                  >
                    {tab.label}
                  </button>
                ))}
              </div>
            ) : null}
            <div
              className="game-window-content"
              id={`${id}-panel`}
              role={selected ? "tabpanel" : undefined}
              aria-labelledby={selected ? tabId(selected.id) : undefined}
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
