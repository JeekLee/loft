import { http, type components } from "@/shared/api/http";

export type ConversationSummary = components["schemas"]["ConversationSummary"];
export type Counterpart = components["schemas"]["Counterpart"];
/** A person with whether I can send to them right now, also before any conversation (R33). */
export type RecipientCounterpart = components["schemas"]["RecipientCounterpart"];
export type MessageItem = components["schemas"]["MessageItem"];
export type ConversationPage = components["schemas"]["ConversationPage"];
export type ConversationThread = components["schemas"]["ConversationThread"];
export type ConversationWithUser = components["schemas"]["ConversationWithUser"];
export type SentMessage = components["schemas"]["SentMessage"];
export type ConversationReadResult = components["schemas"]["ConversationReadResult"];
export type MessageRecipient = components["schemas"]["MessageRecipient"];
export type SendMessageRequest = components["schemas"]["SendMessageRequest"];
export type MessageSettings = components["schemas"]["MessageSettings"];
export type MessageReceive = MessageSettings["receive"];
export type ReportMessageRequest = components["schemas"]["ReportMessageRequest"];
export type MessageReportFiled = components["schemas"]["MessageReportFiled"];

/** Unknown additive server kinds retain ordinary text behavior on REST and push. */
export const messageKind = (kind: string | undefined): MessageItem['kind'] => kind === 'GATHERING_INVITE' ? 'GATHERING_INVITE' : 'TEXT';
const normalizeItem = (item: MessageItem): MessageItem => ({ ...item, kind: messageKind(item.kind), gatheringId: item.gatheringId ?? null });
const normalizeSummary = (summary: ConversationSummary): ConversationSummary => ({ ...summary, lastMessage: summary.lastMessage ? { ...summary.lastMessage, kind: messageKind(summary.lastMessage.kind) } : null });

const conversation = (id: string) => `/api/me/conversations/${encodeURIComponent(id)}`;
const page = (before: string | null | undefined, limit: number) => {
  const params = new URLSearchParams({ limit: String(limit) });
  if (before) params.set("before", before);
  return params;
};

/** M22 R10 REST (S1). Every route is 404 while the server flag is off; the web never calls them with its flag off. */
export const messageApi = {
  list: ({ before, limit = 20, signal }: { before?: string | null; limit?: number; signal?: AbortSignal } = {}) =>
    http.get<ConversationPage>(`/api/me/conversations?${page(before, limit)}`, { signal }).then(value => ({ ...value, items: value.items.map(normalizeSummary) })),
  thread: (id: string, { before, limit = 30, signal }: { before?: string | null; limit?: number; signal?: AbortSignal } = {}) =>
    http.get<ConversationThread>(`${conversation(id)}/messages?${page(before, limit)}`, { signal }).then(value => ({ ...value, conversation: normalizeSummary(value.conversation), items: value.items.map(normalizeItem) })),
  withUser: (userId: string, signal?: AbortSignal) => http.get<ConversationWithUser>(`/api/me/conversations/with/${encodeURIComponent(userId)}`, { signal }).then(value => ({ ...value, conversation: value.conversation ? normalizeSummary(value.conversation) : null })),
  send: (body: SendMessageRequest) => http.post<SentMessage>("/api/me/messages", body).then(value => ({ ...value, conversation: normalizeSummary(value.conversation), message: normalizeItem(value.message) })),
  read: (id: string, upTo: string) => http.post<ConversationReadResult>(`${conversation(id)}/read`, { upTo }).then(value => ({ ...value, conversation: normalizeSummary(value.conversation) })),
  settings: (signal?: AbortSignal) => http.get<MessageSettings>("/api/me/message-settings", { signal }),
  updateSettings: (next: MessageSettings) => http.put<MessageSettings>("/api/me/message-settings", next),
  /** R26: 신고 a message I received; 404 MSG-011 for anything else. Shares moderation's report budget. */
  report: (messageId: string, body: ReportMessageRequest) =>
    http.post<MessageReportFiled>(`/api/me/messages/${encodeURIComponent(messageId)}/report`, body),
  recipient: (handle: string, signal?: AbortSignal) => http.get<MessageRecipient>(`/api/messages/recipients?${new URLSearchParams({ handle })}`, { signal }),
};
