import { http, type HttpHandler, HttpResponse } from "msw";

import type { BlockedUser, ReportRequest } from "@/shared/api/moderation";

import { errorBody } from "./identity";

/**
 * Stateful fake of the M3 moderation REST contract (V3) for tests and the dev mocks: the block list
 * (`GET /api/me/blocks`, `PUT`/`DELETE /api/me/blocks/{id}`, idempotent, 200 cap → 409 `MOD-003`, self →
 * 400 `MOD-001`, unknown → 404 `MOD-002`) and `POST /api/reports` (OTHER without detail → 400 `MOD-005`,
 * over 500 → `MOD-006`, unknown target → 404). `failures` scripts answers per route (e.g. 429 `COM-429`).
 */
export type ModerationMockOptions = {
  selfUserId?: string;
  /** Cross-BC fixture cleanup after a successful block (e.g. social friendships). */
  onBlocked?: (userId: string) => void;
  /** People that exist (name, tag) — blocking or reporting anyone else is a 404. Default: anyone. */
  people?: Record<string, { name: string; tag: string }>;
  blocks?: BlockedUser[];
  doorPhotos?: Record<string, { ownerId: string; photoVersion: number }>;
  /** Answers in order per route key, then the normal behaviour. */
  failures?: Partial<Record<"list" | "block" | "unblock" | "report", { status: number; code: string; retryAfterSeconds?: number }[]>>;
  now?: () => string;
};

export type ModerationMock = {
  handlers: HttpHandler[];
  readonly blocks: readonly BlockedUser[];
  readonly reports: readonly ReportRequest[];
  /** `METHOD path` of every answered request. */
  readonly calls: readonly string[];
};

const BLOCK_LIMIT = 200;
const DETAIL_MAX = 500;

export function createModerationMock(options: ModerationMockOptions = {}): ModerationMock {
  let blocks: BlockedUser[] = [...(options.blocks ?? [])];
  const reports: ReportRequest[] = [];
  const calls: string[] = [];
  const failures = Object.fromEntries(
    Object.entries(options.failures ?? {}).map(([key, list]) => [key, [...(list ?? [])]]),
  ) as Record<string, { status: number; code: string; retryAfterSeconds?: number }[]>;
  const now = options.now ?? (() => "2026-11-05T00:00:00Z");
  const exists = (id: string) => options.people === undefined || id in options.people;

  const scripted = (key: string) => {
    const failure = failures[key]?.shift();
    if (!failure) return null;
    const headers: Record<string, string> =
      failure.retryAfterSeconds === undefined ? {} : { "Retry-After": String(failure.retryAfterSeconds) };
    return HttpResponse.json(errorBody(failure.code), { status: failure.status, headers });
  };

  const handlers = [
    http.get("*/api/me/blocks", () => {
      calls.push("GET /api/me/blocks");
      return scripted("list") ?? HttpResponse.json(blocks);
    }),
    http.put("*/api/me/blocks/:userId", ({ params }) => {
      const userId = String(params.userId);
      calls.push(`PUT /api/me/blocks/${userId}`);
      const failure = scripted("block");
      if (failure) return failure;
      if (userId === options.selfUserId) return HttpResponse.json(errorBody("MOD-001"), { status: 400 });
      if (!exists(userId)) return HttpResponse.json(errorBody("MOD-002"), { status: 404 });
      if (blocks.some((b) => b.userId === userId)) return new HttpResponse(null, { status: 204 });
      if (blocks.length >= BLOCK_LIMIT) return HttpResponse.json(errorBody("MOD-003"), { status: 409 });
      const person = options.people?.[userId];
      blocks = [{ userId, name: person?.name ?? null, tag: person?.tag ?? null, blockedAt: now() }, ...blocks];
      options.onBlocked?.(userId);
      return new HttpResponse(null, { status: 204 });
    }),
    http.delete("*/api/me/blocks/:userId", ({ params }) => {
      const userId = String(params.userId);
      calls.push(`DELETE /api/me/blocks/${userId}`);
      const failure = scripted("unblock");
      if (failure) return failure;
      blocks = blocks.filter((b) => b.userId !== userId);
      return new HttpResponse(null, { status: 204 });
    }),
    http.post("*/api/reports", async ({ request }) => {
      calls.push("POST /api/reports");
      const failure = scripted("report");
      if (failure) return failure;
      const body = (await request.json()) as ReportRequest;
      if (body.targetUserId == null && body.subject == null) return HttpResponse.json(errorBody("COM-400"), { status: 400 });
      if ((body.targetUserId != null && body.subject != null) || (body.subject != null && body.subject.kind !== "DOOR_PHOTO")) return HttpResponse.json(errorBody("MOD-009"), { status: 400 });
      const photo = body.subject ? options.doorPhotos?.[body.subject.studioId] : null;
      if (body.subject && (!photo || photo.photoVersion <= 0)) return HttpResponse.json(errorBody("MOD-008"), { status: 404 });
      const target = photo?.ownerId ?? body.targetUserId;
      if (target === options.selfUserId) return HttpResponse.json(errorBody("MOD-004"), { status: 400 });
      const detail = body.detail?.trim() ?? "";
      if (body.reason === "OTHER" && detail === "") return HttpResponse.json(errorBody("MOD-005"), { status: 400 });
      if (detail.length > DETAIL_MAX) return HttpResponse.json(errorBody("MOD-006"), { status: 400 });
      if (!target || !exists(target)) return HttpResponse.json(errorBody("MOD-002"), { status: 404 });
      reports.push(body);
      return HttpResponse.json({ id: `report-${reports.length}` }, { status: 201 });
    }),
  ];

  return {
    handlers,
    get blocks() {
      return blocks;
    },
    reports,
    calls,
  };
}
