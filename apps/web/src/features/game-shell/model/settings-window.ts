import { features } from "@/shared/config/features";

import { activeWindowStore, useActiveWindow } from "./active-window";

export type SettingsTab = "profile" | "friends" | "notifications" | "blocks" | "perform" | "account";
export function settingsTab(value: string | null): SettingsTab {
  if (value === "friends") return "friends";
  // M22: 알림 holds the friend perform switch, so it exists only with the perform capability (W2 adds messages).
  if (value === "notifications") return features.perform ? "notifications" : "profile";
  if (value === "studio" || value === "perform") return features.perform ? "perform" : "profile";
  return value === "blocks" || value === "account" ? value : "profile";
}
export function openSettings(tab: SettingsTab = "profile") {
  activeWindowStore.getState().open({ kind: "settings", tab });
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
