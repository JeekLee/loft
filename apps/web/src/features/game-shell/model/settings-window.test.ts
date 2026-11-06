import { afterEach, expect, it } from "vitest";
import { activeWindowStore } from "./active-window";
import { closeSettings, openSettings, settingsTab } from "./settings-window";

afterEach(() => activeWindowStore.setState({ active: null }));
it("opens profile by default and replaces inventory", () => {
  activeWindowStore.getState().open({ kind: "inventory", tab: "songs" });
  openSettings();
  expect(activeWindowStore.getState().active).toEqual({ kind: "settings", tab: "profile" });
  openSettings("blocks");
  expect(activeWindowStore.getState().active).toEqual({ kind: "settings", tab: "blocks" });
});
it("closing settings does not close inventory", () => {
  activeWindowStore.getState().open({ kind: "inventory", tab: "avatar" });
  closeSettings();
  expect(activeWindowStore.getState().active?.kind).toBe("inventory");
});
it("narrows deep links with a safe profile fallback", () => {
  expect(settingsTab("studio")).toBe("studio");
  expect(settingsTab("account")).toBe("account");
  expect(settingsTab("bogus")).toBe("profile");
  expect(settingsTab(null)).toBe("profile");
});
