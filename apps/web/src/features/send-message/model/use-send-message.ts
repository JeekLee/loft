import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { applyMessagesChanged, conversationsQueryKey, messageApi, messageErrorCode, messagesPushVersion } from "@/entities/message";
import { createSendAttempts } from "./composer";

/** Sends one message and puts it into the cache at once (the push for the same id is then a no-op). */
export function useSendMessage(newId?: () => string) {
  const client = useQueryClient();
  const [attempts] = useState(() => createSendAttempts(newId));
  return useMutation({
    mutationFn: async ({ recipientId, body }: { recipientId: string; body: string }) => {
      const clientId = attempts.clientIdFor(recipientId, body);
      const sent = await messageApi.send({ recipientId, body, clientId });
      attempts.succeeded(clientId);
      return sent;
    },
    // FWW m1: the push version when the send started, so a stale answer never moves the badge.
    onMutate: () => ({ startedAt: messagesPushVersion(client) }),
    onSuccess: (sent, _variables, context) => applyMessagesChanged(client, { conversation: sent.conversation, added: [sent.message] }, context.startedAt),
    // R24: a refusal may mean the standing state changed (blocked, setting): refresh canSend/refusal.
    onError: error => { if (messageErrorCode(error)) void client.invalidateQueries({ queryKey: conversationsQueryKey }); },
  });
}
