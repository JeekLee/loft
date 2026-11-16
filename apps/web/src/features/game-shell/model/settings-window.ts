import { features } from "@/shared/config/features";

import { activeWindowStore, useActiveWindow } from "./active-window";

export type SettingsTab = "profile" | "friends" | "notifications" | "blocks" | "perform" | "account";
/** M22 R20b: 알림 holds the friend perform switch (perform) and 쪽지 받기 (messages), so it exists when either is on. */
const notificationsTab = () => features.perform || features.messages;
/** The tabs in order, for the flags this build has. */
export function settingsTabs(): SettingsTab[] {
  return ["profile", "friends", ...(notificationsTab() ? ["notifications" as const] : []), "blocks", ...(features.perform ? ["perform" as const] : []), "account"];
}
export function settingsTab(value: string | null): SettingsTab {
  if (value === "friends") return "friends";
  if (value === "notifications") return notificationsTab() ? "notifications" : "profile";
  if (value === "studio" || value === "perform") return features.perform ? "perform" : "profile";
  return value === "blocks" || value === "account" ? value : "profile";
}
export function openSettings(tab: SettingsTab = "profile") {
  // A tab this build does not have (e.g. 알림 with perform and messages off) opens profile, never an empty pane.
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
