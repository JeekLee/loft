import { http, HttpResponse, type HttpHandler } from "msw";

/**
 * Test-only MSW handlers for the M1 identity REST contract
 * (docs/superpowers/plans/2026-11-04-m1-identity.md "REST 계약"). Never imported by app code,
 * so MSW stays out of the production bundle (lint forbids `msw` outside tests and this folder).
 */

/** Same shape as `Viewer` (`@/entities/viewer`); shared can't import entities, a type test keeps them equal. */
export type MockViewer = {
  id: string;
  email: string;
  role: "USER" | "ADMIN";
  nickname: { name: string; tag: string; display: string } | null;
};

const nickname = (name: string, tag: string) => ({ name, tag, display: `${name}#${tag}` });

export const mockViewers = {
  onboarded: ({ name = "루나", tag = "1234" }: { name?: string; tag?: string } = {}): MockViewer => ({
    id: "0190f5a2-7b3c-7def-8000-000000000001",
    email: "luna@example.com",
    role: "USER",
    nickname: nickname(name, tag),
  }),
  pendingOnboarding: (): MockViewer => ({
    id: "0190f5a2-7b3c-7def-8000-000000000002",
    email: "new@example.com",
    role: "USER",
    nickname: null,
  }),
  admin: (): MockViewer => ({
    id: "0190f5a2-7b3c-7def-8000-000000000003",
    email: "admin@example.com",
    role: "ADMIN",
    nickname: nickname("지크", "0001"),
  }),
};

type Method = "get" | "put" | "post" | "delete";

export function errorBody(code: string, message = code) {
  return { code, message, timestamp: "2026-11-04T00:00:00Z" };
}

/** One-off error handler for `server.use(...)`, e.g. `mockErrorResponse("get", "/api/me", 500, "COM-500")`. */
export function mockErrorResponse(method: Method, path: string, status: number, code: string): HttpHandler {
  return http[method](`*${path}`, () => HttpResponse.json(errorBody(code), { status }));
}

const RESERVED = new Set(["admin", "administrator", "loft", "system", "관리자", "운영자", "시스템"]);
const ALLOWED = /^[가-힣A-Za-z0-9_ ]+$/u;

/** Nickname rules of the plan ("닉네임 규칙"), close enough for UI tests; the server is the authority. */
export function validateNickname(raw: unknown): { name: string } | { code: "IDN-001" | "IDN-002" } {
  if (typeof raw !== "string") return { code: "IDN-001" };
  const name = raw.normalize("NFC").trim().replace(/\s+/gu, " ");
  const length = [...name].length;
  if (length < 2 || length > 12 || !ALLOWED.test(name)) return { code: "IDN-001" };
  if (RESERVED.has(name.replace(/ /gu, "").toLowerCase())) return { code: "IDN-002" };
  return { name };
}

export type IdentityMockOptions = {
  /** Session's user; `null` = logged out. Default: an onboarded viewer. */
  viewer?: MockViewer | null;
  /** Tag the "server" assigns to a first nickname. Default `"1234"`. A rename keeps the current tag. */
  nextTag?: string;
  /** Names (compared case-insensitively) whose 10,000 tags are all taken → 409 `IDN-003`. */
  exhaustedNames?: readonly string[];
  /** When set, unsafe methods without `X-XSRF-TOKEN: <csrfToken>` get 403 `COM-403`. */
  csrfToken?: string;
};

export type IdentityMock = {
  handlers: HttpHandler[];
  /** Current session's user (changes on nickname, logout, delete). */
  readonly viewer: MockViewer | null;
  setViewer(viewer: MockViewer | null): void;
};

/** Stateful fake of the identity endpoints: `server.use(...createIdentityMock({ viewer }).handlers)`. */
export function createIdentityMock(options: IdentityMockOptions = {}): IdentityMock {
  let viewer: MockViewer | null = options.viewer === undefined ? mockViewers.onboarded() : options.viewer;
  const nextTag = options.nextTag ?? "1234";
  const exhausted = new Set((options.exhaustedNames ?? []).map((name) => name.toLowerCase()));

  const unauthenticated = () => HttpResponse.json(errorBody("COM-401"), { status: 401 });
  const csrfRejected = (request: Request) =>
    options.csrfToken !== undefined && request.headers.get("X-XSRF-TOKEN") !== options.csrfToken
      ? HttpResponse.json(errorBody("COM-403"), { status: 403 })
      : null;

  const handlers: HttpHandler[] = [
    http.get("*/api/me", () => (viewer ? HttpResponse.json(viewer) : unauthenticated())),

    http.put("*/api/me/nickname", async ({ request }) => {
      const rejected = csrfRejected(request);
      if (rejected) return rejected;
      if (!viewer) return unauthenticated();
      const body = (await request.json().catch(() => null)) as { name?: unknown } | null;
      const result = validateNickname(body?.name);
      if ("code" in result) return HttpResponse.json(errorBody(result.code), { status: 400 });
      if (exhausted.has(result.name.toLowerCase())) {
        return HttpResponse.json(errorBody("IDN-003"), { status: 409 });
      }
      viewer = { ...viewer, nickname: nickname(result.name, viewer.nickname?.tag ?? nextTag) };
      return HttpResponse.json(viewer);
    }),

    http.delete("*/api/me", ({ request }) => {
      const rejected = csrfRejected(request);
      if (rejected) return rejected;
      if (!viewer) return unauthenticated();
      viewer = null;
      return new HttpResponse(null, { status: 204 });
    }),

    http.post("*/api/logout", ({ request }) => {
      const rejected = csrfRejected(request);
      if (rejected) return rejected;
      viewer = null;
      return new HttpResponse(null, { status: 204 });
    }),

    http.get(
      "*/oauth2/authorization/google",
      () =>
        new HttpResponse(null, {
          status: 302,
          headers: { Location: "https://accounts.google.com/o/oauth2/v2/auth?client_id=mock" },
        }),
    ),
  ];

  return {
    handlers,
    get viewer() {
      return viewer;
    },
    setViewer(next) {
      viewer = next;
    },
  };
}
