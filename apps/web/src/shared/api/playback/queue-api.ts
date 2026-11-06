import { type components, http } from "../http";

/**
 * `ItemDto` of the P5 playback HTTP contract (plan P5). Hand-written until P5's OpenAPI entries land in `schema.d.ts`.
 * The queue the panel shows comes from the `PlaybackState` push (`entities/playback`); this is only what a POST returns.
 */
export type QueueItemDto = {
  id: string;
  source: "UPLOAD" | "SOUNDCLOUD";
  sourceRef: string;
  sourceUrl?: string | null;
  title: string;
  durationMs: number;
  thumbnailUrl: string | null;
  addedBy: { userId: string; name: string };
  perform: boolean;
  lyricsKind: "NONE" | "TEXT" | "LRC";
  hasCover: boolean;
};

/** SoundCloud links require a widget-measured duration; uploads reference the caller's library. */
export type AddToQueueRequest =
  | { source: "SOUNDCLOUD"; url: string; durationMs: number }
  | { source: "UPLOAD"; uploadId: string; perform?: boolean };

export type ResolvedSoundCloud = components["schemas"]["SoundCloudResolveResponse"];

const studioPath = (studioId: string) => `/api/studios/${encodeURIComponent(studioId)}`;

/**
 * M5 studio queue REST (P5). Changes come back to everyone as a `PlaybackState` push, so nothing here is cached.
 * Errors: PLY-003…007/014/015 and 429 `COM-429` (add 10/min, change 30/min).
 */
export const queueApi = {
  resolveSoundCloud: (studioId: string, input: string, signal?: AbortSignal) =>
    http.get<ResolvedSoundCloud>(`${studioPath(studioId)}/queue/soundcloud/resolve?${new URLSearchParams({ input })}`, { signal }),
  add: (studioId: string, body: AddToQueueRequest) => http.post<QueueItemDto>(`${studioPath(studioId)}/queue`, body),
  /** `DELETE …/queue/{itemId}` → 204 (the current song = a skip). */
  remove: (studioId: string, itemId: string) =>
    http.delete(`${studioPath(studioId)}/queue/${encodeURIComponent(itemId)}`),
  /** `PUT …/queue/{itemId}/position {index}` → 204; `index` among the upcoming items. */
  move: (studioId: string, itemId: string, index: number) =>
    http.put<void>(`${studioPath(studioId)}/queue/${encodeURIComponent(itemId)}/position`, { index }),
  /** `POST …/playback/skip {itemId}` → 204; PLY-007 when that song is no longer the current one. */
  skip: (studioId: string, itemId: string) => http.post(`${studioPath(studioId)}/playback/skip`, { itemId }),
};
