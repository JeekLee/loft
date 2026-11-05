import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { useLocation } from "react-router";
import { isOnboarded, setViewer, useViewer } from "@/entities/viewer";
import { useWorldState } from "@/entities/world";
import { AvatarEditor } from "@/features/avatar-editor";
import {
  openInventory,
  useInventoryShortcut,
  useInventoryWindow,
} from "@/features/game-shell";
import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";
import { tokens } from "@/shared/ui/tokens";
import { GameWindow } from "@/shared/ui/window";
import { InventorySongs } from "./InventorySongs";

/** Pure window surface; the world host supplies the current queue's studio. */
export function InventoryWindow({
  studioId = null,
}: {
  studioId?: string | null;
}) {
  const { t } = useTranslation();
  const inventory = useInventoryWindow();
  const { data: viewer } = useViewer();
  const client = useQueryClient();
  const [saved, setSaved] = useState(false);
  useEffect(() => {
    if (!features.uiV2 || !inventory.open) return;
    const previous = document.body.style.getPropertyValue(
      "--inventory-modal-layer",
    );
    document.body.style.setProperty(
      "--inventory-modal-layer",
      String(tokens.layer.window + 1),
    );
    return () => {
      if (previous)
        document.body.style.setProperty("--inventory-modal-layer", previous);
      else document.body.style.removeProperty("--inventory-modal-layer");
    };
  }, [inventory.open]);
  const tabs = [
    { id: "songs", label: t("inventory.songs") },
    { id: "avatar", label: t("inventory.avatar") },
  ];
  const changeTab = (tab: string) => {
    setSaved(false);
    inventory.openInventory(tab === "avatar" ? "avatar" : "songs");
  };
  if (!features.uiV2 || !inventory.open) return null;
  return (
    <GameWindow
      title={t("inventory.title")}
      tabs={tabs}
      activeTab={inventory.tab}
      onTabChange={changeTab}
      onClose={inventory.closeInventory}
    >
      <div className="inventory-window-marker">
        {inventory.tab === "songs" ? (
          <InventorySongs studioId={features.playback ? studioId : null} />
        ) : isOnboarded(viewer) ? (
          <>
            <AvatarEditor
              key={JSON.stringify(viewer.avatar)}
              initial={viewer.avatar}
              submitLabel={t("settings.avatar.submit")}
              onChange={() => setSaved(false)}
              onSaved={(next) => {
                setViewer(client, next);
                setSaved(true);
              }}
            />
            <p role="status" className="text-sm text-live">
              {saved ? t("settings.avatar.saved") : null}
            </p>
          </>
        ) : null}
      </div>
    </GameWindow>
  );
}

/** Mount once alongside the world's other dialog hosts; no shell layout changes. */
export function InventoryWindowHost() {
  useInventoryShortcut();
  const location = useLocation();
  const studioId = useWorldState((state) => state.studio?.studioId ?? null);
  useEffect(() => {
    if (features.uiV2 && location.hash === "#my-uploads")
      openInventory("songs");
  }, [location.hash, location.key]);
  return <InventoryWindow studioId={studioId} />;
}

/** Legacy /settings#my-uploads remains reachable before the settings-route migration lands. */
export function InventorySettingsAnchor() {
  const location = useLocation();
  useEffect(() => {
    if (features.uiV2 && location.hash === "#my-uploads")
      openInventory("songs");
  }, [location.hash, location.key]);
  return features.uiV2 ? <InventoryWindow /> : null;
}
