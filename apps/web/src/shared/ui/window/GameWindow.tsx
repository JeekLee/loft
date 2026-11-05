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
import { useTranslation } from "@/shared/lib/i18n";
import { CloseIcon } from "@/shared/ui/icons";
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
  returnFocusRef?: RefObject<HTMLElement | null>;
};
const selector =
  "a[href],button:not(:disabled),input:not(:disabled),select:not(:disabled),textarea:not(:disabled),[tabindex]";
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
  returnFocusRef,
}: GameWindowProps) {
  const { t } = useTranslation();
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
  const focusable = () =>
    [...(panel.current?.querySelectorAll<HTMLElement>(selector) ?? [])].filter(
      (element) =>
        element.tabIndex >= 0 &&
        !element.closest("[hidden],[inert]") &&
        element.getAttribute("aria-disabled") !== "true",
    );
  useEffect(() => {
    const previous =
      document.activeElement instanceof HTMLElement
        ? document.activeElement
        : null;
    document.body.append(container);
    const isolated = new Set<Element>();
    const isolate = () => {
      for (const child of document.body.children)
        if (child !== container && !child.hasAttribute("inert")) {
          child.setAttribute("inert", "");
          isolated.add(child);
        }
    };
    isolate();
    heading.current?.focus();
    const onKey = (event: KeyboardEvent) => {
      if (container.hasAttribute("inert") || event.defaultPrevented) return;
      if (event.key === "Escape") {
        event.preventDefault();
        closeRef.current();
      }
      if (event.key === "Tab") {
        const items = focusable();
        const first = items[0];
        const last = items.at(-1);
        if (!first || !last) {
          event.preventDefault();
          heading.current?.focus();
          return;
        }
        if (!items.includes(document.activeElement as HTMLElement)) {
          event.preventDefault();
          (event.shiftKey ? last : first).focus();
        } else if (event.shiftKey && document.activeElement === first) {
          event.preventDefault();
          last.focus();
        } else if (!event.shiftKey && document.activeElement === last) {
          event.preventDefault();
          first.focus();
        }
      }
    };
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("keydown", onKey);
      isolated.forEach((element) => element.removeAttribute("inert"));
      container.remove();
      (returnRef.current?.current ?? previous)?.focus();
    };
  }, [container]);
  return createPortal(
    <div className="game-window-host" style={variables}>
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
                aria-orientation="vertical"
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
                      if (event.key === "ArrowDown")
                        next = (index + 1) % tabs.length;
                      else if (event.key === "ArrowUp")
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
