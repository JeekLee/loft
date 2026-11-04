import { queryOptions, useQuery } from "@tanstack/react-query";

import { http } from "@/shared/api/http";

import { loadAvatarManifest } from "../model/compose";

/** The art manifest, fetched once per app (same promise the map engine uses). */
export const avatarManifestQueryOptions = () =>
  queryOptions({
    queryKey: ["avatar-manifest"] as const,
    queryFn: () => loadAvatarManifest((url) => http.get<unknown>(url)),
    staleTime: Number.POSITIVE_INFINITY,
  });

/** `data` is the parsed manifest, `undefined` while loading. */
export function useAvatarManifest() {
  return useQuery(avatarManifestQueryOptions());
}
