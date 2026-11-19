import type { MessagesChanged } from "@loft/protocol";
import type { InfiniteData, QueryClient } from "@tanstack/react-query";
import type { ConversationPage, ConversationSummary, ConversationThread, ConversationWithUser, MessageItem } from "../api/message-api";

export type ConversationsData = InfiniteData<ConversationPage>;
export type ThreadData = InfiniteData<ConversationThread>;
export const conversationsQueryKey = ["me", "conversations"] as const;
export const threadQueryKey = (conversationId: string) => ["me", "conversations", conversationId, "messages"] as const;
export const conversationWithQueryKey = (userId: string) => ["me", "conversations", "with", userId] as const;
export const messageSettingsQueryKey = ["me", "message-settings"] as const;

/** One change, from a push or from my own REST call (send, read). */
export type MessagesChange = {
  conversation: ConversationSummary;
  added: MessageItem[];
  /** Terminal body replacements, including messages older than the latest message. */
  redacted?: { message: MessageItem; preview: string }[];
  /** Absent: the receipt did not move (it never moves back anyway). */
  counterpartReadUpTo?: string | null;
  /** Absent: keep the badge (a REST answer without the count). */
  unreadConversations?: number;
};

/**
 * UUIDv7 ids compare in time order (S1); newest first. Never sort by `createdAt`: REST instants drop a zero fraction
 * (`…:00Z`) while pushes always write it (`…:00.000Z`), and `'Z' > '.'` (FWW m2).
 */
const newestFirst = (a: string, b: string) => (a < b ? 1 : a > b ? -1 : 0);
const sortKey = (summary: ConversationSummary) => summary.lastMessage?.id ?? "";
const laterId = (a: string | null | undefined, b: string | null | undefined) => (!a ? b ?? null : !b ? a : a > b ? a : b);

export function conversationItems(data: ConversationsData | undefined): ConversationSummary[] {
  const seen = new Set<string>();
  return (data?.pages.flatMap(page => page.items) ?? []).filter(item => !seen.has(item.id) && !!seen.add(item.id));
}
/** Every loaded message of a thread, newest first, each id once. */
export function threadMessages(data: ThreadData | undefined): MessageItem[] {
  const seen = new Set<string>();
  return (data?.pages.flatMap(page => page.items) ?? []).filter(item => !seen.has(item.id) && !!seen.add(item.id));
}
export const messageBadgeCount = (data: ConversationsData | undefined): number => data?.pages[0]?.unreadConversations ?? 0;

/**
 * I1: summaries arrive out of order (a read or send answer after a newer push; pushes from different server threads).
 * The newer one is the one with the later last message (UUIDv7 ids sort by time); a tombstone always wins; for the
 * same last message unread only goes down (reads), so the lower count is the newer state.
 */
type Merge = { summary: ConversationSummary; current: boolean };
function merge(incoming: ConversationSummary, cached: ConversationSummary | undefined): Merge {
  if (!cached || (incoming.counterpart.deleted && !cached.counterpart.deleted)) return { summary: incoming, current: true };
  if (cached.counterpart.deleted && !incoming.counterpart.deleted) return { summary: cached, current: false };
  const a = incoming.lastMessage?.id ?? "", b = cached.lastMessage?.id ?? "";
  if (a > b) return { summary: incoming, current: true };
  if (a < b) return { summary: cached, current: false };
  return incoming.unreadCount <= cached.unreadCount ? { summary: incoming, current: true } : { summary: { ...incoming, unreadCount: cached.unreadCount }, current: false };
}

function patchList(previous: ConversationsData, change: MessagesChange): ConversationsData {
  const pageIndex = previous.pages.findIndex(page => page.items.some(item => item.id === change.conversation.id));
  const position = pageIndex < 0 ? null : { page: pageIndex, index: previous.pages[pageIndex]!.items.findIndex(item => item.id === change.conversation.id) };
  const before = position ? previous.pages[position.page]!.items[position.index]! : undefined;
  const { summary: incoming, current } = merge(change.conversation, before);
  const pages = previous.pages.map((page, index) => ({
    ...page,
    // M6: only the first page carries the badge; a stale answer never moves it (I1).
    unreadConversations: index === 0 && current ? change.unreadConversations ?? page.unreadConversations : page.unreadConversations,
    items: page.items.filter(item => item.id !== incoming.id),
  }));
  if (position && before && (incoming.lastMessage === null || sortKey(incoming) === sortKey(before))) {
    // Nothing new to sort by (read receipt, tombstone, stale answer): keep its place.
    pages[position.page]!.items.splice(position.index, 0, incoming);
  } else {
    // Newest first: insert before the first loaded conversation that is older (else at the end of the loaded pages).
    const target = pages.findIndex(page => page.items.some(item => newestFirst(sortKey(item), sortKey(incoming)) > 0));
    if (target < 0) pages.at(-1)!.items.push(incoming);
    else {
      const items = pages[target]!.items;
      items.splice(items.findIndex(item => newestFirst(sortKey(item), sortKey(incoming)) > 0), 0, incoming);
    }
  }
  return { ...previous, pages };
}

