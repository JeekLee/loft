// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { ApiError } from "./errors";
import { http, readCookie } from "./client";

function jsonResponse(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

function lastInit(fetchMock: ReturnType<typeof vi.fn>): { url: string; init: RequestInit } {
  const call = fetchMock.mock.calls.at(-1);
  if (!call) throw new Error("fetch was not called");
  return { url: String(call[0]), init: call[1] as RequestInit };
}

function clearCookies() {
  for (const pair of document.cookie.split(";")) {
    const name = pair.split("=")[0]?.trim();
    if (name) document.cookie = `${name}=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/`;
  }
}

describe("http client", () => {
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    clearCookies();
    fetchMock = vi.fn(async () => jsonResponse(200, { ok: true }));
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(clearCookies);

  it("sends cookies with every request", async () => {
    await http.get("/api/me");

    const { url, init } = lastInit(fetchMock);
    expect(url).toBe(`${location.origin}/api/me`);
    expect(init.credentials).toBe("include");
  });

  it("copies the XSRF-TOKEN cookie into X-XSRF-TOKEN on unsafe methods", async () => {
    document.cookie = "XSRF-TOKEN=tok%2Ben; path=/";

    for (const send of [() => http.put("/api/me/nickname", { name: "루나" }), () => http.post("/api/logout"), () => http.delete("/api/me")]) {
      await send();
      expect(new Headers(lastInit(fetchMock).init.headers).get("X-XSRF-TOKEN")).toBe("tok+en");
    }
  });

  it("sends a malformed (not URI-encoded) XSRF-TOKEN cookie as is instead of throwing", async () => {
    document.cookie = "XSRF-TOKEN=tok%E0%A4%A; path=/";

    await http.post("/api/logout");

    expect(new Headers(lastInit(fetchMock).init.headers).get("X-XSRF-TOKEN")).toBe("tok%E0%A4%A");
  });

  it("does not send the CSRF header on GET", async () => {
    document.cookie = "XSRF-TOKEN=tok; path=/";

    await http.get("/api/me");

    expect(new Headers(lastInit(fetchMock).init.headers).has("X-XSRF-TOKEN")).toBe(false);
  });

  it("sends a JSON body", async () => {
    await http.put("/api/me/nickname", { name: "루나" });

    const { init } = lastInit(fetchMock);
    expect(init.method).toBe("PUT");
    expect(new Headers(init.headers).get("Content-Type")).toBe("application/json");
    expect(init.body).toBe(JSON.stringify({ name: "루나" }));
  });

  it("sends PATCH with a JSON body and the CSRF header", async () => {
    document.cookie = "XSRF-TOKEN=tok; path=/";
    await http.patch("/api/uploads/u1", { title: "곡" });

    const { init } = lastInit(fetchMock);
    expect(init.method).toBe("PATCH");
    expect(init.body).toBe(JSON.stringify({ title: "곡" }));
    expect(new Headers(init.headers).get("X-XSRF-TOKEN")).toBe("tok");
  });

  it("parses a JSON response", async () => {
    await expect(http.get("/api/me")).resolves.toEqual({ ok: true });
  });

  it("resolves 204 to undefined", async () => {
    fetchMock.mockResolvedValueOnce(new Response(null, { status: 204 }));

    await expect(http.post("/api/logout")).resolves.toBeUndefined();
  });

  it("turns a 401 ErrorResponse into ApiError{status, code}", async () => {
    fetchMock.mockResolvedValueOnce(
      jsonResponse(401, { code: "COM-401", message: "Authentication required", timestamp: "2026-11-04T00:00:00Z" }),
    );

    const error = await http.get("/api/me").catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 401, code: "COM-401" });
  });

  it("keeps the IDN code of a domain error", async () => {
    fetchMock.mockResolvedValueOnce(jsonResponse(409, { code: "IDN-003", message: "x", timestamp: "t" }));

    await expect(http.put("/api/me/nickname", { name: "루나" })).rejects.toMatchObject({ status: 409, code: "IDN-003" });
  });

  it("uses a null code when the error body is not an ErrorResponse", async () => {
    fetchMock.mockResolvedValueOnce(new Response("<html>Bad Gateway</html>", { status: 502 }));

    await expect(http.get("/api/me")).rejects.toMatchObject({ status: 502, code: null });
  });

  it("reads Retry-After (seconds) into retryAfterMs, null without it", async () => {
    fetchMock.mockResolvedValueOnce(
      new Response(JSON.stringify({ code: "COM-429", message: "x", timestamp: "t" }), {
        status: 429,
        headers: { "Content-Type": "application/json", "Retry-After": "7" },
      }),
    );
    await expect(http.post("/api/voice/token")).rejects.toMatchObject({ status: 429, code: "COM-429", retryAfterMs: 7000 });

    fetchMock.mockResolvedValueOnce(new Response("", { status: 429, headers: { "Retry-After": "soon" } }));
    await expect(http.post("/api/voice/token")).rejects.toMatchObject({ status: 429, retryAfterMs: null });
  });
});

describe("readCookie", () => {
  it("decodes a URI-encoded value", () => {
    expect(readCookie("XSRF-TOKEN", "a=1; XSRF-TOKEN=tok%2Ben")).toBe("tok+en");
  });

  it("falls back to the raw value when it is not valid URI encoding", () => {
    expect(readCookie("XSRF-TOKEN", "XSRF-TOKEN=%E0%A4%A")).toBe("%E0%A4%A");
  });

  it("returns null for a missing cookie", () => {
    expect(readCookie("XSRF-TOKEN", "a=1")).toBeNull();
  });
});

it("sends a processed PNG Blob unchanged with same-origin cookies and CSRF", async () => {
  const binary = new Blob([new Uint8Array([137,80,78,71])], { type: "image/png" });
  document.cookie = "XSRF-TOKEN=door-token; path=/";
  const fetchMock = vi.fn(async () => new Response(JSON.stringify({ version: 7 }), { status: 200 }));
  vi.stubGlobal("fetch", fetchMock);
  await expect(http.put("/api/me/studio/door-photo", undefined, { binary })).resolves.toEqual({ version: 7 });
  const { init } = lastInit(fetchMock);
  expect(init.body).toBe(binary);
  expect(init.credentials).toBe("include");
  expect(new Headers(init.headers).get("Content-Type")).toBe("image/png");
  expect(new Headers(init.headers).get("X-XSRF-TOKEN")).toBe("door-token");
  clearCookies();
});
