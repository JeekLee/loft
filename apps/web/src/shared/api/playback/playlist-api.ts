import { type components, http } from "../http";
import type { AddToQueueRequest, ResolvedSoundCloud } from "./queue-api";

/** M17 REST contract, shared by the add dialog and owner/admin surfaces. */
export type StudioPlaylist = { studioId: string; items: components["schemas"]["PlaybackItem"][]; max: number; nowPlayingItemId: string | null };
export type AddToPlaylistRequest = Exclude<AddToQueueRequest, { source: "UPLOAD" }> | { source: "UPLOAD"; uploadId: string };
export const playlistQueryKey = (studioId: string) => ["studio", studioId, "playlist"] as const;
const path = (studioId: string) => `/api/studios/${encodeURIComponent(studioId)}/playlist`;
export const playlistApi = {
  get: (studioId: string, signal?: AbortSignal) => http.get<StudioPlaylist>(path(studioId), { signal }),
  add: (studioId: string, body: AddToPlaylistRequest) => http.post<components["schemas"]["PlaybackItem"]>(path(studioId), body),
  resolveSoundCloud: (studioId: string, url: string, signal?: AbortSignal) => http.get<ResolvedSoundCloud>(`${path(studioId)}/soundcloud/resolve?${new URLSearchParams({ url })}`, { signal }),
  remove: (studioId: string, itemId: string) => http.delete(`${path(studioId)}/${encodeURIComponent(itemId)}`),
  move: (studioId: string, itemId: string, index: number) => http.put<void>(`${path(studioId)}/${encodeURIComponent(itemId)}/position`, { index }),
};
/** P1 REST contract; replace with generated schema after the coordinated rebase. */
export type StudioPlaylistSummary = { studioId: string; name: string; count: number };
export const studioPlaylistSummaryApi = (signal?: AbortSignal) => http.get<StudioPlaylistSummary[]>("/api/admin/studio-playlists", { signal });
