import { createStore } from "zustand";

/** N3 feeds this single client state from GET /api/notices. */
export const boardUnreadStore = createStore<{ boardUnread: boolean }>()(() => ({ boardUnread: false }));
export function setBoardUnread(boardUnread: boolean) { boardUnreadStore.setState({ boardUnread }); }
export function boardDots(unread: boolean, hasBoard: boolean, target: string | undefined) {
  return { sprite: unread && hasBoard, prompt: unread && hasBoard && target === "board" };
}
