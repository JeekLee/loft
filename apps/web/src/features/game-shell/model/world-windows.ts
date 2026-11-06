import { features } from "@/shared/config/features";
import { useEffect } from "react";
import { activeWindowStore, useActiveWindow } from "./active-window";

export type BoardTab = "notices" | "studios" | "apply";

export function openBoard(tab: BoardTab = "notices") {
  activeWindowStore.getState().open({ kind: "board", tab: features.studios ? tab : "notices" });
}
export function closeBoard() {
  activeWindowStore.getState().close("board");
}
export function openComputer() {
  if (!features.studios) return;
  activeWindowStore.getState().open({ kind: "computer" });
}
export function closeComputer() {
  activeWindowStore.getState().close("computer");
}
export function useBoardWindow() {
  const active = useActiveWindow((s) => s.active);
  return {
    open: active?.kind === "board",
    tab: active?.kind === "board" ? active.tab : "notices" as BoardTab,
    openBoard,
    closeBoard,
  };
}
export function useComputerWindow() {
  return {
    open: useActiveWindow((s) => s.active?.kind === "computer"),
    openComputer,
    closeComputer,
  };
}

/** E closes these local interaction windows; GameWindow owns Esc and phone Back. */
export function useWorldWindowShortcut(kind: "board" | "computer") {
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (
        event.code !== "KeyE" || event.repeat || event.isComposing ||
        event.defaultPrevented || event.ctrlKey || event.metaKey || event.altKey || event.shiftKey
      ) return;
      if (event.target instanceof HTMLElement && (
        event.target.isContentEditable ||
        event.target.closest("input,textarea,select,[contenteditable='true'],[role='menu']")
      )) return;
      if (activeWindowStore.getState().active?.kind !== kind) return;
      // A nested dialog owns its keyboard until dismissed.
      if (document.querySelectorAll("[aria-modal='true']").length !== 1) return;
      event.preventDefault();
      activeWindowStore.getState().close(kind);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [kind]);
}
