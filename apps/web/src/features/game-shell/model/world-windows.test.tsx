// @vitest-environment jsdom
import { act, cleanup, renderHook } from "@testing-library/react";
import { afterEach, expect, it } from "vitest";
import { activeWindowStore } from "./active-window";
import { openGatheringBoard, openBoard, closeBoard, openComputer, closeComputer, useBoardWindow, useComputerWindow } from "./world-windows";
afterEach(() => { cleanup(); activeWindowStore.setState({ active: null }); });
it("board defaults to notices, accepts tabs, replaces other windows and closes by kind", () => {
  const { result } = renderHook(useBoardWindow);
  act(() => openBoard()); expect(result.current.open).toBe(true); expect(result.current.tab).toBe("notices");
  act(() => openBoard("apply")); expect(result.current.tab).toBe("apply");
  act(() => openComputer()); expect(result.current.open).toBe(false);
  closeBoard(); expect(activeWindowStore.getState().active?.kind).toBe("computer");
  closeComputer(); expect(activeWindowStore.getState().active).toBeNull();
});
it("computer hook and one-window rule replace inventory and settings", () => {
  const { result } = renderHook(useComputerWindow);
  activeWindowStore.getState().open({ kind: "inventory", tab: "songs" });
  act(() => openComputer()); expect(result.current.open).toBe(true);
  act(() => openBoard("studios")); expect(result.current.open).toBe(false);
  activeWindowStore.getState().open({ kind: "settings", tab: "profile" });
  closeComputer(); expect(activeWindowStore.getState().active?.kind).toBe("settings");
});

it("opens the board from another window on events with a focused gathering, clears focus on normal navigation", () => {
  const { result } = renderHook(useBoardWindow);
  act(() => openComputer()); act(() => openGatheringBoard("event-id"));
  expect(result.current.open).toBe(true); expect(result.current.tab).toBe("gatherings");
  expect(result.current.focusGatheringId).toBe("event-id");
  act(() => openBoard("notices")); expect(result.current.focusGatheringId).toBeUndefined();
});
