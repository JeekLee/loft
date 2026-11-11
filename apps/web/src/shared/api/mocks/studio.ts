import { http, HttpResponse, type HttpHandler } from "msw";

import type { components } from "@/shared/api/http";
import type {
  AdminReport,
  AdminStudio,
  StudioInfo,
  MyStudioApplication,
  StudioNotice,
  StudioUserRef,
} from "@/shared/api/studio";
import { checkIntro, checkPassword, checkReason, checkStudioName } from "@/shared/lib/studio";

import { doorPhotoMockHandler } from "./door-photo";
import { errorBody } from "./identity";

/**
 * Stateful fake of the M4 studio REST contract (plan unit S3) for tests and the dev mocks: the viewer's
 * studio/application/notices plus the admin endpoints, sharing one state, so an admin approving the
 * viewer's own application shows up as the viewer's studio and an APPROVED notice. Allocation follows the
 * plan: lowest floor (from 2), smallest free slot 1–4, a full floor adds the next one.
 */

export type StudioMockOptions = {
  /** The viewer (applicant/owner "self"). Default 루나#1234. */
  self?: StudioUserRef;
  regulars?: components["schemas"]["StudioRegular"][];
  members?: StudioUserRef[];
  /** The viewer already owns this studio. */
  studio?: { name: string; floor: number; slot: number; intro?: string; locked?: boolean; doorPhotoVersion?: number };
  /** The viewer has a pending application with this name. */
  application?: { name: string; intro?: string };
  /** Unacknowledged notices of the viewer. */
  notices?: StudioNotice[];
  /** Number of other people's pending applications. */
  pendingApplications?: number;
  /** Other people's allocated studios. */
  otherStudios?: { name: string; floor: number; slot: number; owner: StudioUserRef; locked?: boolean; doorPhotoVersion?: number }[];
  /** M3 reports; `undefined` = the endpoint does not exist yet (404). */
  reports?: AdminReport[];
  /** Admin endpoints answer 403 `COM-403` when this says no. Default: yes. */
  isAdmin?: () => boolean;
};

export type StudioMock = {
  handlers: HttpHandler[];
  /** Ids of the requests the mock answered, e.g. `ack n1`. */
  readonly calls: readonly string[];
};

type Allocated = {
  id: string;
  name: string;
  intro: string;
  floor: number;
  slot: number;
  owner: StudioUserRef;
  locked: boolean;
  allocatedAt: string;
  doorPhotoVersion?: number;
};

type Application = MyStudioApplication & { applicant: StudioUserRef };

const SLOTS_PER_FLOOR = 4;
const FIRST_STUDIO_FLOOR = 2;

const PUBLIC_STUDIOS: AdminStudio[] = [1, 2].map((n) => ({
  id: `public-${n}`,
  kind: "PUBLIC",
  floor: 1,
  slot: n,
  name: `공개 작업실 ${n}`,
  owner: null,
  locked: false,
  allocatedAt: null,
  doorPhotoVersion: 0,
  design: "default",
  announcementCount: 0,
}));

const fail = (status: number, code: string) => HttpResponse.json(errorBody(code), { status });
const noContent = () => new HttpResponse(null, { status: 204 });

async function jsonBody(request: Request): Promise<Record<string, unknown>> {
  const body: unknown = await request.json().catch(() => null);
  return typeof body === "object" && body !== null ? (body as Record<string, unknown>) : {};
}
const text = (value: unknown) => (typeof value === "string" ? value : "");

