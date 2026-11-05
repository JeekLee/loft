import { useEffect, useRef } from "react";
import { useLocation, useNavigate } from "react-router";

import { settingsTab, useInventoryWindow, useSettingsWindow } from "@/features/game-shell";
import { HomePage } from "@/pages/home";
import { routePaths, settingsTabPath } from "@/shared/config/routes";
import { SettingsWindow } from "@/widgets/settings-window";

/** Shared route parent keeps the world mounted across / and /settings. */
export function WorldSettingsRoute() {
  const location = useLocation();
  const navigate = useNavigate();
  const { openSettings, closeSettings } = useSettingsWindow();
  const inventory = useInventoryWindow();
  const inventoryWasOpen = useRef(inventory.open);
  const uploadAnchor = location.hash === "#my-uploads";
  const onSettingsRoute = location.pathname === routePaths.settings && !uploadAnchor;
  useEffect(() => {
    if (location.pathname === routePaths.settings && uploadAnchor)
      void navigate(`${routePaths.home}#my-uploads`, { replace: true });
  }, [location.pathname, uploadAnchor, navigate]);
  useEffect(() => {
    if (onSettingsRoute) openSettings(settingsTab(new URLSearchParams(location.search).get("tab")));
    else closeSettings();
  }, [onSettingsRoute, location.search, openSettings, closeSettings]);
  useEffect(() => {
    if (onSettingsRoute && inventory.open && !inventoryWasOpen.current) void navigate(routePaths.home, { replace: true });
    inventoryWasOpen.current = inventory.open;
  }, [onSettingsRoute, inventory.open, navigate]);
  const historyOwner = onSettingsRoute ? "route" : "overlay";
  return <>
    <HomePage />
    <SettingsWindow historyOwner={historyOwner} onClose={() => {
      closeSettings();
      if (onSettingsRoute) void navigate(routePaths.home, { replace: true });
    }} onTabChange={(tab) => {
      openSettings(tab);
      if (onSettingsRoute) void navigate(settingsTabPath(tab), { replace: true });
    }} />
  </>;
}
