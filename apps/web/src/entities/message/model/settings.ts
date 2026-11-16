import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { messageApi, type MessageSettings } from "../api/message-api";
import { messageSettingsQueryKey } from "./apply";

/** Settings › 알림 › 쪽지 받기 (R20b): `GET /api/me/message-settings` (absent on the server = EVERYONE). */
export const useMessageSettings = () => useQuery({ queryKey: messageSettingsQueryKey, queryFn: ({ signal }) => messageApi.settings(signal) });

/**
 * Optimistic choice; a failed PUT restores the value from before it, unless a later choice already replaced it.
 * Settling refetches, so the server's value wins in the end.
 */
export function useUpdateMessageSettings() {
  const client = useQueryClient();
  return useMutation({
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
    onSettled: () => client.invalidateQueries({ queryKey: messageSettingsQueryKey }),
  });
}
