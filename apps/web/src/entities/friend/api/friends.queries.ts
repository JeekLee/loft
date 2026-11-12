import { type QueryClient, queryOptions, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useSyncExternalStore } from "react";
import { friendsApi, type FriendsSnapshot, type FriendSettings } from "@/shared/api/friends";
import { features } from "@/shared/config/features";
import { setReceivedRequestCount } from "../model/badge";

export const friendsQueryKey = ["friends"] as const;
export const friendSettingsQueryKey = ["me", "friend-settings"] as const;
export const friendsQueryOptions = () => queryOptions({ queryKey: friendsQueryKey, queryFn: ({ signal }) => friendsApi.list(signal) });
export const friendSettingsQueryOptions = () => queryOptions({ queryKey: friendSettingsQueryKey, queryFn: ({ signal }) => friendsApi.settings(signal) });
/** F2 calls this on FriendsChanged; refetch even when the list is not mounted, for its badge. */
export async function refreshFriends(client: QueryClient) {
  if (!features.friends) return;
  await client.invalidateQueries({ queryKey: friendsQueryKey, refetchType: "all" });
  const snapshot = client.getQueryData<FriendsSnapshot>(friendsQueryKey);
  if (snapshot) setReceivedRequestCount(snapshot.received.length);
}
function subscribeVisibility(notify: () => void) {
  document.addEventListener("visibilitychange", notify);
  return () => document.removeEventListener("visibilitychange", notify);
}
const visible = () => document.visibilityState === "visible";
/** The badge observes the snapshot, but never polls. */
export function useFriendBadge() {
  const query = useQuery({ ...friendsQueryOptions(), enabled: features.friends, refetchOnWindowFocus: false, refetchOnMount: false });
  useEffect(() => {
    setReceivedRequestCount(features.friends ? query.data?.received.length ?? 0 : 0);
  }, [query.data]);
  const client = useQueryClient();
  useEffect(() => client.getQueryCache().subscribe((event) => {
    if (event.type === "removed" && event.query.queryKey[0] === friendsQueryKey[0]) setReceivedRequestCount(0);
  }), [client]);
}
/** Visible mounted lists repair missed pushes slowly; flag off keeps legacy polling. */
export function useFriends(active = true) {
  const pageVisible = useSyncExternalStore(subscribeVisibility, visible);
  const enabled = features.friends && active && pageVisible;
  const client = useQueryClient();
  const query = useQuery({ ...friendsQueryOptions(), enabled, refetchOnMount: "always", refetchOnWindowFocus: "always", refetchInterval: enabled ? (features.notifications ? 300_000 : 20_000) : false });
  useEffect(() => {
    if (!enabled) return;
    const focus = () => { if (document.visibilityState === "visible") void client.refetchQueries({ queryKey: friendsQueryKey, type: "active" }); };
    window.addEventListener("focus", focus);
    return () => window.removeEventListener("focus", focus);
  }, [client, enabled]);
  return query;
}
export function useFriendMutations() {
  const client = useQueryClient();
  const refresh = () => refreshFriends(client);
  return {
    request: useMutation({ mutationFn: friendsApi.request, onSuccess: refresh }),
    accept: useMutation({ mutationFn: friendsApi.accept, onSuccess: refresh }),
    decline: useMutation({ mutationFn: friendsApi.decline, onSuccess: refresh }),
    cancel: useMutation({ mutationFn: friendsApi.cancel, onSuccess: refresh }),
    remove: useMutation({ mutationFn: friendsApi.remove, onSuccess: refresh }),
  };
}
export const useFriendSettings = () => useQuery({ ...friendSettingsQueryOptions(), enabled: features.friends });
export function useUpdateFriendSettings() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: friendsApi.updateSettings,
    onMutate: async (next: FriendSettings) => {
      await client.cancelQueries({ queryKey: friendSettingsQueryKey });
      const previous = client.getQueryData<FriendSettings>(friendSettingsQueryKey);
      client.setQueryData(friendSettingsQueryKey, next);
      return { previous };
    },
    onError: (_error, _next, context) => {
      if (context?.previous) client.setQueryData(friendSettingsQueryKey, context.previous);
    },
    onSettled: async () => {
      await Promise.all([client.invalidateQueries({ queryKey: friendSettingsQueryKey }), refreshFriends(client)]);
    },
  });
}