export function createStudioMock(options: StudioMockOptions = {}): StudioMock {
  const self: StudioUserRef = options.self ?? { userId: "0190f5a2-7b3c-7def-8000-000000000001", name: "루나", tag: "1234" };
  const isAdmin = options.isAdmin ?? (() => true);
  const calls: string[] = [];
  let sequence = 0;
  const nextId = (prefix: string) => `${prefix}-${++sequence}`;
  // Fixed, increasing timestamps: the mock never reads the real clock.
  const stamp = () => new Date(Date.UTC(2026, 10, 5, 9, 0, sequence)).toISOString();

  const studios: Allocated[] = [];
  const applications: Application[] = [];
  let notices: StudioNotice[] = [...(options.notices ?? [])];
  // Like the server: an unknown id is 404 COM-404, a known one in the wrong state 409 STU-013.
  const decidedApplications = new Set<string>();
  const endedStudios = new Set<string>();
  const ackedNotices = new Set<string>();
  const unknownOr409 = (seen: Set<string>, id: unknown) =>
    seen.has(String(id)) ? fail(409, "STU-013") : fail(404, "COM-404");
  let floors = FIRST_STUDIO_FLOOR;

  if (options.studio) {
    studios.push({
      id: nextId("studio"),
      intro: "",
      locked: false,
      ...options.studio,
      owner: self,
      allocatedAt: stamp(),
    });
  }
  for (const other of options.otherStudios ?? []) {
    studios.push({ id: nextId("studio"), intro: "", locked: false, ...other, allocatedAt: stamp() });
  }
  floors = Math.max(floors, ...studios.map((s) => s.floor));
  for (let i = 0; i < (options.pendingApplications ?? 0); i++) {
    applications.push({
      id: nextId("application"),
      applicant: { userId: `applicant-${i + 1}`, name: `신청자${i + 1}`, tag: String(1000 + i) },
      name: `작업실 ${i + 1}`,
      intro: i === 0 ? "같이 곡 들어요" : "",
      status: "PENDING",
      submittedAt: stamp(),
    });
  }
  if (options.application) {
    applications.push({
      id: nextId("application"),
      applicant: self,
      intro: "",
      ...options.application,
      status: "PENDING",
      submittedAt: stamp(),
    });
  }

  const myStudio = () => studios.find((s) => s.owner.userId === self.userId) ?? null;
  const myApplication = () => applications.find((a) => a.applicant.userId === self.userId) ?? null;
  const notify = (owner: StudioUserRef, notice: Omit<StudioNotice, "id" | "createdAt">) => {
    if (owner.userId !== self.userId) return;
    notices.push({ ...notice, id: nextId("notice"), createdAt: stamp() });
  };

  /** Lowest floor, smallest free slot; a full building gets the next floor. */
  const freeSlot = () => {
    for (let floor = FIRST_STUDIO_FLOOR; floor <= floors; floor++) {
      for (let slot = 1; slot <= SLOTS_PER_FLOOR; slot++) {
        if (!studios.some((s) => s.floor === floor && s.slot === slot)) return { floor, slot };
      }
    }
    floors += 1;
    return { floor: floors, slot: 1 };
  };

  const asAdmin = (resolver: Parameters<typeof http.get>[1]): Parameters<typeof http.get>[1] =>
    (info) => (isAdmin() ? resolver(info) : fail(403, "COM-403"));

  const door = { plateColor: null as components["schemas"]["MyStudio"]["plateColor"], doorIntro: "" };
  let photo: ArrayBuffer | null = null;
  let photoSequence = myStudio()?.doorPhotoVersion ?? 0;
  let regulars = [...(options.regulars ?? [])];
  const regularResponse = () => ({ max: 50, regulars });
  const ownerResponse = () => { const s = myStudio(); return s && { design: "default", id: s.id, name: s.name, intro: s.intro, floor: s.floor, slot: s.slot, locked: s.locked, ...door, doorPhotoVersion: s.doorPhotoVersion ?? 0 }; };
  const handlers: HttpHandler[] = [
    http.put("*/api/me/studio/door-photo", async ({ request }) => {
      if (!myStudio()) return fail(409, "STU-013");
      if (request.headers.get("Content-Type") !== "image/png") return fail(400, "STU-016");
      const next = await request.arrayBuffer(); if (next.byteLength > 16384) return fail(400, "STU-017");
      const bytes = new Uint8Array(next);
      if (next.byteLength < 24 || bytes[0] !== 137 || bytes[1] !== 80 || bytes[2] !== 78 || bytes[3] !== 71 || new DataView(next).getUint32(16) !== 20 || new DataView(next).getUint32(20) !== 20) return fail(400, "STU-016");
      photo = next; myStudio()!.doorPhotoVersion = ++photoSequence; calls.push("door photo"); return HttpResponse.json({ version: myStudio()!.doorPhotoVersion });
    }),
    http.delete("*/api/me/studio/door-photo", () => { if (!myStudio()) return fail(409, "STU-013"); photo = null; myStudio()!.doorPhotoVersion = 0; calls.push("door photo delete"); return noContent(); }),
    http.get("*/api/studios/:id/door-photo", ({ params, request }) => { if (params.id !== myStudio()?.id || !photo && myStudio()?.doorPhotoVersion) return; return photo && (myStudio()?.doorPhotoVersion ?? 0) > 0 && new URL(request.url).searchParams.get("v") === String(myStudio()?.doorPhotoVersion) ? new HttpResponse(photo, { headers: { "Content-Type": "image/png" } }) : fail(404, "COM-404"); }),
    http.put("*/api/me/studio/door-plate", async ({ request }) => {
      if (!myStudio()) return fail(409, "STU-013"); const { color } = await jsonBody(request);
      if (color !== null && !["VIOLET","MINT","AMBER","PINK","SKY","ORANGE","LEAF","BONE"].includes(String(color))) return fail(400, "COM-400");
      door.plateColor = color as typeof door.plateColor; calls.push(`door plate ${color}`); return HttpResponse.json(ownerResponse());
    }),
    http.put("*/api/me/studio/door-intro", async ({ request }) => {
      if (!myStudio()) return fail(409, "STU-013"); const { intro } = await jsonBody(request); const value = text(intro).normalize("NFC").replace(/[\r\n]+/gu, " ").trim();
      if ([...value].length > 80) return fail(400, "STU-015"); door.doorIntro = value; calls.push("door intro"); return HttpResponse.json(ownerResponse());
    }),
    http.get("*/api/me/studio/regulars", () => myStudio() ? HttpResponse.json(regularResponse()) : fail(409, "STU-013")),
    http.post("*/api/me/studio/regulars", async ({ request }) => {
      if (!myStudio()) return fail(409, "STU-013"); const body = await jsonBody(request);
      if ((typeof body.nickname === "string") === (typeof body.userId === "string")) return fail(400, "STU-023");
      const member = [self, ...(options.members ?? [])].find((p) => body.userId ? p.userId === body.userId : `${p.name}#${p.tag}` === text(body.nickname).normalize("NFC"));
      if (!member) return fail(404, "STU-022"); if (member.userId === self.userId) return fail(400, "STU-021");
      if (!regulars.some((p) => p.userId === member.userId)) { if (regulars.length >= 50) return fail(409, "STU-020"); regulars.push({ userId: member.userId, name: member.name!, tag: member.tag!, addedAt: stamp() }); }
      calls.push(`regular add ${member.userId}`); return HttpResponse.json(regularResponse());
    }),
    http.delete("*/api/me/studio/regulars/:id", ({ params }) => { if (!myStudio()) return fail(409, "STU-013"); regulars = regulars.filter((p) => p.userId !== params.id); calls.push(`regular remove ${params.id}`); return noContent(); }),
    doorPhotoMockHandler,
    http.get("*/api/studios/:id", ({ params }) => {
      const studio = PUBLIC_STUDIOS.find((s) => s.id === params.id) ?? studios.find((s) => s.id === params.id);
      if (!studio) return fail(404, "COM-404");
      return HttpResponse.json<StudioInfo>({ design: "default", viewerIsRegular: false, ...(studio.id === myStudio()?.id ? door : { plateColor: null, doorIntro: "" }), doorPhotoVersion: studio.doorPhotoVersion ?? 0, id: studio.id, kind: "kind" in studio ? studio.kind : "ALLOCATED", name: studio.name, floorNumber: studio.floor, slot: studio.slot, locked: studio.locked, owner: studio.owner ? { name: studio.owner.name, tag: studio.owner.tag } : null });
    }),
    http.get("*/api/me/studio", () => {
      const studio = myStudio();
      const application = myApplication();
      return HttpResponse.json({
        studio: studio && {
          design: "default",
          id: studio.id,
          name: studio.name,
          intro: studio.intro,
          floor: studio.floor,
          slot: studio.slot,
          locked: studio.locked,
          ...door, doorPhotoVersion: studio.doorPhotoVersion ?? 0,
        },
        application: application && {
          id: application.id,
          name: application.name,
          intro: application.intro,
          status: application.status,
          submittedAt: application.submittedAt,
        },
        notices,
      });
    }),

    http.post("*/api/studio-applications", async ({ request }) => {
      const body = await jsonBody(request);
      const name = checkStudioName(text(body.name));
      if (!name.ok) return fail(400, "STU-009");
      const intro = checkIntro(text(body.intro));
      if (!intro.ok) return fail(400, "STU-010");
      if (myStudio() || myApplication()) return fail(409, "STU-008");
      const application: Application = {
        id: nextId("application"),
        applicant: self,
        name: name.value,
        intro: intro.value,
        status: "PENDING",
        submittedAt: stamp(),
      };
      applications.push(application);
      return HttpResponse.json({ id: application.id }, { status: 201 });
    }),

    http.post("*/api/me/studio/notices/:id/ack", ({ params }) => {
      calls.push(`ack ${String(params.id)}`);
      const id = String(params.id);
      if (!ackedNotices.has(id) && !notices.some((n) => n.id === id)) return fail(404, "COM-404");
      ackedNotices.add(id);
      notices = notices.filter((n) => n.id !== id);
      return noContent();
    }),

    http.put("*/api/me/studio/name", async ({ request }) => {
      const studio = myStudio();
      if (!studio) return fail(403, "STU-012");
      const name = checkStudioName(text((await jsonBody(request)).name));
      if (!name.ok) return fail(400, "STU-009");
      studio.name = name.value;
      return HttpResponse.json(ownerResponse());
    }),

    http.put("*/api/me/studio/lock", async ({ request }) => {
      const studio = myStudio();
      if (!studio) return fail(403, "STU-012");
      if (!checkPassword(text((await jsonBody(request)).password)).ok) return fail(400, "STU-011");
      studio.locked = true;
      return noContent();
    }),

    http.delete("*/api/me/studio/lock", () => {
      const studio = myStudio();
      if (!studio) return fail(403, "STU-012");
      studio.locked = false;
      return noContent();
    }),

    http.post("*/api/me/studio/return", () => {
      const studio = myStudio();
      if (!studio) return fail(403, "STU-012");
      studios.splice(studios.indexOf(studio), 1);
      endedStudios.add(studio.id);
      return noContent();
    }),

    http.get(
      "*/api/admin/studio-applications",
      asAdmin(() =>
        HttpResponse.json(applications.map(({ id, applicant, name, intro, submittedAt }) => ({ id, applicant, name, intro, submittedAt }))),
      ),
    ),

    http.post(
      "*/api/admin/studio-applications/:id/approve",
      asAdmin(({ params }) => {
        const application = applications.find((a) => a.id === params.id);
        if (!application) return unknownOr409(decidedApplications, params.id);
        applications.splice(applications.indexOf(application), 1);
        decidedApplications.add(application.id);
        const { floor, slot } = freeSlot();
        const studio: Allocated = {
          id: nextId("studio"),
          name: application.name,
          intro: application.intro,
          floor,
          slot,
          owner: application.applicant,
          locked: false,
          allocatedAt: stamp(),
        };
        studios.push(studio);
        notify(studio.owner, { kind: "APPROVED", studioName: studio.name, reason: null, floor, slot });
        return HttpResponse.json({ studioId: studio.id, floor, slot });
      }),
    ),

    http.post(
      "*/api/admin/studio-applications/:id/reject",
      asAdmin(async ({ params, request }) => {
        const reason = checkReason(text((await jsonBody(request)).reason));
        if (!reason.ok) return fail(400, "STU-014");
        const application = applications.find((a) => a.id === params.id);
        if (!application) return unknownOr409(decidedApplications, params.id);
        applications.splice(applications.indexOf(application), 1);
        decidedApplications.add(application.id);
        notify(application.applicant, {
          kind: "REJECTED",
          studioName: application.name,
          reason: reason.value,
          floor: null,
          slot: null,
        });
        return noContent();
      }),
    ),

    http.get(
      "*/api/admin/studios",
      asAdmin(() =>
        HttpResponse.json([
          ...PUBLIC_STUDIOS,
          ...[...studios]
            .sort((a, b) => a.floor - b.floor || a.slot - b.slot)
            .map(({ id, floor, slot, name, owner, locked, allocatedAt, doorPhotoVersion }) => ({
              id,
              kind: "ALLOCATED",
              floor,
              slot,
              name,
              owner,
              locked,
              allocatedAt,
              doorPhotoVersion: doorPhotoVersion ?? 0,
              design: "default",
              announcementCount: 0,
            })),
        ]),
      ),
    ),

    http.get("*/api/studios/:id/door-photo", ({ params, request }) => {
      const studio = studios.find(s => s.id === params.id);
      if (!studio?.doorPhotoVersion || Number(new URL(request.url).searchParams.get("v")) !== studio.doorPhotoVersion) return fail(404, "COM-404");
      const bytes = Uint8Array.from(atob("iVBORw0KGgoAAAANSUhEUgAAABQAAAAUCAIAAAAC64paAAABqUlEQVR4nIWTwUsCQRTGP2OpsNkyiaUsJEpKRCSiS+HBQwQJ3iNCOkVdoj+hW7fo1Dns1qFjh04dxJOEJylYRES3EpF1XRaJETpMjds4W+/03rz3++ab2VlfcfcUssirWQB680naZTHyR+/fkMNsWwARLRXRUl6wIiWT3Vw/Y6+GKnzx1Vi6vYsJk77hM/cmrPhBVVikM7MAbm7OHvGyorc8bQf3LC+fh4dXaSvOSxHuZ2wABg168Zupa09Y9RssMWhQKrGccPgVijDRk91mgJdSnk5SEc6r2fqY8xaqzBlLpLTu5qUSES01wkkA1dFj1W/YkTwAUlp3W3CHYinMuWi764QA2GvPgoXm+6eQgH1n/p7YedLJcxA/K1vV4KK5+BaqqJqpm1vttlmq0XIvSgjB8AtTLOW+tr2fMHu0DMAMRHMOxp+PABRIHQAUEPIzfDntBOwHVuhaGABqMwBazZWasvE9ReoAtuyFgQSzvXNxwrJYY0pwMYB/QuAHtsvzHUElTIsCX/htQfK2y/MdLhSmxeEBLiH5Jd1GYo2p4f057wm7JciHvPsF3qWpYb81NnsAAAAASUVORK5CYII="), c => c.charCodeAt(0));
      return new HttpResponse(bytes, { headers: { "Content-Type": "image/png" } });
    }),

    http.delete("*/api/admin/studios/:id/door-photo", asAdmin(({ params }) => {
      const studio = studios.find(s => s.id === params.id);
      if (!studio) return fail(404, "COM-404");
      calls.push(`remove-photo ${studio.id}`);
      studio.doorPhotoVersion = 0;
      for (const report of options.reports ?? []) {
        if (report.subject.studioId === studio.id) report.subject.currentPhotoVersion = 0;
      }
      return noContent();
    })),

    http.post(
      "*/api/admin/studios/:id/revoke",
      asAdmin(async ({ params, request }) => {
        const reason = checkReason(text((await jsonBody(request)).reason));
        if (!reason.ok) return fail(400, "STU-014");
        if (PUBLIC_STUDIOS.some((s) => s.id === params.id)) return fail(409, "STU-013");
        const studio = studios.find((s) => s.id === params.id);
        if (!studio) return unknownOr409(endedStudios, params.id);
        studios.splice(studios.indexOf(studio), 1);
        endedStudios.add(studio.id);
        notify(studio.owner, {
          kind: "REVOKED",
          studioName: studio.name,
          reason: reason.value,
          floor: studio.floor,
          slot: studio.slot,
        });
        return noContent();
      }),
    ),

    http.get(
      "*/api/admin/reports",
      asAdmin(({ request }) => {
        if (options.reports === undefined) return fail(404, "COM-404");
        const url = new URL(request.url);
        const limit = Number(url.searchParams.get("limit") ?? 20);
        const start = Number(url.searchParams.get("cursor") ?? 0);
        const items = options.reports.slice(start, start + limit);
        const next = start + limit < options.reports.length ? String(start + limit) : null;
        return HttpResponse.json({ items, nextCursor: next });
      }),
    ),
  ];

  return {
    handlers,
    get calls() {
      return calls;
    },
  };
}
