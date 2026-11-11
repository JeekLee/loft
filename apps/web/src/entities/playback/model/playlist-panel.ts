import type { PlaybackState } from "./types";
/** The hall deliberately keeps its existing presentation. */
export function playlistPanelState(state: PlaybackState | null): "A" | "B" | "C" | null {
  if (!state?.channelId.startsWith("studio:") || !state.nowPlaying) return null;
  if (state.nowPlaying.fromPlaylist) return state.upcoming.length ? "B" : "A";
  return !state.upcoming.length && (state.playlistSize ?? 0) > 0 ? "C" : null;
}
