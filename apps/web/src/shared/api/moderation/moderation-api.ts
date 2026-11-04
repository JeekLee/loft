import { type components, http } from "../http";

export type BlockedUser = components["schemas"]["BlockedUser"];
export type ReportRequest = components["schemas"]["ReportRequest"];
export type ReportReason = ReportRequest["reason"];
export type ReportFiled = components["schemas"]["ReportFiled"];

/** The four report reasons (ruling R12), in the dialog's order. */
export const reportReasons = ["HARASSMENT", "SEXUAL", "SPAM", "OTHER"] as const satisfies readonly ReportReason[];

/** Report detail limit (R12; the server answers MOD-006 above it). */
export const REPORT_DETAIL_MAX = 500;

type Signal = { signal?: AbortSignal };

/** M3 moderation REST (V3): blocks and reports. Every call may fail with 429 `COM-429` (ruling R11). */
export const moderationApi = {
  /** `GET /api/me/blocks`: people I block, newest first. */
  blocks: ({ signal }: Signal = {}) => http.get<BlockedUser[]>("/api/me/blocks", { signal }),
  /** `PUT /api/me/blocks/{userId}` → 204 (idempotent; 404 MOD-002 gone, 409 MOD-003 at 200). */
  block: (userId: string) => http.put<void>(`/api/me/blocks/${encodeURIComponent(userId)}`),
  /** `DELETE /api/me/blocks/{userId}` → 204 (idempotent, never 404). */
  unblock: (userId: string) => http.delete(`/api/me/blocks/${encodeURIComponent(userId)}`),
  /** `POST /api/reports` → 201 `{id}` (404 MOD-002 target gone, 400 MOD-005 OTHER without detail). */
  report: (body: ReportRequest) => http.post<ReportFiled>("/api/reports", body),
};
