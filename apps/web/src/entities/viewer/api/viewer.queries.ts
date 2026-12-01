import { type QueryClient, queryOptions, useQuery } from "@tanstack/react-query";

import { http, isApiError } from "@/shared/api/http";

import type { Viewer } from "../model/viewer";

export const viewerQueryKey = ["viewer"] as const;

/** `GET /api/me`; a 401 is not an error here but the answer "logged out" (`null`). */
export async function fetchViewer(signal?: AbortSignal): Promise<Viewer | null> {
  try {
    let temporary = false;
    const viewer = await http.get<Viewer>("/api/me", { signal, onResponse: (response) => { temporary = response.headers.get("X-Loft-Token-Kind") === "TEMP"; } });
    if (temporary && viewer.onboarding === "COMPLETE" && viewer.avatar) {
      return await http.put<Viewer>("/api/me/avatar", viewer.avatar, { signal });
    }
    return viewer;
  } catch (error) {
    if (isApiError(error, 401)) return null;
    throw error;
  }
}

export const viewerQueryOptions = () =>
  queryOptions({
    queryKey: viewerQueryKey,
    queryFn: ({ signal }) => fetchViewer(signal),
    staleTime: 60_000,
  });

/** The session's user: `data` is `Viewer`, `null` when logged out, `undefined` while loading. */
export function useViewer() {
  return useQuery(viewerQueryOptions());
}

/** Writes the viewer cache, e.g. the `Viewer` a nickname `PUT` returned, or `null` after logout/delete. */
export function setViewer(queryClient: QueryClient, viewer: Viewer | null): void {
  queryClient.setQueryData(viewerQueryKey, viewer);
}

/**
 * After logout or account deletion: drop every cached query (they belonged to that user) and
 * record "logged out", so the guards send the browser to `/login` without another request.
 */
export function clearViewerSession(queryClient: QueryClient): void {
  // Keep the observed viewer query alive so mounted guards receive the logout.
  void queryClient.cancelQueries();
  setViewer(queryClient, null);
  queryClient.removeQueries({ predicate: query => query.queryKey[0] !== viewerQueryKey[0] });
  queryClient.getMutationCache().clear();
}
