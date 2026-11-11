import { type components, http } from "./http";

/** B1 generated REST schemas; public aliases stay stable for library consumers. */
export type LibraryFolder = components["schemas"]["LibraryFolder"];
export type LibraryItem = Pick<components["schemas"]["LibraryItem"],
  "id" | "source" | "uploadId" | "trackId" | "url" | "title" | "artist" | "durationMs" |
  "artworkUrl" | "hasCover" | "playable" | "folderIds" | "folderAddedAt" | "addedAt">;
export type Library = Omit<components["schemas"]["Library"], "items"> & { items: LibraryItem[] };
export type LibraryResolvedSoundCloud = components["schemas"]["LibrarySoundCloudResolved"];
export type SaveLibrarySoundCloud = components["schemas"]["SoundCloudSave"];
export type LibraryPlaybackItem = Pick<components["schemas"]["LibraryPlaybackItem"],
  "id" | "source" | "sourceRef" | "sourceUrl" | "title" | "durationMs" | "thumbnailUrl" | "addedBy" | "perform" | "hasCover">;
/** M17 REST contract; switch to generated P2 aliases when its schema lands. */
export type EnqueueBatchRequest = { studioId: string; target: "QUEUE" | "PLAYLIST"; itemIds: string[] };
export type BatchSkipReason = "DUPLICATE" | "QUEUE_FULL" | "UNPLAYABLE" | "NOT_FOUND" | "UNAVAILABLE" | "FAILED";
export type EnqueueBatchResult = { added: { itemId: string; queued: components["schemas"]["PlaybackItem"] }[]; skipped: { itemId: string; reason: BatchSkipReason; code: string }[] };
const folder = (id: string) => `/api/library/folders/${encodeURIComponent(id)}`;
const item = (id: string) => `/api/library/items/${encodeURIComponent(id)}`;
export const libraryApi = {
  enqueueBatch: (body: EnqueueBatchRequest) => http.post<EnqueueBatchResult>("/api/library/items/enqueue-batch", body),
  get: (signal?: AbortSignal) => http.get<Library>("/api/library", { signal }),
  createFolder: (body: { name: string; parentId: string | null }) => http.post<LibraryFolder>("/api/library/folders", body),
  renameFolder: (id: string, name: string) => http.patch<LibraryFolder>(folder(id), { name }),
  moveFolder: (id: string, parentId: string | null) => http.post<LibraryFolder>(`${folder(id)}/move`, { parentId }),
  deleteFolder: (id: string) => http.delete(`${folder(id)}`),
  resolveSoundCloud: (input: string, signal?: AbortSignal) => http.post<LibraryResolvedSoundCloud>("/api/library/soundcloud/resolve", { input }, { signal }),
  saveSoundCloud: (body: SaveLibrarySoundCloud) => http.post<LibraryItem>("/api/library/items/soundcloud", body),
  addUpload: (body: { uploadId: string; folderIds: string[] }) => http.post<LibraryItem>("/api/library/items/upload", body),
  setFolders: (id: string, folderIds: string[]) => http.put<LibraryItem>(`${item(id)}/folders`, { folderIds }),
  removeFromFolder: (id: string, folderId: string) => http.delete(`${item(id)}/folders/${encodeURIComponent(folderId)}`),
  deleteItem: (id: string) => http.delete(item(id)),
  enqueue: (id: string, body: { studioId: string; perform?: boolean }) => http.post<LibraryPlaybackItem>(`${item(id)}/enqueue`, body),
};
