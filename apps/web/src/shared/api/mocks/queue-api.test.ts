// @vitest-environment jsdom
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import { isApiError } from "@/shared/api/http";
import { queueApi } from "@/shared/api/playback";

import { createPlaybackMock } from "./playback";
import { createUploadMock } from "./uploads";

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

const codeOf = async (promise: Promise<unknown>) => {
  try {
    await promise;
    return "ok";
  } catch (error) {
    return isApiError(error) ? `${error.status} ${error.code}` : String(error);
  }
};

describe("queueApi against the P5 contract (mock)", () => {
  it("adds a SoundCloud link with its measured duration and an upload, then moves, skips and deletes", async () => {
    let t = 1_000_000;
    const mock = createPlaybackMock({ now: () => t, self: { userId: "me", name: "루나" } });
    server.use(...mock.handlers);
    const yt = await queueApi.add("public-1", { source: "SOUNDCLOUD", url: "https://soundcloud.com/artist/dQw4w9WgXcQ", durationMs: 90_000 });
    expect(yt).toMatchObject({ source: "SOUNDCLOUD", sourceRef: "293", durationMs: 90_000, addedBy: { userId: "me" } });
    const a = await queueApi.add("public-1", { source: "UPLOAD", uploadId: "up-1" });
    const b = await queueApi.add("public-1", { source: "UPLOAD", uploadId: "up-2" });
    expect(mock.dto("studio:public-1").upcoming.map((i) => i.id)).toEqual([a.id, b.id]);

    await queueApi.move("public-1", b.id, 0);
    expect(mock.dto("studio:public-1").upcoming.map((i) => i.id)).toEqual([b.id, a.id]);

    t += 2000;
    await queueApi.skip("public-1", yt.id);
    expect(mock.dto("studio:public-1").nowPlaying?.item.id).toBe(b.id);
    expect(await codeOf(queueApi.skip("public-1", yt.id))).toBe("404 PLY-007");

    await queueApi.remove("public-1", a.id);
    expect(mock.dto("studio:public-1").upcoming).toEqual([]);
  });

  it("surfaces the server's error codes", async () => {
    server.use(...createPlaybackMock({ inside: () => false }).handlers);
    expect(await codeOf(queueApi.add("public-1", { source: "SOUNDCLOUD", url: "https://soundcloud.com/artist/dQw4w9WgXcQ", durationMs: 10000 }))).toBe("403 PLY-005");
    server.use(...createPlaybackMock().handlers);
    expect(await codeOf(queueApi.add("public-1", { source: "SOUNDCLOUD", url: "https://example.com", durationMs: 10000 }))).toBe("400 PLY-014");
  });
});

describe("uploads mock (P2 contract: GET /api/me/uploads)", () => {
  it("lists my uploads with the used and limit bytes", async () => {
    const mock = createUploadMock({ uploads: [{ title: "내 노래", lyricsKind: "LRC" }] });
    server.use(...mock.handlers);
    const response = await fetch(new URL("/api/me/uploads", location.origin));
    const body = (await response.json()) as { items: { title: string; lyricsKind: string }[]; usedBytes: number; limitBytes: number };
    expect(body.items).toMatchObject([{ title: "내 노래", lyricsKind: "LRC" }]);
    expect(body.limitBytes).toBe(200 * 1024 * 1024);
    expect(body.usedBytes).toBe(body.items.reduce((sum, i) => sum + (i as unknown as { sizeBytes: number }).sizeBytes, 0));
  });
});
