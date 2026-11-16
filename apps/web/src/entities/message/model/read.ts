import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { messageApi } from "../api/message-api";
import { applyMessagesChanged, messagesPushVersion, threadMessages } from "./apply";
import { useThread } from "./queries";

/**
 * R24: the message to read up to, or null. Only a thread that is on screen in a visible document is read, up to its
 * newest loaded message, once per newest message (a message that arrives while it is open is read too).
 */
export function readTarget({ shown, visible, unreadCount, newestId, requested }: { shown: boolean; visible: boolean; unreadCount: number; newestId: string | null; requested: string | null }): string | null {
  if (!shown || !visible || unreadCount <= 0 || !newestId) return null;
  return requested !== null && requested >= newestId ? null : newestId;
}

/** Marks the shown thread read (R24). `shown` must be false whenever the thread is not on screen. */
export function useMarkThreadRead(conversationId: string | null, shown: boolean, doc: Document = document): void {
  const client = useQueryClient();
  const { data } = useThread(conversationId);
  const [visible, setVisible] = useState(() => doc.visibilityState === "visible");
  const requested = useRef<{ id: string | null; upTo: string | null }>({ id: null, upTo: null });
  useEffect(() => {
    const onVisibility = () => {
      const now = doc.visibilityState === "visible";
      // Coming back is a fresh chance for a request that failed while away.
      if (now) requested.current = { id: null, upTo: null };
      setVisible(now);
    };
    doc.addEventListener("visibilitychange", onVisibility);
    return () => doc.removeEventListener("visibilitychange", onVisibility);
  }, [doc]);
  const conversation = data?.pages[0]?.conversation;
  const newestId = threadMessages(data)[0]?.id ?? null;
  useEffect(() => {
    if (!conversationId || !conversation) return;
    const upTo = readTarget({ shown, visible, unreadCount: conversation.unreadCount, newestId, requested: requested.current.id === conversationId ? requested.current.upTo : null });
    if (!upTo) return;
    requested.current = { id: conversationId, upTo };
    const startedAt = messagesPushVersion(client);
    messageApi.read(conversationId, upTo)
      .then(result => applyMessagesChanged(client, { conversation: result.conversation, added: [], unreadConversations: result.unreadConversations }, startedAt))
      .catch(() => {});
  }, [client, conversationId, conversation, newestId, shown, visible]);
}
