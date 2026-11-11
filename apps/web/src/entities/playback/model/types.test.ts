import {
  create,
  fromBinary,
  toBinary,
  type PlaybackItem,
  PlaybackItemSchema,
  PlaybackSource,
  type PlaybackState,
  PlaybackStateSchema,
} from "@loft/protocol";
import { describe, expect, it } from "vitest";

import { toPlaybackState } from "./types";

type ItemInit = Omit<PlaybackItem, "$typeName" | "$unknown">;
const WirePlaybackSource = PlaybackSource;
const wireItem = (over: Partial<ItemInit> = {}): PlaybackItem =>
  create(PlaybackItemSchema, {
  itemId: "i1",
  source: WirePlaybackSource.UPLOAD,
  sourceRef: "u1",
  title: "곡",
  durationMs: 1000,
  thumbnailUrl: "",
  addedByUserId: "user",
  addedByName: "지크",
  perform: true,
  hasCover: true,
  ...over,
  });
type StateInit = Parameters<typeof create<typeof PlaybackStateSchema>>[1];
const wireState = (init: StateInit): PlaybackState => create(PlaybackStateSchema, init);

describe("toPlaybackState (wire → app)", () => {
  it("preserves SoundCloud numeric track id and canonical credit URL", () => {
    const value = toPlaybackState(wireState({ nowPlaying: { item: wireItem({ source: PlaybackSource.SOUNDCLOUD, sourceRef: "293", sourceUrl: "https://soundcloud.com/forss/flickermood" }) } }));
    expect(value.nowPlaying?.item).toMatchObject({ source: "SOUNDCLOUD", sourceRef: "293", sourceUrl: "https://soundcloud.com/forss/flickermood" });
  });
  it("converts times to numbers and keeps the version a bigint", () => {
    const state = toPlaybackState(wireState({
      channelId: "hall",
      version: 1_730_000_000_000_001n,
      nowPlaying: { item: wireItem(), startedAtServerMs: 1_730_000_000_000n, delayMs: 500 },
      upcoming: [wireItem({ itemId: "i2", source: WirePlaybackSource.SOUNDCLOUD, thumbnailUrl: "https://i1.sndcdn.com/x.jpg" })],
      listenerDelayMs: 700,
    }));
    expect(state).toEqual({
      channelId: "hall",
      version: 1_730_000_000_000_001n,
      nowPlaying: {
        item: {
          itemId: "i1",
          source: "UPLOAD",
          sourceRef: "u1",
          sourceUrl: null,
          title: "곡",
          durationMs: 1000,
          thumbnailUrl: null,
          addedBy: { userId: "user", name: "지크" },
          perform: true,
          hasCover: true,
        },
        startedAtServerMs: 1_730_000_000_000,
        delayMs: 500,
        fromPlaylist: false,
      },
      upcoming: [expect.objectContaining({ itemId: "i2", source: "SOUNDCLOUD", thumbnailUrl: "https://i1.sndcdn.com/x.jpg" })],
      playlistNext: [], playlistSize: 0, playlistIndex: 0,
      listenerDelayMs: 700,
      queuePolicy: "ANYONE",
    });
  });

  it("no now_playing = nothing playing; an unknown source is left out", () => {
    const state = toPlaybackState(wireState({
      channelId: "studio:public-1",
      version: 2n,
      nowPlaying: { item: wireItem({ source: PlaybackSource.UNSPECIFIED }), startedAtServerMs: 1n, delayMs: 500 },
      upcoming: [wireItem({ source: 7 as PlaybackSource })],
      listenerDelayMs: 500,
    }));
    expect(state.nowPlaying).toBeNull();
    expect(state.upcoming).toEqual([]);
    expect(toPlaybackState(wireState({ channelId: "hall", version: 1n, upcoming: [], listenerDelayMs: 500 })).nowPlaying).toBeNull();
  });
});

it("reads queue policy and treats empty or unknown old-server fields as ANYONE", () => {
  for (const queuePolicy of ["", "ANYONE", "future-policy"]) {
    expect(toPlaybackState(wireState({ queuePolicy })).queuePolicy).toBe("ANYONE");
  }
  expect(toPlaybackState(wireState({ queuePolicy: "OWNER_AND_REGULARS" })).queuePolicy).toBe("OWNER_AND_REGULARS");
});

it("converts additive playlist fields from the P1 wire contract", () => {
  const wire = fromBinary(PlaybackStateSchema, toBinary(PlaybackStateSchema, wireState({ channelId: "studio:s", nowPlaying: { item: wireItem(), fromPlaylist: true }, playlistNext: [wireItem({ itemId: "next" })], playlistSize: 6, playlistIndex: 2 })));
  expect(toPlaybackState(wire)).toMatchObject({ nowPlaying: { fromPlaylist: true }, playlistNext: [{ itemId: "next" }], playlistSize: 6, playlistIndex: 2 });
});
