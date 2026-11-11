// M5 P7: the web playback engine. An entity, not a feature: P8's now-playing panel and queue (widgets) and P9's hall
// bar read it. The players themselves (SoundCloud IFrame, <audio>) are adapters in `features/playback-player`, wired by
// the composition root.
export {
  createCachedFetchMedia,
  fetchPlaybackMedia,
  type PlaybackMediaDto,
  playbackMediaQueryKey,
  playbackMediaQueryOptions,
  toPlaybackMedia,
} from "./api/playback-media";
export { channelOf, HALL_CHANNEL, studioChannel } from "./model/channel";
export {
  createPlaybackSession,
  ENDED_REQUEST_AFTER_MS,
  MEDIA_REFRESH_BEFORE_MS,
  type PlaybackDebugView,
  type PlaybackSession,
  type PlaybackSessionOptions,
  type PlaybackStoreState,
  type PlaybackUnlock,
  type PlayerStatus,
} from "./model/playback-session";
export type { AudioTrackPlayer, PreciseAudioTrackPlayer, FetchMedia, PlayerEvent, TrackPlayer, VideoPlayer } from "./model/ports";
export { playbackErrorKey, type PlaybackErrorKey } from "./model/messages";
export { DEFAULT_HALL_VOLUME, DEFAULT_STUDIO_VOLUME, type KeyValueStorage } from "./model/preferences";
export { canModifyItem, type QueueStudio, type QueueViewer } from "./model/rights";
export {
  type ChannelId,
  type NowPlaying,
  type PlaybackItem,
  type PlaybackMedia,
  type PlaybackSource,
  type PlaybackState,
  toPlaybackItem,
  toPlaybackState,
} from "./model/types";
export { PerformBadge } from "./ui/PerformBadge";
export { PlaybackProvider, usePlayback, usePlaybackState } from "./ui/playback-context";
export { playlistPanelState, presentedPlaylistState } from "./model/playlist-panel";
export { useStudioPlaylist } from "./api/studio-playlist";
export { StudioPlaylistRows } from "./ui/StudioPlaylistRows";
export { PlaylistLane } from "./ui/PlaylistLane";
