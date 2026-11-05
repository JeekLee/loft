// @vitest-environment jsdom
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import { http, isApiError } from "@/shared/api/http";
import { hallPlaylistApi, queueApi, studioPlaybackApi } from "@/shared/api/playback";
import { uploadsApi } from "@/shared/api/uploads";

import { createPlaybackMock } from "./playback";
import { createUploadMock, UPLOAD_LIMIT_BYTES } from "./uploads";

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

const mp3 = (name = "song.mp3") => new File([new Uint8Array(16)], name, { type: "audio/mpeg" });
const mine = () => http.get<{ items: { id: string; title: string; lyricsKind: string }[]; usedBytes: number }>("/api/me/uploads");

describe("upload mock (P2 contract)", () => {
  it("uploads, lists newest first, edits, replaces the cover, reads the lyrics and deletes", async () => {
    const mock = createUploadMock({ uploads: [{ id: "old", title: "옛 곡" }] });
    server.use(...mock.handlers);

    const created = await uploadsApi.create({ file: mp3(), title: "새 곡", lyrics: "[00:01.00]하나", lyricsKind: "LRC" });
    expect(created).toMatchObject({ title: "새 곡", lyricsKind: "LRC", hasCover: false });
    expect((await mine()).items.map((u) => u.id)).toEqual([created.id, "old"]);

    await uploadsApi.update(created.id, { title: "고친 곡", lyrics: "그냥 가사", lyricsKind: "TEXT" });
    expect(await uploadsApi.lyrics(created.id)).toEqual({ lyrics: "그냥 가사", lyricsKind: "TEXT" });
    expect((await mine()).items[0]).toMatchObject({ title: "고친 곡", lyricsKind: "TEXT" });

    const covered = await uploadsApi.replaceCover(created.id, new File([new Uint8Array(4)], "c.png", { type: "image/png" }));
    expect(covered.hasCover).toBe(true);

    await uploadsApi.remove(created.id);
    expect((await mine()).items.map((u) => u.id)).toEqual(["old"]);
    expect(await codeOf(uploadsApi.remove(created.id))).toBe("404 UPL-004");
  });

  it("answers the plan's UPL codes", async () => {
    const mock = createUploadMock({ uploads: [{ sizeBytes: UPLOAD_LIMIT_BYTES - 1024 }] });
    server.use(...mock.handlers);
    expect(await codeOf(uploadsApi.create({ file: new File(["x"], "a.png", { type: "image/png" }) }))).toBe("400 UPL-001");
    expect(await codeOf(uploadsApi.create({ file: mp3() }))).toBe("409 UPL-003");
    mock.items().splice(0);
    expect(await codeOf(uploadsApi.create({ file: mp3(), lyrics: "시간 없음", lyricsKind: "LRC" }))).toBe("400 UPL-005");
    expect(await codeOf(uploadsApi.create({ file: mp3(), title: "   " }))).toBe("400 UPL-006");
    expect(
      await codeOf(uploadsApi.create({ file: mp3(), cover: new File(["x"], "c.gif", { type: "image/gif" }) })),
    ).toBe("400 UPL-007");
  });

  it("can fail the next request with a given error (UPL-002 413, UPL-008, COM-429)", async () => {
    const mock = createUploadMock();
    server.use(...mock.handlers);
    mock.failNext(413, "UPL-002");
    expect(await codeOf(uploadsApi.create({ file: mp3() }))).toBe("413 UPL-002");
    expect(await codeOf(uploadsApi.create({ file: mp3() }))).toBe("ok");
  });

  it("deleting an upload removes its queue and hall items (onDeleted → playback mock)", async () => {
    const playback = createPlaybackMock({ isAdmin: () => true });
    const uploads = createUploadMock({ uploads: [{ id: "u1" }], onDeleted: (id) => playback.removeUpload(id) });
    server.use(...uploads.handlers, ...playback.handlers);
    await queueApi.add("public-1", { source: "UPLOAD", uploadId: "u1" });
    await hallPlaylistApi.add("u1");
    await uploadsApi.remove("u1");
    expect(playback.dto("studio:public-1").nowPlaying).toBeNull();
    expect(playback.dto("hall").nowPlaying).toBeNull();
  });
});

describe("playback mock: channel REST for settings and admin (P5 contract)", () => {
  it("reads and sets a studio's D (PLY-009 outside 400–1500 / 50)", async () => {
    const playback = createPlaybackMock();
    server.use(...playback.handlers);
    expect((await studioPlaybackApi.state("s-1")).listenerDelayMs).toBe(500);
    await studioPlaybackApi.setDelay("s-1", 750);
    expect((await studioPlaybackApi.state("s-1")).listenerDelayMs).toBe(750);
    expect(await codeOf(studioPlaybackApi.setDelay("s-1", 1525))).toBe("400 PLY-009");
  });

  it("can refuse the studio read and the D change (403 PLY-006)", async () => {
    const playback = createPlaybackMock({ canManage: () => false });
    server.use(...playback.handlers);
    expect(await codeOf(studioPlaybackApi.state("s-1"))).toBe("403 PLY-006");
    expect(await codeOf(studioPlaybackApi.setDelay("s-1", 750))).toBe("403 PLY-006");
  });

  it("names hall items after the upload and refuses unknown uploads (PLY-013)", async () => {
    const uploads = createUploadMock({ uploads: [{ id: "u1", title: "홀 곡", durationMs: 61_000 }] });
    const playback = createPlaybackMock({ isAdmin: () => true, upload: (id) => uploads.items().find((u) => u.id === id) });
    server.use(...uploads.handlers, ...playback.handlers);
    expect(await hallPlaylistApi.add("u1")).toMatchObject({ title: "홀 곡", durationMs: 61_000, source: "UPLOAD" });
    expect(await codeOf(hallPlaylistApi.add("nope"))).toBe("404 PLY-013");
  });

  it("refuses a non-upload hall item (COM-400)", async () => {
    const playback = createPlaybackMock({ isAdmin: () => true });
    server.use(...playback.handlers);
    expect(await codeOf(http.post("/api/admin/hall-playlist", { url: "https://soundcloud.com/artist/dQw4w9WgXcQ" }))).toBe("400 COM-400");
  });
});
