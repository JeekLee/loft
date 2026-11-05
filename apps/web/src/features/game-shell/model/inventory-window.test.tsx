// @vitest-environment jsdom
import {
  cleanup,
  fireEvent,
  render,
  renderHook,
  act,
} from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { activeWindowStore } from "./active-window";
import { useInventoryWindow, useInventoryShortcut } from "./inventory-window";
const perform = vi.hoisted(() => ({ active: false }));
vi.mock("@/entities/perform", () => ({
  usePerformState: () => perform.active,
}));
afterEach(() => {
  perform.active = false;
  cleanup();
  activeWindowStore.setState({ active: null });
  vi.restoreAllMocks();
});
it("opens a typed tab and replaces settings", () => {
  activeWindowStore.getState().open({ kind: "settings", tab: "profile" });
  const { result } = renderHook(useInventoryWindow);
  act(() => result.current.openInventory("avatar"));
  expect(result.current.open).toBe(true);
  expect(result.current.tab).toBe("avatar");
  act(() => result.current.closeInventory());
  expect(result.current.open).toBe(false);
});
function Shortcut({ performing = false }: { performing?: boolean }) {
  useInventoryShortcut(performing);
  return null;
}
it("I toggles inventory", () => {
  render(<Shortcut />);
  fireEvent.keyDown(window, { code: "KeyI" });
  expect(activeWindowStore.getState().active?.kind).toBe("inventory");
  fireEvent.keyDown(window, { code: "KeyI" });
  expect(activeWindowStore.getState().active).toBeNull();
});
it.each(["input", "textarea", "div"])("ignores typing in %s", (tag) => {
  render(<Shortcut />);
  const field = document.createElement(tag);
  if (tag === "div") field.setAttribute("contenteditable", "true");
  document.body.append(field);
  fireEvent.keyDown(field, { code: "KeyI" });
  expect(activeWindowStore.getState().active).toBeNull();
  field.remove();
});
it("ignores other dialogs", () => {
  render(<Shortcut />);
  const dialog = document.createElement("div");
  dialog.setAttribute("role", "dialog");
  document.body.append(dialog);
  fireEvent.keyDown(window, { code: "KeyI" });
  expect(activeWindowStore.getState().active).toBeNull();
  dialog.remove();
});
it("ignores perform screen", () => {
  render(<Shortcut performing />);
  fireEvent.keyDown(window, { code: "KeyI" });
  expect(activeWindowStore.getState().active).toBeNull();
});


it("ignores the active performance state", () => {
  perform.active = true;
  render(<Shortcut />);
  fireEvent.keyDown(window, { code: "KeyI" });
  expect(activeWindowStore.getState().active).toBeNull();
});
it("opening settings replaces inventory; closing inventory does not close settings", () => {
  const { result } = renderHook(useInventoryWindow);
  act(() => result.current.openInventory());
  act(() =>
    activeWindowStore.getState().open({ kind: "settings", tab: "profile" }),
  );
  expect(result.current.open).toBe(false);
  act(() => result.current.closeInventory());
  expect(activeWindowStore.getState().active?.kind).toBe("settings");
});
