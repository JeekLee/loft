import { queryOptions, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { libraryApi } from "@/shared/api/library";
export const libraryQueryKey = ["me", "library"] as const;
export const libraryQueryOptions = () => queryOptions({ queryKey: libraryQueryKey, queryFn: ({ signal }) => libraryApi.get(signal) });
export const useLibrary = () => useQuery(libraryQueryOptions());
/** All writes invalidate the shared snapshot, including folder cascades and membership timestamps. */
export function useLibraryMutations() {
  const client = useQueryClient();
  const refresh = () => client.invalidateQueries({ queryKey: libraryQueryKey });
  return {
    createFolder: useMutation({ mutationFn: libraryApi.createFolder, onSuccess: refresh }),
    renameFolder: useMutation({ mutationFn: ({ id, name }: { id: string; name: string }) => libraryApi.renameFolder(id, name), onSuccess: refresh }),
    moveFolder: useMutation({ mutationFn: ({ id, parentId }: { id: string; parentId: string | null }) => libraryApi.moveFolder(id, parentId), onSuccess: refresh }),
    deleteFolder: useMutation({ mutationFn: libraryApi.deleteFolder, onSuccess: refresh }),
    saveSoundCloud: useMutation({ mutationFn: libraryApi.saveSoundCloud, onSuccess: refresh }),
    addUpload: useMutation({ mutationFn: libraryApi.addUpload, onSuccess: refresh }),
    setFolders: useMutation({ mutationFn: ({ id, folderIds }: { id: string; folderIds: string[] }) => libraryApi.setFolders(id, folderIds), onSuccess: refresh }),
    removeFromFolder: useMutation({ mutationFn: ({ id, folderId }: { id: string; folderId: string }) => libraryApi.removeFromFolder(id, folderId), onSuccess: refresh }),
    deleteItem: useMutation({ mutationFn: libraryApi.deleteItem, onSuccess: refresh }),
    enqueue: useMutation({ mutationFn: ({ id, studioId, perform }: { id: string; studioId: string; perform?: boolean }) => libraryApi.enqueue(id, { studioId, perform }), onSettled: refresh }),
  };
}
