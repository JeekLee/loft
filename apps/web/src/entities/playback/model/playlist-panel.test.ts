import { expect, it } from "vitest";
import { playlistPanelState } from "./playlist-panel";
import type { PlaybackState } from "./types";
const base: PlaybackState = { channelId: "studio:s", version: 1n, nowPlaying: null, upcoming: [], listenerDelayMs: 0 };
it("classifies playlist A/B, queue C and the unchanged default", () => {
  const item = { itemId: "i", title: "song", source: "UPLOAD" as const, sourceRef: "u", durationMs: 1000, thumbnailUrl: null, addedBy: { userId: "u", name: "U" }, perform: false, hasCover: false };
  const state = { ...base, nowPlaying: { item, startedAtServerMs: 0, delayMs: 0, fromPlaylist: true }, playlistSize: 2, playlistNext: [item] };
  expect(playlistPanelState(state)).toBe("A");
  expect(playlistPanelState({ ...state, upcoming: [item] })).toBe("B");
  expect(playlistPanelState({ ...state, nowPlaying: { ...state.nowPlaying, fromPlaylist: false } })).toBe("C");
  expect(playlistPanelState(base)).toBe(null);
  expect(playlistPanelState({ ...state, channelId: "hall" })).toBe(null);
});
