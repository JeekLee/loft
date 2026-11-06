import { StudioKind } from "@loft/protocol";
import { useQuery } from "@tanstack/react-query";

import { canModifyItem, type PlaybackItem, usePlaybackState } from "@/entities/playback";
import { useViewer } from "@/entities/viewer";
import { useWorldState } from "@/entities/world";
import { studioApi } from "@/shared/api/studio";
import { features } from "@/shared/config/features";
import { usePanelOpen } from "@/shared/ui/panel-disclosure";

/** Refresh regular status each time a queue/skip panel opens and whenever policy changes. */
export function useQueueRights() {
  const panelOpen = usePanelOpen();
  const serverPolicy = usePlaybackState((s) => s.state?.queuePolicy ?? "ANYONE");
  const policy = features.studioManagement ? serverPolicy : "ANYONE";
  const studio = useWorldState((s) => s.studio);
  const { data: viewer } = useViewer();
  const info = useQuery({
    queryKey: ["studio", studio?.studioId, "queue-rights", policy, viewer?.id],
    queryFn: ({ signal }) => studioApi.info(studio!.studioId, { signal }),
    enabled: features.studioManagement && panelOpen && studio !== null && (studio.kind === StudioKind.ALLOCATED || studio.kind === StudioKind.UNSPECIFIED && studio.ownerUserId !== ""),
    refetchOnMount: "always",
    retry: false,
  });
  const allowed = (item: PlaybackItem, action: "remove" | "move" | "skip") => studio !== null && canModifyItem(
    studio,
    { userId: viewer?.id ?? null, isAdmin: viewer?.role === "ADMIN", isRegular: info.data?.viewerIsRegular === true },
    item,
    action,
    policy,
  );
  return {
    remove: (item: PlaybackItem) => allowed(item, "remove"),
    move: (item: PlaybackItem) => allowed(item, "move"),
    skip: (item: PlaybackItem) => allowed(item, "skip"),
  };
}
