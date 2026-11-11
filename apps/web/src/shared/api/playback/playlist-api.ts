import { type components, http } from "../http";

/** M17 REST contract, shared by the add dialog and owner/admin surfaces. */
export type StudioPlaylist = components["schemas"]["StudioPlaylist"];
type PlaylistAdd = Omit<components["schemas"]["QueueAddRequest"], "perform">;
/** Refine the generated request by source so callers must supply the corresponding fields. */
export type AddToPlaylistRequest = PlaylistAdd & (
  | ({ source: "SOUNDCLOUD" } & Required<Pick<PlaylistAdd, "url" | "durationMs">>)
  | ({ source: "UPLOAD" } & Required<Pick<PlaylistAdd, "uploadId">>)
);
export const playlistQueryKey = (studioId: string) => ["studio", studioId, "playlist"] as const;
const path = (studioId: string) => `/api/studios/${encodeURIComponent(studioId)}/playlist`;
export const playlistApi = {
  get: (studioId: string, signal?: AbortSignal) => http.get<StudioPlaylist>(path(studioId), { signal }),
  add: (studioId: string, body: AddToPlaylistRequest) => http.post<components["schemas"]["PlaybackItem"]>(path(studioId), body),
  resolveSoundCloud: (studioId: string, url: string, signal?: AbortSignal) => http.get<components["schemas"]["SoundCloudResolveResponse"]>(`${path(studioId)}/soundcloud/resolve?${new URLSearchParams({ url })}`, { signal }),
  remove: (studioId: string, itemId: string) => http.delete(`${path(studioId)}/${encodeURIComponent(itemId)}`),
  move: (studioId: string, itemId: string, index: number) => http.put<void>(`${path(studioId)}/${encodeURIComponent(itemId)}/position`, { index } satisfies components["schemas"]["PositionRequest"]),
};
/** Generated P1 admin summary response. */
export type StudioPlaylistSummary = components["schemas"]["StudioPlaylistSummary"];
export const studioPlaylistSummaryApi = (signal?: AbortSignal) => http.get<StudioPlaylistSummary[]>("/api/admin/studio-playlists", { signal });
