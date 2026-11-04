import { infiniteQueryOptions, type QueryClient, queryOptions } from "@tanstack/react-query";

import { adminStudioApi } from "@/shared/api/studio";

export const adminQueryKeys = {
  applications: ["admin", "studio-applications"] as const,
  studios: ["admin", "studios"] as const,
  reports: ["admin", "reports"] as const,
};

export const applicationsQuery = () =>
  queryOptions({ queryKey: adminQueryKeys.applications, queryFn: ({ signal }) => adminStudioApi.applications({ signal }) });

export const studiosQuery = () =>
  queryOptions({ queryKey: adminQueryKeys.studios, queryFn: ({ signal }) => adminStudioApi.studios({ signal }) });

/** M3 reports, a page at a time; the first page is `null` while the endpoint does not exist (404). */
export const reportsQuery = () =>
  infiniteQueryOptions({
    queryKey: adminQueryKeys.reports,
    queryFn: ({ pageParam, signal }) => adminStudioApi.reports({ cursor: pageParam, signal }),
    initialPageParam: null as string | null,
    getNextPageParam: (last) => last?.nextCursor ?? undefined,
  });

/** Applications and studios change together (an approval allocates a studio). */
export function refreshAdminLists(queryClient: QueryClient): void {
  void queryClient.invalidateQueries({ queryKey: adminQueryKeys.applications });
  void queryClient.invalidateQueries({ queryKey: adminQueryKeys.studios });
}
