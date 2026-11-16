import { infiniteQueryOptions, queryOptions, useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { messageApi } from "../api/message-api";
import { conversationsQueryKey, conversationWithQueryKey, messageBadgeCount, threadQueryKey } from "./apply";

export const conversationsQueryOptions = () => infiniteQueryOptions({
  queryKey: conversationsQueryKey,
  queryFn: ({ pageParam, signal }) => messageApi.list({ before: pageParam, signal }),
  initialPageParam: null as string | null,
  getNextPageParam: last => last.nextBefore,
});
export const threadQueryOptions = (conversationId: string) => infiniteQueryOptions({
  queryKey: threadQueryKey(conversationId),
  queryFn: ({ pageParam, signal }) => messageApi.thread(conversationId, { before: pageParam, signal }),
  initialPageParam: null as string | null,
  getNextPageParam: last => last.nextBefore,
});
export const conversationWithQueryOptions = (userId: string) => queryOptions({
  queryKey: conversationWithQueryKey(userId),
  queryFn: ({ signal }) => messageApi.withUser(userId, signal),
});

export const useConversations = (enabled = true) => useInfiniteQuery({ ...conversationsQueryOptions(), enabled });
export const useThread = (conversationId: string | null) => useInfiniteQuery({ ...threadQueryOptions(conversationId ?? ""), enabled: conversationId !== null });
export const useConversationWith = (userId: string | null) => useQuery({ ...conversationWithQueryOptions(userId ?? ""), enabled: userId !== null });
/** The ✉ badge value: conversations with unread messages (R21), from the list's first page and every push. */
export function useMessageBadge(enabled = true): number {
  const { data } = useConversations(enabled);
  return messageBadgeCount(data);
}
