import { queryOptions, useQuery } from "@tanstack/react-query";

import { http } from "@/shared/api/http";

import type { MyUploads } from "../model/types";

export const myUploadsQueryKey = ["me", "uploads"] as const;

export const fetchMyUploads = ({ signal }: { signal?: AbortSignal } = {}) => http.get<MyUploads>("/api/me/uploads", { signal });

/** My mp3 library (P2). The add dialog's "내 업로드" tab (P8) and settings "내 업로드" (P9) share this query. */
export const myUploadsQueryOptions = () =>
  queryOptions({ queryKey: myUploadsQueryKey, queryFn: ({ signal }) => fetchMyUploads({ signal }) });

export const useMyUploads = () => useQuery(myUploadsQueryOptions());
