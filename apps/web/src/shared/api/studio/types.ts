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

/**
 * M3 moderation `GET /api/admin/reports?cursor=&limit=` (M4 ruling R7): the generated types. `reporterName` and
 * `targetName` are null once that account is deleted; `context` is what the server captured at report time.
 */
export type AdminReport = Schemas["AdminReport"];
export type AdminReportReason = AdminReport["reason"];
export type AdminReportPage = Schemas["AdminReportPage"];

export type StudioInfo = Schemas["StudioInfo"];
