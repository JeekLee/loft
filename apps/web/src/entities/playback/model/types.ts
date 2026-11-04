/**
 * Playback state as the app uses it (numbers for times, `bigint` version), converted from the wire message.
 *
 * Until P1 (`packages/protocol/proto/loft/v1/playback.proto`) is on main, `Wire*` below is a hand-written mirror of
 * the plan's P1 messages in protobuf-es's generated shape (int64 → bigint, enums → numbers). When P1 lands, the
 * `Wire*` types are replaced by the generated `PlaybackState`/`PlaybackItem`/`NowPlaying` and the enums by
 * `PlaybackSource`/`LyricsKind` from `@loft/protocol` (field names are identical).
 */

/** `enum PlaybackSource` (P1). */
export const WirePlaybackSource = { UNSPECIFIED: 0, YOUTUBE: 1, UPLOAD: 2 } as const;
/** `enum LyricsKind` (P1). */
export const WireLyricsKind = { UNSPECIFIED: 0, NONE: 1, TEXT: 2, LRC: 3 } as const;

/** `message PlaybackItem` (P1). */
export type WirePlaybackItem = {
  itemId: string;
  source: number;
  sourceRef: string;
  title: string;
  durationMs: number;
  thumbnailUrl: string;
  addedByUserId: string;
  addedByName: string;
  perform: boolean;
  lyrics: number;
  hasCover: boolean;
};

/** `message NowPlaying` (P1). */
export type WireNowPlaying = { item?: WirePlaybackItem; startedAtServerMs: bigint; delayMs: number };

/** `message PlaybackState` (P1, `ServerMessage.playback_state = 90`, direct, seq 0). */
export type WirePlaybackState = {
  channelId: string;
  version: bigint;
  nowPlaying?: WireNowPlaying;
  upcoming: WirePlaybackItem[];
  listenerDelayMs: number;
};

export type PlaybackSource = "YOUTUBE" | "UPLOAD";
export type LyricsKind = "NONE" | "TEXT" | "LRC";

export type PlaybackItem = {
  itemId: string;
  source: PlaybackSource;
  /** YouTube video id or upload id. */
  sourceRef: string;
  title: string;
  durationMs: number;
  /** YouTube only; `null` otherwise. */
  thumbnailUrl: string | null;
  addedBy: { userId: string; name: string };
  perform: boolean;
  lyrics: LyricsKind;
  hasCover: boolean;
};

export type NowPlaying = { item: PlaybackItem; startedAtServerMs: number; delayMs: number };

/** `studio:<studioId>` or `hall` (plan "모델 결정"). */
export type ChannelId = string;

export type PlaybackState = {
  channelId: ChannelId;
  /** Strictly increasing per channel, also across server restarts; older or equal versions are dropped. */
  version: bigint;
  nowPlaying: NowPlaying | null;
  upcoming: PlaybackItem[];
  /** The channel's D setting, applied from the next song. */
  listenerDelayMs: number;
};

const sourceOf = (value: number): PlaybackSource | null =>
  value === WirePlaybackSource.YOUTUBE ? "YOUTUBE" : value === WirePlaybackSource.UPLOAD ? "UPLOAD" : null;

const lyricsOf = (value: number): LyricsKind =>
  value === WireLyricsKind.LRC ? "LRC" : value === WireLyricsKind.TEXT ? "TEXT" : "NONE";

/** `null` for an item this client cannot play (unknown source from a newer server). */
export function toPlaybackItem(wire: WirePlaybackItem): PlaybackItem | null {
  const source = sourceOf(wire.source);
  if (source === null) return null;
  return {
    itemId: wire.itemId,
    source,
    sourceRef: wire.sourceRef,
    title: wire.title,
    durationMs: wire.durationMs,
    thumbnailUrl: wire.thumbnailUrl === "" ? null : wire.thumbnailUrl,
    addedBy: { userId: wire.addedByUserId, name: wire.addedByName },
    perform: wire.perform,
    lyrics: lyricsOf(wire.lyrics),
    hasCover: wire.hasCover,
  };
}

export function toPlaybackState(wire: WirePlaybackState): PlaybackState {
  const item = wire.nowPlaying?.item ? toPlaybackItem(wire.nowPlaying.item) : null;
  return {
    channelId: wire.channelId,
    version: wire.version,
    nowPlaying:
      wire.nowPlaying && item
        ? { item, startedAtServerMs: Number(wire.nowPlaying.startedAtServerMs), delayMs: wire.nowPlaying.delayMs }
        : null,
    upcoming: wire.upcoming.map(toPlaybackItem).filter((i): i is PlaybackItem => i !== null),
    listenerDelayMs: wire.listenerDelayMs,
  };
}

/** `GET …/media` (P5): a short-lived read URL for an upload item, never part of a broadcast (ruling R9). */
export type PlaybackMedia = {
  audioUrl: string;
  coverUrl: string | null;
  lyrics: string | null;
  lyricsKind: LyricsKind;
  /** Epoch ms. */
  expiresAt: number;
};
