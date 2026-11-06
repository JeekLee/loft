import { type components, http } from "../http";
import type { AddToQueueRequest, QueueItemDto, ResolvedSoundCloud } from "./queue-api";

/**
 * `PlaybackDto` of the P5 contract: a channel's state over REST (the admin page, settings; the world screen reads the
 * `PlaybackState` push instead). Hand-written until P5's OpenAPI entries land in `schema.d.ts`.
 */
export type PlaybackDto = {
  channelId: string;
  version: number;
  nowPlaying: { item: QueueItemDto; startedAtServerMs: number; delayMs: number } | null;
  upcoming: QueueItemDto[];
  /** The channel's D setting (applies from the next song). */
  listenerDelayMs: number;
  queuePolicy?: components["schemas"]["QueuePolicyRequest"]["policy"];
};

const studioPath = (studioId: string) => `/api/studios/${encodeURIComponent(studioId)}`;
const hallPath = "/api/admin/hall-playlist";

type Signal = { signal?: AbortSignal };

/**
 * M5 channel REST (P5) beyond the queue: a studio's state and its D (owner of an allocated studio, ruling R29; admins for
 * public ones), and the admin's 1층 hall playlist (SoundCloud links or admin uploads, PLY-003/013/014/015). Errors: PLY-005…013, 429 `COM-429`.
 */
export const studioPlaybackApi = {
  /** `GET /api/studios/{id}/playback`: people inside, the owner (R29), admins (public studios). */
  state: (studioId: string, { signal }: Signal = {}) => http.get<PlaybackDto>(`${studioPath(studioId)}/playback`, { signal }),
  /** Allocated studio owner only; broadcasts a new PlaybackState after commit. */
  setQueuePolicy: (studioId: string, policy: components["schemas"]["QueuePolicyRequest"]["policy"]) =>
    http.put<void>(`${studioPath(studioId)}/playback/queue-policy`, { policy }),
  /** `PUT …/playback/delay {delayMs}` → 204; 400–1500 in 50 ms steps (PLY-009), from the next song. */
  setDelay: (studioId: string, delayMs: number) => http.put<void>(`${studioPath(studioId)}/playback/delay`, { delayMs }),
};

export const hallPlaylistApi = {
  resolveSoundCloud: (input: string, signal?: AbortSignal) =>
    http.get<ResolvedSoundCloud>(`${hallPath}/soundcloud/resolve?${new URLSearchParams({ input })}`, { signal }),
  state: ({ signal }: Signal = {}) => http.get<PlaybackDto>(hallPath, { signal }),
  /** `POST {uploadId}` → 201: one of my (the admin's) uploads. */
  add: (uploadId: string) => http.post<QueueItemDto>(hallPath, { uploadId }),
  addSoundCloud: (body: AddToQueueRequest) => http.post<QueueItemDto>(hallPath, body),
  remove: (itemId: string) => http.delete(`${hallPath}/${encodeURIComponent(itemId)}`),
  move: (itemId: string, index: number) => http.put<void>(`${hallPath}/${encodeURIComponent(itemId)}/position`, { index }),
  setDelay: (delayMs: number) => http.put<void>(`${hallPath}/delay`, { delayMs }),
};
