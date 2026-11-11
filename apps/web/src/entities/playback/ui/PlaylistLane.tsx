import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";
import { playlistPanelState, presentedPlaylistState } from "../model/playlist-panel";
import { usePlaybackState } from "./playback-context";
/** Shared by the studio panel and phone mini player; hall never acquires a lane chip. */
export function PlaylistLane({ compact = false }: { compact?: boolean }) {
  const { t } = useTranslation();
  const state = usePlaybackState(presentedPlaylistState);
  const mode = features.studioPlaylist ? playlistPanelState(state) : null;
  if (!mode || !state) return null;
  const title = mode === "B" ? state.upcoming[0]?.title : mode === "C" ? state.playlistNext?.[0]?.title : undefined;
  return <span className={`flex items-center gap-2 text-xs ${compact ? "min-w-0" : "flex-wrap"}`} data-playlist-lane>
    <span className={mode === "C" ? "shrink-0 rounded bg-primary px-2 py-1 text-primary-on" : "shrink-0 rounded bg-warm px-2 py-1 text-bg"}>{t(mode === "C" ? "studioPlaylist.queue" : "studioPlaylist.title")}</span>
    {mode !== "C" ? <span className="shrink-0 text-text-muted">{t("studioPlaylist.index", { index: state.playlistIndex ?? 0, size: state.playlistSize ?? 0 })}</span> : null}
    {title ? <span className="truncate text-text-muted" title={title}>{t(mode === "B" ? "studioPlaylist.nextQueue" : "studioPlaylist.nextPlaylist", { title })}</span> : null}
  </span>;
}
