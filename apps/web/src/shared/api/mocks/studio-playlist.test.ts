// @vitest-environment jsdom
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it } from "vitest";
import { libraryApi, type LibraryItem } from "../library";
import { createStudioPlaylistMock } from "./studio-playlist";

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

it("returns the library enqueue adder shape while retaining playback adders in the lane", async () => {
  const item: LibraryItem = { id: "song", source: "SOUNDCLOUD", uploadId: null, trackId: "123", url: "https://soundcloud.com/artist/song", title: "Song", artist: "Artist", durationMs: 120000, artworkUrl: null, hasCover: false, playable: true, folderIds: [], folderAddedAt: {}, addedAt: "2026-11-11T00:00:00Z" };
  const mock = createStudioPlaylistMock({ libraryItems: () => [item] });
  server.use(...mock.handlers);
  const result = await libraryApi.enqueueBatch({ studioId: "studio", target: "PLAYLIST", itemIds: [item.id] });
  expect(result.added[0]?.queued.addedBy).toEqual({ id: "me", name: "나" });
  expect(mock.get("studio").items[0]?.addedBy).toEqual({ userId: "me", name: "나" });
});
