import { afterEach, expect, it } from "vitest";
import { activeWindowStore } from "./active-window";
import { closeMessages, openMessages, showMessageList } from "./messages-window";

afterEach(() => activeWindowStore.setState({ active: null }));
it("opens the list, a conversation or a person, replacing another window (R21)", () => {
  activeWindowStore.getState().open({ kind: "settings", tab: "profile" });
  openMessages();
  expect(activeWindowStore.getState().active).toEqual({ kind: "messages", conversationId: null, userId: null });
  openMessages({ conversationId: "c1" });
  expect(activeWindowStore.getState().active).toEqual({ kind: "messages", conversationId: "c1", userId: null });
  openMessages({ userId: "u2" });
  expect(activeWindowStore.getState().active).toEqual({ kind: "messages", conversationId: null, userId: "u2" });
  showMessageList();
  expect(activeWindowStore.getState().active).toEqual({ kind: "messages", conversationId: null, userId: null });
});
it("closing messages leaves another window alone; the list step needs the window open", () => {
  activeWindowStore.getState().open({ kind: "inventory", tab: "songs" });
  closeMessages();
  showMessageList();
  expect(activeWindowStore.getState().active?.kind).toBe("inventory");
  openMessages({ conversationId: "c1" });
  closeMessages();
  expect(activeWindowStore.getState().active).toBeNull();
});
