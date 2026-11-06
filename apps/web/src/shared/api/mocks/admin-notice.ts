import { http, HttpResponse } from "msw";

import type { components } from "@/shared/api/http";
import {
  NOTICE_BODY_MAX,
  NOTICE_TITLE_MAX,
  normalizeNoticeBody,
  normalizeNoticeTitle,
  validNoticeText,
} from "@/shared/lib/bulletin";

import { errorBody } from "./identity";

type AdminNotice = components["schemas"]["AdminNotice"];
export function createAdminNoticeMock(
  options: {
    notices?: AdminNotice[];
    isAdmin?: () => boolean;
    author?: components["schemas"]["NoticeAuthor"];
  } = {},
) {
  let notices = structuredClone(options.notices ?? []);
  let sequence = 0;
  const denied = () => (options.isAdmin?.() === false ? fail(403, "COM-403") : null);
  const stamp = () => new Date(Date.UTC(2026, 10, 6, 12, 0, ++sequence)).toISOString();
  async function input(request: Request) {
    const raw: unknown = await request.json().catch(() => null);
    const data = raw as Partial<components["schemas"]["NoticeRequest"]> | null;
    const title = normalizeNoticeTitle(typeof data?.title === "string" ? data.title : "");
    const body = normalizeNoticeBody(typeof data?.body === "string" ? data.body : "");
    if (!validNoticeText(title, NOTICE_TITLE_MAX)) return fail(400, "BLT-001");
    if (!validNoticeText(body, NOTICE_BODY_MAX)) return fail(400, "BLT-002");
    if (typeof data?.pinned !== "boolean") return fail(400, "COM-400");
    return { title, body, pinned: data.pinned };
  }
  const handlers = [
    http.get(
      "*/api/admin/notices",
      () =>
        denied() ??
        HttpResponse.json(
          [...notices].sort(
            (a, b) =>
              Number(b.pinned) - Number(a.pinned) || b.createdAt.localeCompare(a.createdAt) || b.id.localeCompare(a.id),
          ),
        ),
    ),
    http.post("*/api/admin/notices", async ({ request }) => {
      const auth = denied();
      if (auth) return auth;
      const data = await input(request);
      if (data instanceof Response) return data;
      const now = stamp();
      const notice: AdminNotice = {
        ...data,
        id: `notice-${sequence}`,
        createdAt: now,
        updatedAt: now,
        author: options.author ?? { name: "관리자", tag: "0001" },
      };
      notices.push(notice);
      return HttpResponse.json(notice, { status: 201 });
    }),
    http.put("*/api/admin/notices/:id", async ({ request, params }) => {
      const auth = denied();
      if (auth) return auth;
      const notice = notices.find((n) => n.id === params.id);
      if (!notice) return fail(404, "COM-404");
      const data = await input(request);
      if (data instanceof Response) return data;
      Object.assign(notice, data, { updatedAt: stamp() });
      return HttpResponse.json(notice);
    }),
    http.delete("*/api/admin/notices/:id", ({ params }) => {
      const auth = denied();
      if (auth) return auth;
      if (!notices.some((n) => n.id === params.id)) return fail(404, "COM-404");
      notices = notices.filter((n) => n.id !== params.id);
      return new HttpResponse(null, { status: 204 });
    }),
  ];
  return { handlers, items: () => structuredClone(notices) };
}
function fail(status: number, code: string) {
  return HttpResponse.json(errorBody(code), { status });
}
