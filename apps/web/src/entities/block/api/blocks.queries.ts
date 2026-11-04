import { type QueryClient, queryOptions, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { type BlockedUser, moderationApi } from "@/shared/api/moderation";

export const blocksQueryKey = ["moderation", "blocks"] as const;

export const blocksQueryOptions = () =>
  queryOptions({
    queryKey: blocksQueryKey,
    queryFn: ({ signal }) => moderationApi.blocks({ signal }),
  });

/** `GET /api/me/blocks`: people I block (server state, ruling R6), newest first. */
export function useBlocks() {
  return useQuery(blocksQueryOptions());
}

const EMPTY: ReadonlySet<string> = new Set();

/** Ids I block (empty while loading or on error: nobody is shown as blocked by mistake). */
export function useBlockedIds(): ReadonlySet<string> {
  const { data } = useQuery({ ...blocksQueryOptions(), select: (list) => new Set(list.map((b) => b.userId)) });
  return data ?? EMPTY;
}

/** Whether I block `userId` (false while loading or on error). One observer per caller (the people rows). */
export function useIsBlocked(userId: string): boolean {
  const { data } = useQuery({ ...blocksQueryOptions(), select: (list) => list.some((b) => b.userId === userId) });
  return data ?? false;
}

const patchBlocks = (queryClient: QueryClient, update: (list: BlockedUser[]) => BlockedUser[]) =>
  queryClient.setQueryData<BlockedUser[]>(blocksQueryKey, (list) => update(list ?? []));

export type BlockTarget = { userId: string; name: string | null; tag: string | null };

/**
 * `PUT /api/me/blocks/{id}`: on 2xx the person is added to the cached list at once (the people tab shows
 * "차단됨"; `now` stamps that entry), then the list is fetched again for the server's own entry. Errors are the
 * caller's to show.
 */
export function useBlockUser(now: () => number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (target: BlockTarget) => moderationApi.block(target.userId),
    onSuccess: (_, target) => {
      patchBlocks(queryClient, (list) =>
        list.some((b) => b.userId === target.userId)
          ? list
          : [{ ...target, blockedAt: new Date(now()).toISOString() }, ...list],
      );
      void queryClient.invalidateQueries({ queryKey: blocksQueryKey });
    },
  });
}

/** `DELETE /api/me/blocks/{id}`: on 2xx the person leaves the cached list at once. */
export function useUnblockUser() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (userId: string) => moderationApi.unblock(userId),
    onSuccess: (_, userId) => {
      patchBlocks(queryClient, (list) => list.filter((b) => b.userId !== userId));
      void queryClient.invalidateQueries({ queryKey: blocksQueryKey });
    },
  });
}
