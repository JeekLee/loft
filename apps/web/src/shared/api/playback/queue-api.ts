import { http } from "../http";

/**
 * `ItemDto` of the P5 playback HTTP contract (plan P5). Hand-written until P5's OpenAPI entries land in `schema.d.ts`.
 * The queue the panel shows comes from the `PlaybackState` push (`entities/playback`); this is only what a POST returns.
 */
export type QueueItemDto = {
  id: string;
  source: "YOUTUBE" | "UPLOAD" | "SOUNDCLOUD";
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

/**
 * `POST /api/studios/{studioId}/queue`: a YouTube link (with the length the adder's browser measured, when it did:
 * a server without a Data API key needs it, ruling R10) or one of my uploads (`perform` only behind
 * `VITE_FEATURE_PERFORM`, ruling R12).
 */
export type AddToQueueRequest =
  | { source: "SOUNDCLOUD"; url: string; durationMs: number }
  | { source: "YOUTUBE"; url: string; durationMs?: number }
  | { source: "UPLOAD"; uploadId: string; perform?: boolean };

const studioPath = (studioId: string) => `/api/studios/${encodeURIComponent(studioId)}`;

/**
 * M5 studio queue REST (P5). Changes come back to everyone as a `PlaybackState` push, so nothing here is cached.
 * Errors: the plan's PLY-001…007/011 and 429 `COM-429` (add 10/min, change 30/min).
 */
export const queueApi = {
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
