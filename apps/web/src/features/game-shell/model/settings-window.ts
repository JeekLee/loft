import { activeWindowStore, useActiveWindow } from "./active-window";

export type SettingsTab = "profile" | "blocks" | "studio" | "account";
export function settingsTab(value: string | null): SettingsTab {
  return value === "blocks" || value === "studio" || value === "account" ? value : "profile";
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
