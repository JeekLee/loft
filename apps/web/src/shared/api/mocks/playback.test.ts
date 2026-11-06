// @vitest-environment jsdom
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import { http, isApiError } from "@/shared/api/http";

import { createPlaybackMock, type PlaybackDto, type PlaybackItemDto, type PlaybackMockOptions } from "./playback";

const server = setupServer();

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

let clock = 1_000_000;
function use(options: PlaybackMockOptions = {}) {
  clock = 1_000_000;
  const mock = createPlaybackMock({ now: () => clock, self: { userId: "u1", name: "지크" }, ...options });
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

describe("playback MSW handlers (P5 contract)", () => {
  it("an empty studio channel, then a SoundCloud add starts 1.5 s later", async () => {
    use();
    await expect(http.get<PlaybackDto>("/api/studios/public-1/playback")).resolves.toEqual({
      channelId: "studio:public-1",
      version: 0,
      nowPlaying: null,
      upcoming: [],
      listenerDelayMs: 500,
      queuePolicy: "ANYONE",
    });
    const item = await http.post<PlaybackItemDto>("/api/studios/public-1/queue", {
      source: "SOUNDCLOUD",
      url: "https://soundcloud.com/artist/dQw4w9WgXcQ",
      durationMs: 200_000,
    });
    expect(item).toMatchObject({ source: "SOUNDCLOUD", sourceRef: "293", addedBy: { userId: "u1", name: "지크" } });
    const state = await http.get<PlaybackDto>("/api/studios/public-1/playback");
    expect(state.nowPlaying).toMatchObject({ item: { id: item.id }, startedAtServerMs: clock + 1500, delayMs: 500 });
    expect(state.version).toBe(1);
  });

  it("errors the web shows: PLY-014 bad link, PLY-005 outside, PLY-007 stale skip, PLY-009 bad D", async () => {
    use({ inside: (id) => id === "public-1" });
    expect(await codeOf(http.post("/api/studios/public-1/queue", { source: "SOUNDCLOUD", url: "https://example.com" }))).toBe(
      "400 PLY-014",
    );
    expect(await codeOf(http.post("/api/studios/public-2/queue", { source: "UPLOAD", uploadId: "x" }))).toBe("403 PLY-005");
    expect(await codeOf(http.post("/api/studios/public-1/playback/skip", { itemId: "nope" }))).toBe("404 PLY-007");
    expect(await codeOf(http.put("/api/studios/public-1/playback/delay", { delayMs: 425 }))).toBe("400 PLY-009");
    expect(await codeOf(http.put("/api/studios/public-1/playback/delay", { delayMs: 450 }))).toBe("ok");
  });

  it("skip, remove and move change the queue; finished songs give way at their end", async () => {
    const mock = use();
    const [a, b, c] = mock.seed("studio:public-1", [{ durationMs: 10_000 }, { durationMs: 10_000 }, {}]);
    await http.put(`/api/studios/public-1/queue/${c!.id}/position`, { index: 0 });
    expect(mock.dto("studio:public-1").upcoming.map((i) => i.id)).toEqual([c!.id, b!.id]);
    await http.post("/api/studios/public-1/playback/skip", { itemId: a!.id });
    expect(mock.dto("studio:public-1").nowPlaying?.item.id).toBe(c!.id);
    await http.delete(`/api/studios/public-1/queue/${b!.id}`);
    expect(mock.dto("studio:public-1").upcoming).toEqual([]);
    clock += 10 * 60_000;
    expect(mock.dto("studio:public-1").nowPlaying).toBeNull();
  });

  it("media URL for an upload item (expiresAt ISO), 404 PLY-007 for SoundCloud", async () => {
    const mock = use();
    const [up, yt] = mock.seed("studio:public-1", [{ source: "UPLOAD", sourceRef: "up-9" }, { source: "SOUNDCLOUD" }]);
    await expect(http.get(`/api/playback/items/${up!.id}/media`)).resolves.toEqual({
      encoderDelaySamples: null,
      encoderPaddingSamples: null,
      audioUrl: "/mock-media/up-9.mp3",
      coverUrl: null,
      lyrics: null,
      lyricsKind: "NONE",
      expiresAt: new Date(clock + 60 * 60_000).toISOString(),
    });
    expect(await codeOf(http.get(`/api/playback/items/${yt!.id}/media`))).toBe("404 PLY-007");
  });

  it("the hall playlist is admin only and loops", async () => {
    let admin = false;
    const mock = use({ isAdmin: () => admin });
    expect(await codeOf(http.get("/api/admin/hall-playlist"))).toBe("403 COM-403");
    admin = true;
    await http.post("/api/admin/hall-playlist", { uploadId: "u-1" });
    await http.post("/api/admin/hall-playlist", { uploadId: "u-2" });
    const first = mock.dto("hall").nowPlaying!.item.id;
    clock += 1500 + 500 + 180_000;
    clock += 1500 + 500 + 180_000;
    expect(mock.dto("hall").nowPlaying?.item.id).toBe(first);
  });

  it("deleting the playing hall item removes it from the playlist (review M2)", async () => {
    const mock = use({ isAdmin: () => true });
    const [a, b] = mock.seed("hall", [{}, {}]);
    await http.delete(`/api/admin/hall-playlist/${a!.id}`);
    const hall = mock.dto("hall");
    expect(hall.nowPlaying?.item.id).toBe(b!.id);
    expect(hall.upcoming).toEqual([]);
  });

  it("a song ends at startedAt + duration; the next starts 1.5 s later (plan timeline, review M3)", () => {
    const mock = use();
    const [a, b] = mock.seed("studio:public-1", [{ durationMs: 10_000 }, { durationMs: 10_000 }]);
    const start = clock + 1500;
    expect(mock.dto("studio:public-1").nowPlaying).toMatchObject({ item: { id: a!.id }, startedAtServerMs: start });
    clock = start + 10_000 - 1;
    expect(mock.dto("studio:public-1").nowPlaying?.item.id).toBe(a!.id);
    clock = start + 10_000;
    expect(mock.dto("studio:public-1").nowPlaying).toMatchObject({ item: { id: b!.id }, startedAtServerMs: start + 10_000 + 1500 });
  });

  it("D shrinking at a song boundary never overlaps the songs for the audience (plan formula)", async () => {
    const mock = use();
    await http.put("/api/studios/public-1/playback/delay", { delayMs: 1500 });
    const [a] = mock.seed("studio:public-1", [{ durationMs: 10_000 }, { durationMs: 10_000 }]);
    await http.put("/api/studios/public-1/playback/delay", { delayMs: 400 });
    const first = mock.dto("studio:public-1").nowPlaying!;
    expect(first).toMatchObject({ item: { id: a!.id }, delayMs: 1500 });
    clock = first.startedAtServerMs + 10_000;
    const second = mock.dto("studio:public-1").nowPlaying!;
    // max(now + 1500, prevEnd + max(0, 1500 − 400)) = prevEnd + 1500
    expect(second.startedAtServerMs).toBe(first.startedAtServerMs + 10_000 + 1500);
    expect(second.delayMs).toBe(400);
  });

  it("wire() is the PlaybackState shape the entity reads, and onChange fires on every change", () => {
    const mock = use();
    const changes: string[] = [];
    mock.onChange((id) => changes.push(id));
    mock.seed("hall", [{ source: "UPLOAD", lyricsKind: "LRC" }]);
    const wire = mock.wire("hall");
    expect(wire).toMatchObject({ channelId: "hall", version: 1n, nowPlaying: { delayMs: 500, item: { source: 2, lyrics: 3 } } });
    expect(typeof wire.nowPlaying?.startedAtServerMs).toBe("bigint");
    expect(changes).toEqual(["hall"]);
  });
});


it("queue policy defaults to ANYONE and changes broadcast state only for an owner", async () => {
  const mock = use({ isOwner: (id) => id === "allocated" });
  expect(mock.wire("studio:allocated").queuePolicy).toBe("ANYONE");
  expect(await codeOf(http.put("/api/studios/public-1/playback/queue-policy", { policy: "OWNER_AND_REGULARS" }))).toBe("403 PLY-006");
  expect(await codeOf(http.put("/api/studios/allocated/playback/queue-policy", { policy: "bogus" }))).toBe("400 COM-400");
  await http.put("/api/studios/allocated/playback/queue-policy", { policy: "OWNER_AND_REGULARS" });
  expect(mock.dto("studio:allocated").queuePolicy).toBe("OWNER_AND_REGULARS");
  expect(mock.wire("studio:allocated")).toMatchObject({ queuePolicy: "OWNER_AND_REGULARS", version: 1n });
});
