import { type KeyboardEvent, type RefObject, useEffect, useRef } from "react";

/** Composite menu keyboard behavior, shared by people and friends; phone sheets keep normal buttons. */
export function useMenuKeyboard<T extends HTMLElement>({ open, setOpen, trigger, menu, enabled = true }: {
  open: boolean;
  setOpen: (open: boolean) => void;
  trigger: RefObject<HTMLButtonElement | null>;
  menu: RefObject<T | null>;
  enabled?: boolean;
}) {
  const firstFocus = useRef<"first" | "last">("first");
  const items = () => [...(menu.current?.querySelectorAll<HTMLButtonElement>('[role="menuitem"]') ?? [])];
  useEffect(() => {
    if (!open || !enabled) return;
    const list = [...(menu.current?.querySelectorAll<HTMLButtonElement>('[role="menuitem"]') ?? [])];
    (firstFocus.current === "last" ? list.at(-1) : list[0])?.focus();
  }, [open, enabled, menu]);
  const close = () => { setOpen(false); trigger.current?.focus(); };
  const onTriggerKeyDown = (event: KeyboardEvent<HTMLButtonElement>) => {
    if (!enabled || (event.key !== "ArrowDown" && event.key !== "ArrowUp")) return;
    event.preventDefault();
    firstFocus.current = event.key === "ArrowUp" ? "last" : "first";
    setOpen(true);
  };
  const onTriggerClick = () => { firstFocus.current = "first"; setOpen(!open); };
  const onMenuKeyDown = (event: KeyboardEvent<T>) => {
    if (!enabled) return;
    const list = items();
    const index = list.indexOf(document.activeElement as HTMLButtonElement);
    const focus = (position: number) => list[(position + list.length) % list.length]?.focus();
    switch (event.key) {
      case "ArrowDown": focus(index + 1); break;
      case "ArrowUp": focus(index - 1); break;
      case "Home": focus(0); break;
      case "End": focus(list.length - 1); break;
      case "Escape": event.stopPropagation(); close(); break;
      case "Tab":
        // Let native Tab/Shift+Tab move from the trigger to the next/previous control, never through items.
        close();
        return;
      default: return;
    }
    event.preventDefault();
  };
  return { close, onTriggerKeyDown, onTriggerClick, onMenuKeyDown };
}
