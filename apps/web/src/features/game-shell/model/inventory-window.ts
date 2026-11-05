import { useEffect } from "react";
import { usePerformState } from "@/entities/perform";
import { features } from "@/shared/config/features";
import { activeWindowStore, useActiveWindow } from "./active-window";

export type InventoryTab = "songs" | "avatar";
export function openInventory(tab: InventoryTab = "songs") {
  if (features.uiV2)
    activeWindowStore.getState().open({ kind: "inventory", tab });
}
export function closeInventory() {
  activeWindowStore.getState().close("inventory");
}
export function useInventoryWindow() {
  const active = useActiveWindow((state) => state.active);
  return {
    open: features.uiV2 && active?.kind === "inventory",
    tab: (active?.kind === "inventory" && active.tab === "avatar"
      ? "avatar"
      : "songs") as InventoryTab,
    openInventory,
    closeInventory,
  };
}
/** Mounted in the world; an explicit perform-screen guard also supports a future dedicated screen. */
export function useInventoryShortcut(performScreen = false) {
  const performing = usePerformState((state) => state.active !== null);
  useEffect(() => {
    if (!features.uiV2) return;
    const onKey = (event: KeyboardEvent) => {
      if (
        performScreen ||
        performing ||
        event.code !== "KeyI" ||
        event.repeat ||
        event.isComposing ||
        event.defaultPrevented ||
        event.ctrlKey ||
        event.metaKey ||
        event.altKey ||
        event.shiftKey
      )
        return;
      const target = event.target;
      if (
        target instanceof HTMLElement &&
        (target.isContentEditable ||
          target.closest(
            "input,textarea,select,[contenteditable]:not([contenteditable='false']),[role='menu']",
          ))
      )
        return;
      const dialogs = [
        ...document.querySelectorAll(
          "[role='dialog'],[role='alertdialog'],dialog[open]",
        ),
      ];
      if (
        dialogs.some(
          (dialog) => !dialog.querySelector(".inventory-window-marker"),
        )
      )
        return;
      if (activeWindowStore.getState().active?.kind === "inventory")
        closeInventory();
      else openInventory();
      event.preventDefault();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [performScreen, performing]);
}