function patchThread(previous: ThreadData, change: MessagesChange): ThreadData {
  const { summary } = merge(change.conversation, previous.pages[0]?.conversation);
  const deleted = summary.counterpart.deleted;
  const known = new Set(previous.pages.flatMap(page => page.items.map(item => item.id)));
  // Bubbles and the read receipt are facts, never stale: merge them even from an old summary.
  const added = change.added.filter(item => item.conversationId === summary.id && !known.has(item.id) && !!known.add(item.id));
  return {
    ...previous,
    pages: previous.pages.map((page, index) => ({
      ...page,
      conversation: summary,
      // R13: the counterpart left, every message is gone from the server too (no copy is kept).
      items: deleted ? [] : index === 0 ? [...added, ...page.items].sort((a, b) => newestFirst(a.id, b.id)) : page.items,
      counterpartReadUpTo: laterId(page.counterpartReadUpTo, change.counterpartReadUpTo),
      nextBefore: deleted ? null : page.nextBefore,
    })),
  };
}

type Redaction = { message: MessageItem; preview: string };
const redactions = new WeakMap<QueryClient, Map<string, Redaction>>();
function mapSame<T>(items: T[], map: (item: T) => T): T[] {
  const mapped = items.map(map);
  return mapped.some((item, index) => item !== items[index]) ? mapped : items;
}
function redactItem(item: MessageItem, state: Map<string, Redaction>): MessageItem {
  const known = state.get(item.id);
  return known && (item.body !== "" || item.kind !== known.message.kind || item.gatheringId !== known.message.gatheringId)
    ? { ...item, body: "", kind: known.message.kind, gatheringId: known.message.gatheringId } : item;
}
function redactSummary(summary: ConversationSummary, state: Map<string, Redaction>): ConversationSummary {
  const last = summary.lastMessage;
  if (!last) return summary;
  const known = state.get(last.id);
  return known && last.preview !== known.preview ? { ...summary, lastMessage: { ...last, preview: known.preview } } : summary;
}
function redactData(key: readonly unknown[], data: unknown, state: Map<string, Redaction>): unknown {
  if (!data || key[0] !== "me" || key[1] !== "conversations") return data;
  if (key.length === 2) {
    const list = data as ConversationsData;
    const pages = mapSame(list.pages, page => {
      const items = mapSame(page.items, item => redactSummary(item, state));
      return items === page.items ? page : { ...page, items };
    });
    return pages === list.pages ? list : { ...list, pages };
  }
  if (key[3] === "messages") {
    const thread = data as ThreadData;
    const pages = mapSame(thread.pages, page => {
      const items = mapSame(page.items, item => redactItem(item, state));
      const conversation = redactSummary(page.conversation, state);
      return items === page.items && conversation === page.conversation ? page : { ...page, items, conversation };
    });
    return pages === thread.pages ? thread : { ...thread, pages };
  }
  if (key[2] === "with") {
    const withUser = data as ConversationWithUser;
    const conversation = withUser.conversation && redactSummary(withUser.conversation, state);
    return conversation === withUser.conversation ? withUser : { ...withUser, conversation };
  }
  return data;
}
/** A takedown cannot be undone: retain only neutral metadata per QueryClient, also across stale REST successes. */
function redactionState(client: QueryClient): Map<string, Redaction> {
  let state = redactions.get(client);
  if (state) return state;
  const known = state = new Map<string, Redaction>();
  redactions.set(client, known);
  client.getQueryCache().subscribe(event => {
    if (event.type !== "updated" || event.action.type !== "success" || !known.size) return;
    const previous = event.query.state.data;
    const next = redactData(event.query.queryKey, previous, known);
    // Reference equality stops the nested manual update; no fetch, timer or retry is needed.
    if (next !== previous) client.setQueryData(event.query.queryKey, next);
  });
  return state;
}

type PendingChanges = Map<string, MessagesChange[]>;
const pending = new WeakMap<QueryClient, PendingChanges>();
/**
 * A push that lands while a list or thread page is being fetched is applied again when that fetch commits, so a
 * REST answer read before the push can never hide it (the same idea as M20's notification reconciliation).
 */
