// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import { MEDIA_REFRESH_BEFORE_MS } from "../model/playback-session";
import { createCachedFetchMedia, playbackMediaQueryKey } from "./playback-media";

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

const EXPIRES = Date.parse("2026-11-05T01:00:00Z");

describe("createCachedFetchMedia (review M4: one GET …/media per item for the engine and the panel)", () => {
  it("answers repeated asks from the query cache, and fetches again once the URL is about to expire", async () => {
    let requests = 0;
    server.use(
      http.get("*/api/playback/items/item-1/media", () => {
        requests += 1;
        return HttpResponse.json({
          encoderDelaySamples: 576,
          encoderPaddingSamples: 1000,
          audioUrl: `/a-${requests}.mp3`,
          coverUrl: "/c.jpg",
          lyrics: null,
          lyricsKind: "NONE",
          expiresAt: new Date(EXPIRES + (requests - 1) * 3_600_000).toISOString(),
        });
      }),
    );
    const clock = { now: EXPIRES - 3_600_000 };
    const queryClient = new QueryClient();
    const fetchMedia = createCachedFetchMedia(queryClient, () => clock.now);

    const [a, b] = await Promise.all([fetchMedia("item-1"), fetchMedia("item-1")]);
    expect(requests).toBe(1);
    expect(a).toEqual(b);
    expect(a.encoderDelaySamples).toBe(576);
    expect(a.encoderPaddingSamples).toBe(1000);
    expect(queryClient.getQueryData(playbackMediaQueryKey("item-1"))).toEqual(a);
    clock.now = EXPIRES - 10 * 60_000;
    expect((await fetchMedia("item-1")).audioUrl).toBe("/a-1.mp3");
    expect(requests).toBe(1);

    // The engine refreshes 1 min before expiry: by then the cached URL is stale and a new one is fetched.
    clock.now = EXPIRES - MEDIA_REFRESH_BEFORE_MS;
    expect((await fetchMedia("item-1")).audioUrl).toBe("/a-2.mp3");
    expect(requests).toBe(2);
  });
});
