import { expect, it } from "vitest";
import type { PlaybackItem } from "@/entities/playback";
import { miniPlayerLabels } from "./MiniPlayer";

const item: PlaybackItem = { itemId: "song", source: "SOUNDCLOUD", sourceRef: "1", title: "Artist - Title - Part two", durationMs: 1000, thumbnailUrl: null, addedBy: { userId: "me", name: "루나" }, perform: false, lyrics: "NONE", hasCover: false };
it("splits SoundCloud metadata only at the first separator", () => {
  expect(miniPlayerLabels(item)).toEqual({ artist: "Artist", title: "Title - Part two" });
});
it("uses the complete upload title and adder, including title separators", () => {
  expect(miniPlayerLabels({ ...item, source: "UPLOAD" })).toEqual({ title: item.title, artist: "루나" });
});
it("falls back to the stored title and adder for older unsplit metadata", () => {
  expect(miniPlayerLabels({ ...item, title: "Title" })).toEqual({ title: "Title", artist: "루나" });
});
