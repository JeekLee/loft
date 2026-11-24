
import { activeWindowStore, useActiveWindow } from "./active-window";

export type SettingsTab = "profile" | "friends" | "notifications" | "blocks" | "perform" | "account";
/** Available settings tabs, in display order. */
export function settingsTabs(): SettingsTab[] {
  return ["profile", "friends", "notifications", "blocks", "perform", "account"];
}
export function settingsTab(value: string | null): SettingsTab {
  if (value === "friends") return "friends";
  if (value === "notifications") return "notifications";
  if (value === "studio" || value === "perform") return "perform";
  return value === "blocks" || value === "account" ? value : "profile";
}
export function openSettings(tab: SettingsTab = "profile") {
  // Unknown deep links fall back to profile.
  activeWindowStore.getState().open({ kind: "settings", tab: settingsTab(tab) });
}
export function closeSettings() {
  activeWindowStore.getState().close("settings");
}
export function useSettingsWindow() {
  const active = useActiveWindow((state) => state.active);
  return {
    open: active?.kind === "settings",
    tab: settingsTab(active?.kind === "settings" ? active.tab : null),
    openSettings,
    closeSettings,
  };
}
