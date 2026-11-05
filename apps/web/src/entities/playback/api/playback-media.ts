import { type QueryClient, queryOptions } from "@tanstack/react-query";

import { http } from "@/shared/api/http";

import { MEDIA_REFRESH_BEFORE_MS } from "../model/playback-session";
import type { FetchMedia } from "../model/ports";
import type { LyricsKind, PlaybackMedia } from "../model/types";

/**
 * `GET /api/playback/items/{itemId}/media` (P5 contract): the upload item's short-lived read URL, for the channel's
 * audience and admins only (ruling R9). `expiresAt` is an ISO instant. Hand-written until P5's OpenAPI entry lands in
 * `schema.d.ts`.
 */
export type PlaybackMediaDto = {
  audioUrl: string;
  encoderDelaySamples: number | null;
  encoderPaddingSamples: number | null;
  coverUrl: string | null;
  lyrics: string | null;
  lyricsKind: LyricsKind;
  expiresAt: string;
};

export const toPlaybackMedia = (dto: PlaybackMediaDto): PlaybackMedia => ({
  audioUrl: dto.audioUrl,
  encoderDelaySamples: dto.encoderDelaySamples,
  encoderPaddingSamples: dto.encoderPaddingSamples,
  coverUrl: dto.coverUrl,
  lyrics: dto.lyrics,
  lyricsKind: dto.lyricsKind,
  expiresAt: Date.parse(dto.expiresAt),
});

export const fetchPlaybackMedia = async (itemId: string): Promise<PlaybackMedia> =>
  toPlaybackMedia(await http.get<PlaybackMediaDto>(`/api/playback/items/${encodeURIComponent(itemId)}/media`));

/** A media answer counts as stale this long before the engine's refresh time (on the same server clock). */
const STALE_MARGIN_MS = 1000;

export const playbackMediaQueryKey = (itemId: string) => ["playback", "media", itemId] as const;

/**
 * The one cache for an item's media (review M4): the engine's first load (audio URL) and the now-playing panel (cover,
 * lyrics) share it, so each listener asks the server once per item. `serverNow` is the server clock (client clock +
 * the socket's offset) because `expiresAt` is a server time; an answer stays fresh until shortly before the engine's
 * URL refresh (1 min before `expiresAt`).
 */
export const playbackMediaQueryOptions = (
  itemId: string,
  serverNow: () => number,
  fetchMedia: (itemId: string) => Promise<PlaybackMedia> = fetchPlaybackMedia,
) =>
  queryOptions({
    queryKey: playbackMediaQueryKey(itemId),
    queryFn: () => fetchMedia(itemId),
    staleTime: (query) => {
      const media = query.state.data;
      return media === undefined ? 0 : Math.max(0, media.expiresAt - MEDIA_REFRESH_BEFORE_MS - STALE_MARGIN_MS - serverNow());
    },
  });

/**
 * `FetchMedia` for `createPlaybackSession` through the query cache (see `playbackMediaQueryOptions`). A refresh
 * (`fresh: true`) always asks the server and puts the new answer in the cache, whatever the clocks say (P8 re-review
 * N1). `fetchMedia` is the network call (tests pass a fake).
 */
export const createCachedFetchMedia =
  (
    queryClient: QueryClient,
    serverNow: () => number,
    fetchMedia: (itemId: string) => Promise<PlaybackMedia> = fetchPlaybackMedia,
  ): FetchMedia =>
  (itemId, options) => {
    const query = playbackMediaQueryOptions(itemId, serverNow, fetchMedia);
    return queryClient.fetchQuery(options?.fresh ? { ...query, staleTime: 0 } : query);
  };
