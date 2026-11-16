import { afterEach, expect, it, vi } from "vitest";
import { activeWindowStore } from "./active-window";
import { closeSettings, openSettings, settingsTab, settingsTabs } from "./settings-window";

const flags = vi.hoisted(() => ({ features: { perform: true, messages: true } }));
vi.mock("@/shared/config/features", () => flags);

afterEach(() => { activeWindowStore.setState({ active: null }); Object.assign(flags.features, { perform: true, messages: true }); });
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
  expect(settingsTab("studio")).toBe("perform");
  expect(settingsTab("perform")).toBe("perform");
  expect(settingsTab("account")).toBe("account");
  expect(settingsTab("bogus")).toBe("profile");
  expect(settingsTab(null)).toBe("profile");
});

// M22 R20b: 알림 holds the perform switch (perform) and 쪽지 받기 (messages); it exists when either is on.
it.each([
  [true, true, ["profile", "friends", "notifications", "blocks", "perform", "account"]],
  [true, false, ["profile", "friends", "notifications", "blocks", "perform", "account"]],
  [false, true, ["profile", "friends", "notifications", "blocks", "account"]],
  [false, false, ["profile", "friends", "blocks", "account"]],
])("perform %s × messages %s: tabs and the 알림 deep link", (perform, messages, tabs) => {
  Object.assign(flags.features, { perform, messages });
  expect(settingsTabs()).toEqual(tabs);
  expect(settingsTab("notifications")).toBe(perform || messages ? "notifications" : "profile");
});

it("openSettings narrows a tab this build does not have (both flags off: no 알림, no Perform)", () => {
  Object.assign(flags.features, { perform: false, messages: false });
  openSettings("notifications");
  expect(activeWindowStore.getState().active).toEqual({ kind: "settings", tab: "profile" });
  openSettings("perform");
  expect(activeWindowStore.getState().active).toEqual({ kind: "settings", tab: "profile" });
  Object.assign(flags.features, { messages: true });
  openSettings("notifications");
  expect(activeWindowStore.getState().active).toEqual({ kind: "settings", tab: "notifications" });
});
