// @vitest-environment jsdom
import { http as mswHttp, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import { ApiError } from "@/shared/api/http";
import { createVoiceTokenMock } from "@/shared/api/mocks";

import { fetchVoiceToken } from "./voice-token";

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  server.resetHandlers();
  document.cookie = "XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT";
});
afterAll(() => server.close());

describe("fetchVoiceToken", () => {
  it("posts with the CSRF header and returns { token, url }", async () => {
    document.cookie = "XSRF-TOKEN=csrf-1";
    const mock = createVoiceTokenMock({ csrfToken: "csrf-1", token: "lk-token", url: "wss://lk.example" });
    server.use(...mock.handlers);
    await expect(fetchVoiceToken()).resolves.toEqual({ token: "lk-token", url: "wss://lk.example" });
    expect(mock.calls).toBe(1);
  });

  it.each([
    [401, "COM-401"],
    [403, "IDN-004"],
    [404, "COM-404"],
    [500, "COM-500"],
  ])("rejects a %i as ApiError %s", async (status, code) => {
    server.use(...createVoiceTokenMock({ failures: [{ status, code }] }).handlers);
    await expect(fetchVoiceToken()).rejects.toMatchObject({ status, code });
  });

  it("carries Retry-After on a 429", async () => {
    server.use(...createVoiceTokenMock({ failures: [{ status: 429, code: "COM-429", retryAfterSeconds: 12 }] }).handlers);
    const error = await fetchVoiceToken().catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 429, code: "COM-429", retryAfterMs: 12_000 });
  });

  describe("a CSRF 403 (COM-403: XSRF-TOKEN missing or rotated, M3 final review M7)", () => {
    /** `GET /api/me` re-plants the cookie like the server (its CSRF token is loaded on every request). */
    const viewerRefresh = () => {
      let calls = 0;
      const handler = mswHttp.get("/api/me", () => {
        calls += 1;
        document.cookie = "XSRF-TOKEN=csrf-fresh";
        return HttpResponse.json({}, { status: 200 });
      });
      return {
        handler,
        get calls() {
          return calls;
        },
      };
    };

    it("refreshes the cookie with GET /api/me and retries once", async () => {
      const mock = createVoiceTokenMock({ csrfToken: "csrf-fresh", token: "lk-token", url: "wss://lk.example" });
      const me = viewerRefresh();
      server.use(...mock.handlers, me.handler);

      await expect(fetchVoiceToken()).resolves.toEqual({ token: "lk-token", url: "wss://lk.example" });
      expect(mock.calls).toBe(2);
      expect(me.calls).toBe(1);
    });

    it("gives up after the one retry with the second 403", async () => {
      const mock = createVoiceTokenMock({ csrfToken: "never-matches" });
      const me = viewerRefresh();
      server.use(...mock.handlers, me.handler);

      await expect(fetchVoiceToken()).rejects.toMatchObject({ status: 403, code: "COM-403" });
      expect(mock.calls).toBe(2);
      expect(me.calls).toBe(1);
    });

    it("does not retry a 403 that is not about CSRF (IDN-004: onboarding incomplete)", async () => {
      const mock = createVoiceTokenMock({ failures: [{ status: 403, code: "IDN-004" }] });
      const me = viewerRefresh();
      server.use(...mock.handlers, me.handler);

      await expect(fetchVoiceToken()).rejects.toMatchObject({ status: 403, code: "IDN-004" });
      expect(mock.calls).toBe(1);
      expect(me.calls).toBe(0);
    });
  });
});
