import { useEffect, useId, useLayoutEffect, useRef, useState } from "react";

import { type WorldPerson } from "@/entities/world";
import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";
import { useMenuKeyboard } from "@/shared/ui/menu";
import { PersonActions } from "./PersonActions";

/**
 * A row's `⋯` menu (plan default): 음소거 / 음소거 해제 (this browser only), 차단 / 차단 해제 (server, mutual) and
 * 신고. A menu button (WAI-ARIA menu pattern): Enter, Space or ArrowDown opens it on the first item, ArrowUp on
 * the last; arrows, Home and End move; Escape or Tab closes it; a click outside closes it. Focus goes back to
 * the button after an action (the report dialog, mounted once by the home page, returns it there too).
 */
export function PersonMenu({ person }: { person: WorldPerson }) {
  const { t } = useTranslation();
  const [open, setOpen] = useState(false);
  const menuId = useId();
  const container = useRef<HTMLDivElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  const menu = useRef<HTMLDivElement>(null);
  const keyboard = useMenuKeyboard({ open, setOpen, trigger, menu });
  /** Opens upward when there is no room below inside the scrolling list (review V7 M4: the last rows). */
  const [dropUp, setDropUp] = useState(false);

  useLayoutEffect(() => {
    if (!open) {
      setDropUp(false);
      return;
    }
    const el = menu.current;
    if (!el || !trigger.current) return;
    const bounds = scrollBounds(el);
    const below = el.getBoundingClientRect();
    const above = trigger.current.getBoundingClientRect().top - below.height;
    setDropUp(below.bottom > bounds.bottom && above >= bounds.top);
  }, [open]);

  useEffect(() => {
    if (!open) return;
    const onPointerDown = (event: PointerEvent) => {
      if (!container.current?.contains(event.target as Node)) setOpen(false);
    };
    document.addEventListener("pointerdown", onPointerDown);
    return () => document.removeEventListener("pointerdown", onPointerDown);
  }, [open]);

  const close = keyboard.close;

  return (
    <div ref={container} className="relative shrink-0">
      <button
        ref={trigger}
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={open ? menuId : undefined}
        aria-label={t("world.people.menu.open", { name: person.name })}
        onClick={keyboard.onTriggerClick}
        onKeyDown={keyboard.onTriggerKeyDown}
        className={`flex ${features.friends ? "size-12" : "size-10"} items-center justify-center rounded-lg text-text-muted transition-colors hover:bg-surface-raised hover:text-text aria-expanded:bg-surface-raised aria-expanded:text-text`}
      >
        <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true" className="size-5">
          <rect x="4" y="11" width="3" height="3" />
          <rect x="10.5" y="11" width="3" height="3" />
          <rect x="17" y="11" width="3" height="3" />
        </svg>
      </button>
      {open ? (
        <div
          ref={menu}
          id={menuId}
          role="menu"
          aria-label={t("world.people.menu.label", { name: person.name })}
          onKeyDown={keyboard.onMenuKeyDown}
          className={`absolute right-0 z-10 flex ${dropUp ? "bottom-full mb-1" : "top-full mt-1"} min-w-32 flex-col rounded-lg border border-border bg-surface-raised p-1 shadow-lg`}
        >
          <PersonActions person={person} menu onDone={close} />
        </div>
      ) : null}
    </div>
  );
}

/** The visible box the menu must fit in: the nearest scrolling ancestor, else the window. */
function scrollBounds(el: HTMLElement): { top: number; bottom: number } {
  for (let node = el.parentElement; node; node = node.parentElement) {
    const overflow = getComputedStyle(node).overflowY;
    if (overflow === "auto" || overflow === "scroll") {
      const rect = node.getBoundingClientRect();
      return { top: rect.top, bottom: rect.bottom };
    }
  }
  return { top: 0, bottom: window.innerHeight };
}