function pendingChanges(client: QueryClient): PendingChanges {
  let state = pending.get(client);
  if (state) return state;
  const changes: PendingChanges = state = new Map();
  pending.set(client, changes);
  client.getQueryCache().subscribe(event => {
    const queued = changes.get(event.query.queryHash);
    if (!queued) return;
    if (event.type === "updated" && event.action.type === "success" && !event.action.manual) {
      changes.delete(event.query.queryHash);
      for (const change of queued) patch(client, change);
    } else if (event.type === "removed" || (event.type === "updated" && event.query.state.fetchStatus === "idle")) {
      changes.delete(event.query.queryHash);
    }
  });
  return changes;
}
function remember(client: QueryClient, change: MessagesChange) {
  const changes = pendingChanges(client);
  const keys = [conversationsQueryKey, threadQueryKey(change.conversation.id), conversationWithQueryKey(change.conversation.counterpart.userId)];
  for (const key of keys) {
    const query = client.getQueryCache().find({ queryKey: key, exact: true });
    if (query?.state.fetchStatus === "fetching") changes.set(query.queryHash, [...changes.get(query.queryHash) ?? [], change]);
  }
}
function patch(client: QueryClient, change: MessagesChange) {
  client.setQueryData<ConversationsData>(conversationsQueryKey, previous => previous?.pages.length ? patchList(previous, change) : previous);
  client.setQueryData<ThreadData>(threadQueryKey(change.conversation.id), previous => previous?.pages.length ? patchThread(previous, change) : previous);
  client.setQueryData<ConversationWithUser>(conversationWithQueryKey(change.conversation.counterpart.userId), previous => {
    if (!previous) return previous;
    const { summary } = merge(change.conversation, previous.conversation ?? undefined);
    return { conversation: summary, counterpart: { ...summary.counterpart, canSend: summary.canSend, refusal: summary.refusal } };
  });
}

const pushVersions = new WeakMap<QueryClient, number>();
/**
 * FWW m1 (as M20 `entities/notification`): counts `MessagesChanged` pushes. Read it when a send or read starts and pass
 * it to `applyMessagesChanged`; `unreadConversations` is a per-user total, so a REST answer computed before any push
 * that has arrived since may be older than the badge, whatever conversation that push was about.
 */
export const messagesPushVersion = (client: QueryClient): number => pushVersions.get(client) ?? 0;

/**
 * Upserts by id into the list, the thread and an open "with this person" lookup. Never duplicates (R21).
 * `startedAt`: the `messagesPushVersion` when the REST call that produced this change started (omit for a push).
 */
export function applyMessagesChanged(client: QueryClient, change: MessagesChange, startedAt?: number): void {
  const state = redactionState(client);
  for (const redaction of change.redacted ?? []) state.set(redaction.message.id, redaction);
  if (change.redacted?.length) {
    for (const query of client.getQueryCache().findAll({ queryKey: conversationsQueryKey })) {
      const previous = query.state.data, next = redactData(query.queryKey, previous, state);
      if (next !== previous) client.setQueryData(query.queryKey, next);
    }
  }
  const normalized = { ...change, conversation: redactSummary(change.conversation, state), added: change.added.map(item => redactItem(item, state)) };
  const accepted = startedAt === undefined || startedAt === messagesPushVersion(client) ? normalized : { ...normalized, unreadConversations: undefined };
  remember(client, accepted);
  patch(client, accepted);
}

const iso = (ms: bigint) => new Date(Number(ms)).toISOString();
const itemFromPush = (item: MessagesChanged["added"][number]): MessageItem => ({
  id: item.id, conversationId: item.conversationId, senderId: item.senderId, body: item.body,
  createdAt: iso(item.createdAtMs), kind: item.kind === "GATHERING_INVITE" ? "GATHERING_INVITE" : "TEXT", gatheringId: item.gatheringId ?? null,
});
export function applyMessagePush(client: QueryClient, push: MessagesChanged): void {
  const summary = push.conversation;
  if (!summary?.counterpart) return;
  pushVersions.set(client, messagesPushVersion(client) + 1);
  applyMessagesChanged(client, {
    conversation: {
      id: summary.id,
      counterpart: { userId: summary.counterpart.userId, displayName: summary.counterpart.displayName ?? null, tag: summary.counterpart.tag ?? null, friend: summary.counterpart.friend, deleted: summary.counterpart.deleted },
      lastMessage: summary.lastMessage ? { id: summary.lastMessage.id, senderIsMe: summary.lastMessage.senderIsMe, preview: summary.lastMessage.preview, createdAt: iso(summary.lastMessage.createdAtMs), kind: summary.lastMessage.kind === "GATHERING_INVITE" ? "GATHERING_INVITE" : "TEXT" } : null,
      unreadCount: summary.unreadCount,
      canSend: summary.canSend,
      refusal: summary.refusal ?? null,
    },
    added: push.added.map(itemFromPush),
    redacted: push.redacted.flatMap(redaction => redaction.message ? [{ message: itemFromPush(redaction.message), preview: redaction.preview }] : []),
    counterpartReadUpTo: push.counterpartReadUpTo ?? null,
    unreadConversations: push.unreadConversations,
  });
}
