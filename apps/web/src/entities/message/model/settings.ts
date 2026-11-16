import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { messageApi, type MessageSettings } from "../api/message-api";
import { messageSettingsQueryKey } from "./apply";

/** Settings › 알림 › 쪽지 받기 (R20b): `GET /api/me/message-settings` (absent on the server = EVERYONE). */
export const useMessageSettings = () => useQuery({ queryKey: messageSettingsQueryKey, queryFn: ({ signal }) => messageApi.settings(signal) });

const messageSettingsMutationKey = ["me", "message-settings", "update"] as const;

/**
 * Optimistic choice; a failed PUT restores the value from before it, unless a later choice already replaced it.
 * PUTs run one after another (one mutation scope), so the server stores the last choice even when arrow keys fire
 * several in a row. Only the last settling write refetches: an earlier one would show an intermediate value.
 */
export function useUpdateMessageSettings() {
  const client = useQueryClient();
  return useMutation({
    mutationKey: messageSettingsMutationKey,
    scope: { id: "message-settings" },
    mutationFn: messageApi.updateSettings,
    onMutate: async (next: MessageSettings) => {
      await client.cancelQueries({ queryKey: messageSettingsQueryKey });
      const previous = client.getQueryData<MessageSettings>(messageSettingsQueryKey);
      client.setQueryData(messageSettingsQueryKey, next);
      return { previous, next };
    },
    onError: (_error, _next, context) => {
      if (context?.previous && client.getQueryData<MessageSettings>(messageSettingsQueryKey)?.receive === context.next.receive) client.setQueryData(messageSettingsQueryKey, context.previous);
    },
    onSettled: () => {
      // This mutation still counts as pending here. Not awaited: a slow refetch must not hold back the error state.
      if (client.isMutating({ mutationKey: messageSettingsMutationKey }) === 1) void client.invalidateQueries({ queryKey: messageSettingsQueryKey });
    },
  });
}
