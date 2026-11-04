/**
 * The studio REST contract of M4 plan unit S3 (`studio-api`). Written by hand because S3 is not merged
 * yet: when it is, these become aliases of the generated `components["schemas"][...]` (`gen:api`) and a
 * contract drift is a compile error. Floor and slot are numbers (floor 1 = hall, 2+ = studio floors;
 * slot 1–4).
 */

export type MyStudio = {
  id: string;
  name: string;
  intro: string;
  floor: number;
  slot: number;
  locked: boolean;
};

export type MyStudioApplication = {
  id: string;
  name: string;
  intro: string;
  status: "PENDING";
  submittedAt: string;
};

export type StudioNoticeKind = "APPROVED" | "REJECTED" | "REVOKED";

export type StudioNotice = {
  id: string;
  kind: StudioNoticeKind;
  studioName: string;
  reason: string | null;
  floor: number | null;
  slot: number | null;
  createdAt: string;
};

/** `GET /api/me/studio`: the viewer's studio, pending application and unacknowledged notices. */
export type MyStudioState = {
  studio: MyStudio | null;
  application: MyStudioApplication | null;
  notices: StudioNotice[];
};

export type StudioUserRef = { userId: string; name: string; tag: string };

export type AdminStudioApplication = {
  id: string;
  applicant: StudioUserRef;
  name: string;
  intro: string;
  submittedAt: string;
};

export type AdminStudioKind = "ALLOCATED" | "PUBLIC";

export type AdminStudio = {
  id: string;
  kind: AdminStudioKind;
  floor: number;
  slot: number;
  name: string;
  owner: StudioUserRef | null;
  locked: boolean;
  allocatedAt: string | null;
};

export type ApproveResult = { studioId: string; floor: number; slot: number };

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
