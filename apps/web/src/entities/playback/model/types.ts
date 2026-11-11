import {
  type PlaybackItem as WirePlaybackItem,
  type PlaybackState as WirePlaybackState,
  PlaybackSource as WirePlaybackSource,
} from "@loft/protocol";

/**
 * Playback state as the app uses it (numbers for times, `bigint` version, string unions), converted from the
 * generated `loft.v1.PlaybackState` (P1, `playback.proto`).
 */
export type PlaybackSource = "UPLOAD" | "SOUNDCLOUD";

export type PlaybackItem = {
  itemId: string;
  source: PlaybackSource;
  /** SoundCloud numeric track id or upload id. */
  sourceRef: string;
  sourceUrl?: string | null;
  title: string;
  durationMs: number;
  /** Public artwork for link sources; `null` otherwise. */
  thumbnailUrl: string | null;
  addedBy: { userId: string; name: string };
  perform: boolean;
  hasCover: boolean;
};

export type NowPlaying = { item: PlaybackItem; startedAtServerMs: number; delayMs: number; fromPlaylist?: boolean };

/** `studio:<studioId>` or `hall` (plan "모델 결정"). */
export type ChannelId = string;

export type PlaybackState = {
  /** `""` = the EMPTY state (Ruling R19): nothing plays here. */
  channelId: ChannelId;
  /** Strictly increasing per channel, also across server restarts; older or equal versions are dropped. */
  version: bigint;
  nowPlaying: NowPlaying | null;
  upcoming: PlaybackItem[];
  /** M17 compatibility until P1 generated protocol is merged. */
  playlistNext?: PlaybackItem[];
  playlistSize?: number;
  playlistIndex?: number;
  /** The channel's D setting, applied from the next song. */
  listenerDelayMs: number;
  /** Empty or absent on older servers means ANYONE. */
  queuePolicy?: "ANYONE" | "OWNER_AND_REGULARS";
};

const sourceOf = (value: WirePlaybackSource): PlaybackSource | null =>
  value === WirePlaybackSource.UPLOAD ? "UPLOAD" : value === WirePlaybackSource.SOUNDCLOUD ? "SOUNDCLOUD" : null;

/** `null` for an item this client cannot play (unknown source from a newer server). */
export function toPlaybackItem(wire: WirePlaybackItem): PlaybackItem | null {
  const source = sourceOf(wire.source);
  if (source === null) return null;
  return {
    itemId: wire.itemId,
    source,
    sourceRef: wire.sourceRef,
    sourceUrl: wire.sourceUrl || null,
    title: wire.title,
    durationMs: wire.durationMs,
    thumbnailUrl: wire.thumbnailUrl === "" ? null : wire.thumbnailUrl,
    addedBy: { userId: wire.addedByUserId, name: wire.addedByName },
    perform: wire.perform,
    hasCover: wire.hasCover,
  };
}

export function toPlaybackState(wire: WirePlaybackState): PlaybackState {
  const playlist = wire as WirePlaybackState & { playlistNext?: WirePlaybackItem[]; playlistSize?: number; playlistIndex?: number };
  const item = wire.nowPlaying?.item ? toPlaybackItem(wire.nowPlaying.item) : null;
  return {
    channelId: wire.channelId,
    version: wire.version,
    nowPlaying:
      wire.nowPlaying && item
        ? { item, startedAtServerMs: Number(wire.nowPlaying.startedAtServerMs), delayMs: wire.nowPlaying.delayMs, fromPlaylist: (wire.nowPlaying as typeof wire.nowPlaying & { fromPlaylist?: boolean }).fromPlaylist ?? false }
        : null,
    upcoming: wire.upcoming.map(toPlaybackItem).filter((i): i is PlaybackItem => i !== null),
    playlistNext: (playlist.playlistNext ?? []).map(toPlaybackItem).filter((i): i is PlaybackItem => i !== null),
    playlistSize: playlist.playlistSize ?? 0,
    playlistIndex: playlist.playlistIndex ?? 0,
    listenerDelayMs: wire.listenerDelayMs,
    queuePolicy: wire.queuePolicy === "OWNER_AND_REGULARS" ? "OWNER_AND_REGULARS" : "ANYONE",
  };
}

/** `GET …/media` (P5): a short-lived read URL for an upload item, never part of a broadcast (ruling R9). */
export type PlaybackMedia = {
  audioUrl: string;
  encoderDelaySamples: number | null;
  encoderPaddingSamples: number | null;
  coverUrl: string | null;
  /** Epoch ms. */
  expiresAt: number;
};
