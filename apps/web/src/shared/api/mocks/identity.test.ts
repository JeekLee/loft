// @vitest-environment jsdom
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import { http } from "@/shared/api/http";

import { createIdentityMock, mockViewers } from "./identity";

const server = setupServer();

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

function use(options: Parameters<typeof createIdentityMock>[0]) {
  const mock = createIdentityMock(options);
  server.use(...mock.handlers);
  return mock;
}

describe("identity MSW handlers (REST contract)", () => {
  it("GET /api/me → 200 Viewer", async () => {
    const viewer = mockViewers.onboarded();
    use({ viewer });

    await expect(http.get("/api/me")).resolves.toEqual(viewer);
  });

  it("GET /api/me → 401 COM-401 when logged out", async () => {
    use({ viewer: null });

    await expect(http.get("/api/me")).rejects.toMatchObject({ status: 401, code: "COM-401" });
  });

  it("PUT /api/me/nickname → 200 Viewer with the assigned tag", async () => {
    const mock = use({ viewer: mockViewers.pendingOnboarding(), nextTag: "0420" });

    const viewer = await http.put("/api/me/nickname", { name: "  루  나 " });

    expect(viewer).toMatchObject({ nickname: { name: "루 나", tag: "0420", display: "루 나#0420" } });
    expect(mock.viewer).toEqual(viewer);
  });

  it("PUT /api/me/nickname keeps the existing tag on rename", async () => {
    use({ viewer: mockViewers.onboarded({ name: "루나", tag: "0007" }), nextTag: "9999" });

    await expect(http.put("/api/me/nickname", { name: "별" + "빛" })).resolves.toMatchObject({
      nickname: { name: "별빛", tag: "0007", display: "별빛#0007" },
    });
  });

  it.each(["a", "가나다라마바사아자차카타파", "루나!", "🙂🙂"])("PUT /api/me/nickname %j → 400 IDN-001", async (name) => {
    use({ viewer: mockViewers.pendingOnboarding() });

    await expect(http.put("/api/me/nickname", { name })).rejects.toMatchObject({ status: 400, code: "IDN-001" });
  });

  it("PUT /api/me/nickname without a name → 400 COM-400 (the server's @NotNull)", async () => {
    use({ viewer: mockViewers.pendingOnboarding() });

    await expect(http.put("/api/me/nickname", {})).rejects.toMatchObject({ status: 400, code: "COM-400" });
  });

  it.each(["Admin", "관 리 자", "LOFT"])("PUT /api/me/nickname %j → 400 IDN-002", async (name) => {
    use({ viewer: mockViewers.pendingOnboarding() });

    await expect(http.put("/api/me/nickname", { name })).rejects.toMatchObject({ status: 400, code: "IDN-002" });
  });

  it("PUT /api/me/nickname → 409 IDN-003 when every tag of the name is taken", async () => {
    use({ viewer: mockViewers.pendingOnboarding(), exhaustedNames: ["루나"] });

    await expect(http.put("/api/me/nickname", { name: "루나" })).rejects.toMatchObject({ status: 409, code: "IDN-003" });
  });

  it("PUT /api/me/nickname → 401 when logged out", async () => {
    use({ viewer: null });

    await expect(http.put("/api/me/nickname", { name: "루나" })).rejects.toMatchObject({ status: 401, code: "COM-401" });
  });

  it("DELETE /api/me → 204 and the session is gone", async () => {
    const mock = use({ viewer: mockViewers.onboarded() });

    await expect(http.delete("/api/me")).resolves.toBeUndefined();
    expect(mock.viewer).toBeNull();
    await expect(http.get("/api/me")).rejects.toMatchObject({ status: 401 });
  });

  it("DELETE /api/me → 401 when logged out", async () => {
    use({ viewer: null });

    await expect(http.delete("/api/me")).rejects.toMatchObject({ status: 401, code: "COM-401" });
  });

  it("POST /api/logout → 204 and the session is gone", async () => {
    const mock = use({ viewer: mockViewers.onboarded() });

    await expect(http.post("/api/logout")).resolves.toBeUndefined();
    expect(mock.viewer).toBeNull();
  });

  it("GET /oauth2/authorization/google → 302 to Google", async () => {
    use({ viewer: null });

    const response = await fetch(new URL("/oauth2/authorization/google", location.origin), { redirect: "manual" });

    expect(response.status).toBe(302);
    expect(response.headers.get("Location")).toMatch(/^https:\/\/accounts\.google\.com\//);
  });

  it("rejects an unsafe request without the CSRF header when csrfToken is set", async () => {
    use({ viewer: mockViewers.onboarded(), csrfToken: "tok" });

    await expect(http.post("/api/logout")).rejects.toMatchObject({ status: 403, code: "COM-403" });

    document.cookie = "XSRF-TOKEN=tok; path=/";
    await expect(http.post("/api/logout")).resolves.toBeUndefined();
    document.cookie = "XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/";
  });
});
