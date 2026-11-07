import type { LibraryFolder, LibraryItem } from "@/shared/api/library";
export type FolderNode = LibraryFolder & { children: FolderNode[] };
const byName = (a: LibraryFolder, b: LibraryFolder) => a.name.localeCompare(b.name, "ko") || a.id.localeCompare(b.id);
export function buildFolderTree(folders: readonly LibraryFolder[], parentId: string | null = null): FolderNode[] {
  return folders.filter(f => f.parentId === parentId).sort(byName).map(f => ({ ...f, children: buildFolderTree(folders, f.id) }));
}
export function folderPath(folders: readonly LibraryFolder[], id: string | null): LibraryFolder[] {
  const path: LibraryFolder[] = [], seen = new Set<string>();
  while (id && !seen.has(id)) {
    seen.add(id);
    const f = folders.find(f => f.id === id);
    if (!f) break;
    path.unshift(f); id = f.parentId;
  }
  return path;
}
export const folderDepth = (folders: readonly LibraryFolder[], id: string) => folderPath(folders, id).length;
export function descendantIds(folders: readonly LibraryFolder[], id: string): Set<string> {
  const result = new Set([id]);
  for (let changed = true; changed;) {
    changed = false;
    for (const f of folders) if (f.parentId && result.has(f.parentId) && !result.has(f.id)) { result.add(f.id); changed = true; }
  }
  return result;
}
export function moveTargets(folders: readonly LibraryFolder[], id: string, maxDepth = 10) {
  const excluded = descendantIds(folders, id);
  const ownDepth = folderDepth(folders, id);
  const subtreeHeight = Math.max(...folders.filter(f => excluded.has(f.id)).map(f => folderDepth(folders, f.id) - ownDepth), 0);
  return folders.filter(f => !excluded.has(f.id) && folderDepth(folders, f.id) + 1 + subtreeHeight <= maxDepth).sort(byName);
}
/** Counts are direct memberships, matching the songs shown when opening that folder. */
export const folderCount = (items: readonly LibraryItem[], id: string | null) => id === null ? items.length : items.filter(i => i.folderIds.includes(id)).length;
export function selectLibraryItems(items: readonly LibraryItem[], folderId: string | null, search = "") {
  const query = search.trim().toLocaleLowerCase("ko");
  const time = (i: LibraryItem) => folderId ? i.folderAddedAt[folderId] ?? i.addedAt : i.addedAt;
  return items.filter(i => (!folderId || i.folderIds.includes(folderId)) && (!query || `${i.title} ${i.artist ?? ""}`.toLocaleLowerCase("ko").includes(query)))
    .sort((a, b) => time(b).localeCompare(time(a)) || a.id.localeCompare(b.id));
}
