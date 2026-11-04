import { describe, expect, it } from "vitest";

import { toPlaybackState, type WirePlaybackItem, WirePlaybackSource } from "./types";

const wireItem = (over: Partial<WirePlaybackItem> = {}): WirePlaybackItem => ({
  itemId: "i1",
  source: WirePlaybackSource.UPLOAD,
  sourceRef: "u1",
  title: "곡",
  durationMs: 1000,
  thumbnailUrl: "",
  addedByUserId: "user",
  addedByName: "지크",
  perform: true,
  lyrics: 3,
  hasCover: true,
  ...over,
});

describe("toPlaybackState (wire → app)", () => {
  it("converts times to numbers and keeps the version a bigint", () => {
    const state = toPlaybackState({
      channelId: "hall",
      version: 1_730_000_000_000_001n,
      nowPlaying: { item: wireItem(), startedAtServerMs: 1_730_000_000_000n, delayMs: 500 },
      upcoming: [wireItem({ itemId: "i2", source: WirePlaybackSource.YOUTUBE, thumbnailUrl: "https://i.ytimg.com/x.jpg" })],
      listenerDelayMs: 700,
    });
    expect(state).toEqual({
      channelId: "hall",
      version: 1_730_000_000_000_001n,
      nowPlaying: {
        item: {
          itemId: "i1",
          source: "UPLOAD",
          sourceRef: "u1",
          title: "곡",
          durationMs: 1000,
          thumbnailUrl: null,
          addedBy: { userId: "user", name: "지크" },
          perform: true,
          lyrics: "LRC",
          hasCover: true,
        },
        startedAtServerMs: 1_730_000_000_000,
        delayMs: 500,
      },
      upcoming: [expect.objectContaining({ itemId: "i2", source: "YOUTUBE", thumbnailUrl: "https://i.ytimg.com/x.jpg" })],
      listenerDelayMs: 700,
    });
  });

  it("no now_playing = nothing playing; an unknown source is left out", () => {
    const state = toPlaybackState({
      channelId: "studio:public-1",
      version: 2n,
      nowPlaying: { item: wireItem({ source: 0 }), startedAtServerMs: 1n, delayMs: 500 },
      upcoming: [wireItem({ source: 7 })],
      listenerDelayMs: 500,
    });
    expect(state.nowPlaying).toBeNull();
    expect(state.upcoming).toEqual([]);
    // Ruling R19: LyricsKind UNSPECIFIED reads as NONE.
    expect(
      toPlaybackState({
        channelId: "hall",
        version: 1n,
        nowPlaying: { item: wireItem({ lyrics: 0 }), startedAtServerMs: 1n, delayMs: 500 },
        upcoming: [],
        listenerDelayMs: 500,
      }).nowPlaying?.item.lyrics,
    ).toBe("NONE");
    expect(toPlaybackState({ channelId: "hall", version: 1n, upcoming: [], listenerDelayMs: 500 }).nowPlaying).toBeNull();
  });
});
