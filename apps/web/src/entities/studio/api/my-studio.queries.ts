import { type QueryClient, queryOptions, useQuery } from "@tanstack/react-query";

import { type MyStudioState, studioApi } from "@/shared/api/studio";

export const myStudioQueryKey = ["studio", "me"] as const;

export const myStudioQueryOptions = () =>
  queryOptions({
    queryKey: myStudioQueryKey,
    queryFn: ({ signal }) => studioApi.me({ signal }),
  });

/** `GET /api/me/studio`: the viewer's studio, pending application and unacknowledged notices. */
export function useMyStudio(enabled = true) {
  return useQuery({ ...myStudioQueryOptions(), enabled });
}

/** Patches the cached state (e.g. after a rename or lock answered 2xx). */
export function updateMyStudio(queryClient: QueryClient, update: (state: MyStudioState) => MyStudioState): void {
  queryClient.setQueryData<MyStudioState>(myStudioQueryKey, (state) => (state ? update(state) : state));
}

export function refetchMyStudio(queryClient: QueryClient): Promise<void> {
  return queryClient.invalidateQueries({ queryKey: myStudioQueryKey });
}
