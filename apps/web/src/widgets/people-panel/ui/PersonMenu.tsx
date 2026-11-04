import { type KeyboardEvent, useEffect, useId, useLayoutEffect, useRef, useState } from "react";

import { moderationErrorKey, useBlockUser, useIsBlocked, useUnblockUser } from "@/entities/block";
import { useIsMuted, useVoice } from "@/entities/voice";
import { useWorld, type WorldPerson } from "@/entities/world";
import { openReport } from "@/features/report-user";
import { useTranslation } from "@/shared/lib/i18n";
import { showToast } from "@/shared/ui/toast";

type Action = "mute" | "unmute" | "block" | "unblock" | "report";

/**
 * A row's `⋯` menu (plan default): 음소거 / 음소거 해제 (this browser only), 차단 / 차단 해제 (server, mutual) and
 * 신고. A menu button (WAI-ARIA menu pattern): Enter, Space or ArrowDown opens it on the first item, ArrowUp on
 * the last; arrows, Home and End move; Escape or Tab closes it; a click outside closes it. Focus goes back to
 * the button after an action (the report dialog, mounted once by the home page, returns it there too).
 */
export function PersonMenu({ person }: { person: WorldPerson }) {
  const { t } = useTranslation();
  const world = useWorld();
  const voice = useVoice();
  const muted = useIsMuted(person.userId);
  const blocked = useIsBlocked(person.userId);
  const block = useBlockUser(world.now);
  const unblock = useUnblockUser();
  const [open, setOpen] = useState(false);
  const menuId = useId();
  const container = useRef<HTMLDivElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  const items = useRef<(HTMLButtonElement | null)[]>([]);
  const firstFocus = useRef<"first" | "last">("first");
  const menu = useRef<HTMLUListElement>(null);
  /** Opens upward when there is no room below inside the scrolling list (review V7 M4: the last rows). */
  const [dropUp, setDropUp] = useState(false);

  const actions: Action[] = [...(voice ? [muted ? "unmute" : "mute"] as const : []), blocked ? "unblock" : "block", "report"];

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
    const list = items.current.filter((el): el is HTMLButtonElement => el !== null);
    (firstFocus.current === "last" ? list.at(-1) : list[0])?.focus();
    const onPointerDown = (event: PointerEvent) => {
      if (!container.current?.contains(event.target as Node)) setOpen(false);
    };
    document.addEventListener("pointerdown", onPointerDown);
    return () => document.removeEventListener("pointerdown", onPointerDown);
  }, [open]);

  const close = () => {
    setOpen(false);
    trigger.current?.focus();
  };

  const run = (action: Action) => {
    close();
    const onError = (error: unknown) => showToast(t(moderationErrorKey(error)), "error");
    if (action === "mute" || action === "unmute") voice?.setMuted(person.userId, action === "mute");
    else if (action === "block") block.mutate({ userId: person.userId, name: person.name, tag: person.tag }, { onError });
    else if (action === "unblock") unblock.mutate(person.userId, { onError });
    // The dialog lives outside this row (`ReportDialogHost`): it stays if the person leaves meanwhile.
    else openReport({ userId: person.userId, name: person.name });
  };

  const onTriggerKeyDown = (event: KeyboardEvent<HTMLButtonElement>) => {
    if (event.key !== "ArrowDown" && event.key !== "ArrowUp") return;
    event.preventDefault();
    firstFocus.current = event.key === "ArrowUp" ? "last" : "first";
    setOpen(true);
  };

  const onMenuKeyDown = (event: KeyboardEvent<HTMLUListElement>) => {
    const list = items.current.filter((el): el is HTMLButtonElement => el !== null);
    const index = list.indexOf(document.activeElement as HTMLButtonElement);
    const focus = (i: number) => list[(i + list.length) % list.length]?.focus();
    switch (event.key) {
      case "ArrowDown":
        focus(index + 1);
        break;
      case "ArrowUp":
        focus(index - 1);
        break;
      case "Home":
        focus(0);
        break;
      case "End":
        focus(list.length - 1);
        break;
      case "Escape":
        // Not the drawer's Escape (it closes the whole panel).
        event.stopPropagation();
        close();
        break;
      case "Tab":
        setOpen(false);
        return;
      default:
        return;
    }
    event.preventDefault();
  };

  return (
    <div ref={container} className="relative shrink-0">
      <button
        ref={trigger}
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={open ? menuId : undefined}
        aria-label={t("world.people.menu.open", { name: person.name })}
        onClick={() => {
          firstFocus.current = "first";
          setOpen((o) => !o);
        }}
        onKeyDown={onTriggerKeyDown}
        className="flex size-10 items-center justify-center rounded-lg text-text-muted transition-colors hover:bg-surface-raised hover:text-text aria-expanded:bg-surface-raised aria-expanded:text-text"
      >
        <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true" className="size-5">
          <rect x="4" y="11" width="3" height="3" />
          <rect x="10.5" y="11" width="3" height="3" />
          <rect x="17" y="11" width="3" height="3" />
        </svg>
      </button>
      {open ? (
        <ul
          ref={menu}
          id={menuId}
          role="menu"
          aria-label={t("world.people.menu.label", { name: person.name })}
          onKeyDown={onMenuKeyDown}
          className={`absolute right-0 z-10 flex ${dropUp ? "bottom-full mb-1" : "top-full mt-1"} min-w-32 flex-col rounded-lg border border-border bg-surface-raised p-1 shadow-lg`}
        >
          {actions.map((action, i) => (
            <li key={action} role="none">
              <button
                ref={(el) => {
                  items.current[i] = el;
                }}
                type="button"
                role="menuitem"
                tabIndex={-1}
                onClick={() => run(action)}
                className={`flex min-h-10 w-full items-center whitespace-nowrap rounded-md px-3 text-left text-sm transition-colors hover:bg-surface focus:bg-surface focus:outline-none ${
                  action === "block" || action === "report" ? "text-danger" : "text-text"
                }`}
              >
                {t(`world.people.menu.${action}`)}
              </button>
            </li>
          ))}
        </ul>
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
