import { useEffect } from "react";
import { useLocation, useNavigate } from "react-router";

import { settingsTab, useSettingsWindow } from "@/features/game-shell";
import { HomePage } from "@/pages/home";
import { routePaths, settingsTabPath } from "@/shared/config/routes";
import { SettingsWindow } from "@/widgets/settings-window";

/** Shared route parent keeps the world mounted across / and /settings. */
export function WorldSettingsRoute() {
  const location = useLocation();
  const navigate = useNavigate();
  const { openSettings, closeSettings } = useSettingsWindow();
  const onSettingsRoute = location.pathname === routePaths.settings;
  useEffect(() => {
    if (onSettingsRoute) openSettings(settingsTab(new URLSearchParams(location.search).get("tab")));
    else closeSettings();
  }, [onSettingsRoute, location.search, openSettings, closeSettings]);
  return <>
    <HomePage />
    <SettingsWindow onClose={() => {
      closeSettings();
      if (onSettingsRoute) void navigate(routePaths.home, { replace: true });
    }} onTabChange={(tab) => {
      openSettings(tab);
      if (onSettingsRoute) void navigate(settingsTabPath(tab), { replace: true });
    }} />
  </>;
}
