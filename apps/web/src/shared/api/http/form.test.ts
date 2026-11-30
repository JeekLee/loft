// @vitest-environment jsdom
import { http as mswHttp, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import { readMultipart } from "../mocks/multipart";
import { ApiError } from "./errors";
import { sendForm } from "./form";

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  server.resetHandlers();
  server.events.removeAllListeners();
  document.cookie = "XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/";
});
afterAll(() => server.close());

describe("sendForm", () => {
  it("recovers a pre-controller upload 401 and replays buffered files once with fresh CSRF", async () => {
    document.cookie = "XSRF-TOKEN=before; path=/";
    let fresh = false; let writes = 0; let refreshes = 0; const csrf: string[] = [];
    server.use(mswHttp.get("*/api/me", () => new HttpResponse(null, { status: 401 })), mswHttp.post("*/api/auth/refresh", () => {
      refreshes++; fresh = true; document.cookie = "XSRF-TOKEN=after; path=/"; return new HttpResponse(null, { status: 204 });
    }), mswHttp.post("*/api/uploads", async ({ request }) => {
      csrf.push(request.headers.get("X-XSRF-TOKEN") ?? "");
      if (!fresh) return HttpResponse.json({ code: "SEC-901" }, { status: 401, headers: { "X-Loft-Auth-Failure": "pre-controller" } });
      const parts = await readMultipart(request); expect(parts.get("title")).toMatchObject({ value: "buffered" });
      writes++; return HttpResponse.json({ id: "recovered" }, { status: 201 });
    }));
    const form = new FormData(); form.append("title", "buffered"); form.append("file", new Blob(["bytes"]), "song.mp3");
    await expect(sendForm("/api/uploads", form)).resolves.toEqual({ id: "recovered" });
    expect(refreshes).toBe(1); expect(writes).toBe(1); expect(csrf).toEqual(["before", "after"]);
  });

  it("an upload refresh outage stays retryable instead of emitting a final authentication 401", async () => {
    document.cookie = "XSRF-TOKEN=present; path=/";
    server.use(mswHttp.get("*/api/me", () => new HttpResponse(null, { status: 401 })), mswHttp.post("*/api/uploads", () => HttpResponse.json({ code: "SEC-903" }, { status: 401, headers: { "X-Loft-Auth-Failure": "pre-controller" } })),
      mswHttp.post("*/api/auth/refresh", () => new HttpResponse(null, { status: 503 })));
    const error = await sendForm("/api/uploads", new FormData()).catch((failure: unknown) => failure);
    expect(error).toMatchObject({ reason: "unavailable" }); expect(error).not.toBeInstanceOf(ApiError);
  });

  it("posts multipart form data with the CSRF header and reads the JSON reply", async () => {
    document.cookie = "XSRF-TOKEN=tok%2Ben; path=/";
    let seen: { csrf: string | null; title: string | null; file: string | null } | null = null;
    server.use(
      mswHttp.post("*/api/uploads", async ({ request }) => {
        const parts = await readMultipart(request);
        const title = parts.get("title");
        const file = parts.get("file");
        seen = {
          csrf: request.headers.get("X-XSRF-TOKEN"),
          title: title?.kind === "field" ? title.value : null,
          // jsdom's XHR keeps the part's type but not its name or bytes (the browser keeps all three).
          file: file?.kind === "file" ? file.type : null,
        };
        return HttpResponse.json({ id: "u1" }, { status: 201 });
      }),
    );
    const form = new FormData();
    form.append("file", new File([new Uint8Array([1, 2, 3])], "song.mp3", { type: "audio/mpeg" }));
    form.append("title", "곡");

    const result = await sendForm<{ id: string }>("/api/uploads", form);

    expect(result).toEqual({ id: "u1" });
    expect(seen).toEqual({ csrf: "tok+en", title: "곡", file: "audio/mpeg" });
  });

  it("throws an ApiError with the server's code (413 UPL-002)", async () => {
    server.use(
      mswHttp.post("*/api/uploads", () =>
        HttpResponse.json({ code: "UPL-002", message: "too big" }, { status: 413 }),
      ),
    );
    const error = await sendForm("/api/uploads", new FormData()).catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 413, code: "UPL-002" });
  });

  it("reads Retry-After on 429", async () => {
    server.use(
      mswHttp.post("*/api/uploads", () =>
        HttpResponse.json({ code: "COM-429", message: "slow" }, { status: 429, headers: { "Retry-After": "30" } }),
      ),
    );
    const error = await sendForm("/api/uploads", new FormData()).catch((e: unknown) => e);
    expect(error).toMatchObject({ status: 429, code: "COM-429", retryAfterMs: 30_000 });
  });

  it("uses the given method and returns undefined for 204", async () => {
    server.use(mswHttp.put("*/api/uploads/u1/cover", () => new HttpResponse(null, { status: 204 })));
    await expect(sendForm("/api/uploads/u1/cover", new FormData(), { method: "PUT" })).resolves.toBeUndefined();
  });

  it("reports upload progress as a fraction and ends at 1", async () => {
    server.use(mswHttp.get("*/api/me", () => new HttpResponse(null, { status: 401 })), mswHttp.post("*/api/uploads", () => HttpResponse.json({ id: "u1" }, { status: 201 })));
    const seen: number[] = [];
    const form = new FormData();
    form.append("file", new File([new Uint8Array(1024)], "song.mp3", { type: "audio/mpeg" }));
    await sendForm("/api/uploads", form, { onProgress: (fraction) => seen.push(fraction) });
    expect(seen.at(-1)).toBe(1);
    expect(seen.every((f) => f >= 0 && f <= 1)).toBe(true);
  });

  it("rejects with an AbortError when the signal aborts", async () => {
    // MSW's XHR interceptor ignores `xhr.abort()`: once the handler returns, it still plays the mocked response
    // (upload and response progress events) on the aborted request. So the handler holds its reply until the
    // abort has been asserted, and the test waits for MSW to finish that reply. Nothing outlives the test: with
    // a timer here instead, the reply could land after jsdom's teardown removed `ProgressEvent` (issue #552).
    let release!: () => void;
    const released = new Promise<void>((resolve) => (release = resolve));
    const replied = new Promise<void>((resolve) => server.events.on("response:mocked", () => resolve()));
    server.use(
      mswHttp.post("*/api/uploads", async () => {
        await released;
        return HttpResponse.json({ id: "u1" }, { status: 201 });
      }),
    );
    const controller = new AbortController();
    const pending = sendForm("/api/uploads", new FormData(), { signal: controller.signal });
    controller.abort();
    await expect(pending).rejects.toMatchObject({ name: "AbortError" });
    release();
    await replied;
  });

  it("turns a network failure into a status-0 ApiError", async () => {
    server.use(mswHttp.get("*/api/me", () => new HttpResponse(null, { status: 401 })), mswHttp.post("*/api/uploads", () => HttpResponse.error()));
    await expect(sendForm("/api/uploads", new FormData())).rejects.toMatchObject({ status: 0, code: null });
  });
});
