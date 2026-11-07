import { http } from "./http";
import type { QueueItemDto } from "./playback";

/** M14 REST contract; generated schema will replace these aliases after B1 lands. */
export type LibraryFolder = { id: string; parentId: string | null; name: string; createdAt: string };
export type LibraryItem = {
  id: string; source: "UPLOAD" | "SOUNDCLOUD"; uploadId: string | null; trackId: string | null;
  url: string | null; title: string; artist: string | null; durationMs: number; artworkUrl: string | null;
  hasCover: boolean; lyricsKind: "NONE" | "TEXT" | "LRC"; playable: boolean;
  folderIds: string[]; folderAddedAt: Record<string, string>; addedAt: string;
};
export type Library = { folders: LibraryFolder[]; items: LibraryItem[]; limits: { maxItems: number; maxFolders: number; maxDepth: number; folderNameMax: number } };
export type LibraryResolvedSoundCloud = { url: string; trackId: string; title: string; artist: string; artworkUrl: string | null };
export type SaveLibrarySoundCloud = { url: string; durationMs: number; folderIds: string[] };
const folder = (id: string) => `/api/library/folders/${encodeURIComponent(id)}`;
const item = (id: string) => `/api/library/items/${encodeURIComponent(id)}`;
export const libraryApi = {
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
  enqueue: (id: string, body: { studioId: string; perform?: boolean }) => http.post<QueueItemDto>(`${item(id)}/enqueue`, body),
};
