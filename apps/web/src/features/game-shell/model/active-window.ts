import { createStore, useStore } from "zustand";

/** The one game window that may be open over the world at a time (M8 shell). */
export type ActiveWindow =
  | { kind: "settings"; tab: string }
  | { kind: "inventory"; tab: string }
  | { kind: "board"; tab: "notices" | "gatherings" | "studios" | "apply"; focusGatheringId?: string }
  | { kind: "computer" }
  | { kind: "easel"; studioId: string; slot: number }
  /** M22 쪽지함: the selected conversation, or a person without one yet (the first send creates it). */
  | { kind: "messages"; conversationId: string | null; userId: string | null }
  | null;

type ActiveWindowState = {
  active: ActiveWindow;
  open(next: Exclude<ActiveWindow, null>): void;
  close(kind: Exclude<ActiveWindow, null>["kind"]): void;
};

/** Module-level store: opening one window replaces the other; closing only closes the named window. */
export const activeWindowStore = createStore<ActiveWindowState>()((set) => ({
  active: null,
  open: (next) => set({ active: next }),
  close: (kind) => set((s) => (s.active?.kind === kind ? { active: null } : s)),
}));

export function useActiveWindow<T>(selector: (state: ActiveWindowState) => T): T {
  return useStore(activeWindowStore, selector);
}
