// @vitest-environment jsdom
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import { isApiError } from "@/shared/api/http";
import { moderationApi } from "@/shared/api/moderation";

import { createModerationMock, type ModerationMockOptions } from "./moderation";

const server = setupServer();

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

function use(options: ModerationMockOptions = {}) {
  const mock = createModerationMock({ selfUserId: "me", people: { sol: { name: "솔", tag: "1111" } }, ...options });
  server.use(...mock.handlers);
  return mock;
}

const codeOf = async (promise: Promise<unknown>) => {
  try {
    await promise;
    return "ok";
  } catch (error) {
    return isApiError(error) ? `${error.status} ${error.code}` : String(error);
  }
};

describe("moderation mock + api", () => {
  it("blocks idempotently, lists newest first and unblocks", async () => {
    use();
    expect(await moderationApi.blocks()).toEqual([]);
    expect(await codeOf(moderationApi.block("sol"))).toBe("ok");
    expect(await codeOf(moderationApi.block("sol"))).toBe("ok");
    expect(await moderationApi.blocks()).toEqual([{ userId: "sol", name: "솔", tag: "1111", blockedAt: "2026-11-05T00:00:00Z" }]);
    expect(await codeOf(moderationApi.unblock("sol"))).toBe("ok");
    expect(await codeOf(moderationApi.unblock("sol"))).toBe("ok");
    expect(await moderationApi.blocks()).toEqual([]);
  });

  it("refuses self, unknown people and scripted rate limits", async () => {
    use({ failures: { block: [{ status: 429, code: "COM-429", retryAfterSeconds: 3 }] } });
    try {
      await moderationApi.block("sol");
      expect.unreachable();
    } catch (error) {
      expect(isApiError(error, 429) && error.retryAfterMs).toBe(3000);
    }
    expect(await codeOf(moderationApi.block("me"))).toBe("400 MOD-001");
    expect(await codeOf(moderationApi.block("ghost"))).toBe("404 MOD-002");
  });

  it("files reports and checks the detail rules", async () => {
    const mock = use();
    expect(await codeOf(moderationApi.report({ targetUserId: "sol", reason: "OTHER", detail: " " }))).toBe("400 MOD-005");
    expect(await codeOf(moderationApi.report({ targetUserId: "sol", reason: "SPAM", detail: "x".repeat(501) }))).toBe(
      "400 MOD-006",
    );
    expect(await codeOf(moderationApi.report({ targetUserId: "ghost", reason: "SPAM" }))).toBe("404 MOD-002");
    expect(await moderationApi.report({ targetUserId: "sol", reason: "SPAM" })).toEqual({ id: "report-1" });
    expect(mock.reports).toEqual([{ targetUserId: "sol", reason: "SPAM" }]);
  });
});
