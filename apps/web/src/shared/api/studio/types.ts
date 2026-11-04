import type { components } from "../http";

/**
 * The studio REST contract of M4 plan unit S3 (`studio-api`): aliases of the generated OpenAPI types
 * (`gen:api`), so a contract drift is a compile error. Floor and slot are numbers (floor 1 = hall, 2+ =
 * studio floors; slot 1–4). `StudioUserRef.name`/`tag` are null when the account was deleted (ruling R23).
 */

type Schemas = components["schemas"];

export type MyStudio = Schemas["MyStudio"];
export type MyStudioApplication = Schemas["MyStudioApplication"];
export type StudioNotice = Schemas["StudioNotice"];
export type StudioNoticeKind = StudioNotice["kind"];
/** `GET /api/me/studio`: the viewer's studio, pending application and unacknowledged notices. */
export type MyStudioState = Schemas["MyStudioState"];
export type StudioUserRef = Schemas["StudioUserRef"];
export type AdminStudioApplication = Schemas["AdminStudioApplication"];
export type AdminStudio = Schemas["AdminStudio"];
export type AdminStudioKind = AdminStudio["kind"];
export type ApproveResult = Schemas["StudioApproveResult"];

/** Not in the server's OpenAPI document yet (M3 moderation owns it): written by hand. */
/** M3 moderation `GET /api/admin/reports` (M4 ruling R7). */
export type AdminReport = {
  id: string;
  reporterId: string;
  reporterName: string;
  targetId: string;
  targetName: string;
  reason: string;
  detail: string | null;
  context: string | null;
  createdAt: string;
};

export type AdminReportPage = { items: AdminReport[]; nextCursor: string | null };
