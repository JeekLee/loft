import { http, HttpResponse, type HttpHandler } from "msw";

import { checkNickname } from "@/shared/lib/nickname";

import type { components } from "@/shared/api/http";

/**
 * Test-only MSW handlers for the M1 identity REST contract
 * (docs/superpowers/plans/2026-11-04-m1-identity.md "REST 계약"). Never imported by app code,
 * so MSW stays out of the production bundle (lint forbids `msw` outside tests and this folder).
 */

/** The generated `Viewer` of the OpenAPI document, the same type as `Viewer` (`@/entities/viewer`). */
export type MockViewer = components["schemas"]["Viewer"];

const nickname = (name: string, tag: string) => ({ name, tag, display: `${name}#${tag}` });

/** The art track's avatar manifest, read from the file the app serves (never hand-copied, W4 review). */
const manifestRaw = Object.values(
  import.meta.glob<string>("../../../../public/assets/art/avatar/avatar-manifest.json", {
    query: "?raw",
    import: "default",
    eager: true,
  }),
)[0];
if (manifestRaw === undefined) throw new Error("avatar-manifest.json not found");
export const mockAvatarManifestJson = JSON.parse(manifestRaw) as Record<string, unknown>;
const manifest = mockAvatarManifestJson as unknown as {
  default: MockViewerAvatar;
  axes: { id: keyof MockViewerAvatar; options: { id: string }[] }[];
};

type MockViewerAvatar = components["schemas"]["ViewerAvatar"];

/** The manifest's `default` look. */
export const defaultMockAvatar = (): MockViewerAvatar => ({ ...manifest.default });
const defaultAvatar = defaultMockAvatar;

/** Like the server's `AvatarService`: every axis present (`COM-400`) and an option of that axis (`IDN-006`). */
export function validateAvatar(raw: unknown): { avatar: MockViewerAvatar } | { code: "COM-400" | "IDN-006" } {
  if (typeof raw !== "object" || raw === null) return { code: "COM-400" };
  const body = raw as Record<string, unknown>;
  const avatar: Record<string, string> = {};
  for (const axis of manifest.axes) {
    const id = body[axis.id];
    if (id === undefined || id === null) return { code: "COM-400" };
    if (typeof id !== "string" || !axis.options.some((o) => o.id === id)) return { code: "IDN-006" };
    avatar[axis.id] = id;
  }
  return { avatar: avatar as MockViewerAvatar };
}

export const mockViewers = {
  onboarded: ({ name = "루나", tag = "1234" }: { name?: string; tag?: string } = {}): MockViewer => ({
    id: "0190f5a2-7b3c-7def-8000-000000000001",
    email: "luna@example.com",
    role: "USER",
    nickname: nickname(name, tag),
    avatar: defaultAvatar(),
    onboarding: "COMPLETE",
  }),
  pendingOnboarding: (): MockViewer => ({
    id: "0190f5a2-7b3c-7def-8000-000000000002",
    email: "new@example.com",
    role: "USER",
    nickname: null,
    avatar: null,
    onboarding: "NICKNAME",
  }),
  /** Nickname set, avatar not yet (also every M1 user after W4: P10). */
  pendingAvatar: ({ name = "루나", tag = "1234" }: { name?: string; tag?: string } = {}): MockViewer => ({
    id: "0190f5a2-7b3c-7def-8000-000000000004",
    email: "avatar@example.com",
    role: "USER",
    nickname: nickname(name, tag),
    avatar: null,
    onboarding: "AVATAR",
  }),
  admin: (): MockViewer => ({
    id: "0190f5a2-7b3c-7def-8000-000000000003",
    email: "admin@example.com",
    role: "ADMIN",
    nickname: nickname("지크", "0001"),
    avatar: defaultAvatar(),
    onboarding: "COMPLETE",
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

/**
 * Nickname rules of the plan ("닉네임 규칙"), via the client mirror the forms use; the server is the authority.
 * No name at all is a malformed body (`COM-400`), like the server's `@NotNull`.
 */
export function validateNickname(raw: unknown): { name: string } | { code: "COM-400" | "IDN-001" | "IDN-002" } {
  if (raw === undefined || raw === null) return { code: "COM-400" };
  if (typeof raw !== "string") return { code: "IDN-001" };
  const result = checkNickname(raw);
  if (result.ok) return { name: result.name };
  return { code: result.issue === "reserved" ? "IDN-002" : "IDN-001" };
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
      viewer = {
        ...viewer,
        nickname: nickname(result.name, viewer.nickname?.tag ?? nextTag),
        // Like the server (M2 W4): onboarding is complete only once the avatar is set too.
        onboarding: viewer.avatar ? "COMPLETE" : "AVATAR",
      };
      return HttpResponse.json(viewer);
    }),

    http.put("*/api/me/avatar", async ({ request }) => {
      const rejected = csrfRejected(request);
      if (rejected) return rejected;
      if (!viewer) return unauthenticated();
      const result = validateAvatar(await request.json().catch(() => null));
      if ("code" in result) return HttpResponse.json(errorBody(result.code), { status: 400 });
      viewer = { ...viewer, avatar: result.avatar, onboarding: viewer.nickname ? "COMPLETE" : "NICKNAME" };
      return HttpResponse.json(viewer);
    }),

    // Tests have no static file server; the browser (dev mocks) gets the same file from Vite.
    http.get("*/assets/art/avatar/avatar-manifest.json", () => HttpResponse.json(mockAvatarManifestJson)),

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
