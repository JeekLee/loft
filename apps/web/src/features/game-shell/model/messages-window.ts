import { activeWindowStore, useActiveWindow } from "./active-window";

/**
 * M22 R21: the 쪽지함 window's open state and selection live here, so the HUD ✉, the avatar popover, the people ⋯
 * menu and the inbox's message row open it without importing the window widget.
 */
export function openMessages(target: { conversationId?: string | null; userId?: string | null } = {}) {
  activeWindowStore.getState().open({ kind: "messages", conversationId: target.conversationId ?? null, userId: target.conversationId ? null : target.userId ?? null });
}
/** Phone "‹": back from a thread to the list (desktop shows both). */
export function showMessageList() {
  if (activeWindowStore.getState().active?.kind === "messages") openMessages();
}
export function closeMessages() {
  activeWindowStore.getState().close("messages");
}
export function useMessagesWindow() {
  const active = useActiveWindow(state => state.active);
  return active?.kind === "messages" ? { open: true, conversationId: active.conversationId, userId: active.userId } as const : { open: false, conversationId: null, userId: null } as const;
}
