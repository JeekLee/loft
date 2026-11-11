import type { NowPlaying, PlaybackState } from "./types";
/** The hall deliberately keeps its existing presentation. */
export function playlistPanelState(state: PlaybackState | null): "A" | "B" | "C" | null {
  if (!state?.channelId.startsWith("studio:") || !state.nowPlaying) return null;
  if (state.nowPlaying.fromPlaylist) return state.upcoming.length ? "B" : "A";
  return !state.upcoming.length && (state.playlistSize ?? 0) > 0 ? "C" : null;
}


/** Use only metadata belonging to the audible/visible occurrence, never the incoming song's index. */
export function presentedPlaylistState(store: { state: PlaybackState | null; presentedNowPlaying: NowPlaying | null; presentedPlaylistState?: PlaybackState | null }): PlaybackState | null {
  const song = store.presentedNowPlaying;
  if (!song) return null;
  const matches = (state: PlaybackState | null | undefined) => state?.nowPlaying?.item.itemId === song.item.itemId && state.nowPlaying.startedAtServerMs === song.startedAtServerMs;
  if (matches(store.state)) return store.state;
  return matches(store.presentedPlaylistState) ? store.presentedPlaylistState! : null;
}
