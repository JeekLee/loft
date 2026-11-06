import { createStore } from "zustand/vanilla";

import type { FetchMedia, PlaybackStoreState } from "@/entities/playback";

import { describe, expect, it, vi } from "vitest";

import { bindPlaybackMediaSession, createMediaSession } from "./media-session";

function setup() {
  const handlers = new Map<MediaSessionAction, MediaSessionActionHandler | null>();
  const target = { metadata: null, playbackState: "none", setActionHandler: vi.fn((key, value) => handlers.set(key, value)) } as unknown as MediaSession;
  const mute = vi.fn();
  const metadata = vi.fn((value: MediaMetadataInit) => value as MediaMetadata);
  const session = createMediaSession({ target, metadata, setMuted: mute });
  return { target, handlers, mute, metadata, session };
}

describe("Media Session local controls", () => {
  it("sets source-agnostic metadata, mute-only handlers and disables shared timeline controls", () => {
    const t = setup();
    t.session.update({ title: "Song", artist: "Author", album: "Loft · studio", artwork: [{ src: "https://cover.test/a" }] }, true, false);
    expect(t.metadata).toHaveBeenCalledWith(expect.objectContaining({ title: "Song", artist: "Author", artwork: [{ src: "https://cover.test/a" }] }));
    expect(t.target.playbackState).toBe("playing");
    t.handlers.get("pause")?.({ action: "pause" });
    expect(t.mute).toHaveBeenLastCalledWith(true);
    t.handlers.get("play")?.({ action: "play" });
    expect(t.mute).toHaveBeenLastCalledWith(false);
    for (const action of ["seekto", "seekbackward", "seekforward", "previoustrack", "nexttrack", "stop"] as const) expect(t.handlers.get(action)).toBeNull();
    t.session.update({ title: "Song" }, true, true);
    expect(t.target.playbackState).toBe("paused");
    t.session.update(null, false, false);
    expect(t.target.metadata).toBeNull();
    expect(t.target.playbackState).toBe("none");
    t.session.dispose();
    expect(t.handlers.get("play")).toBeNull();
    expect(t.handlers.get("pause")).toBeNull();
  });
  it("does nothing when unsupported", () => {
    const session = createMediaSession({ target: null, setMuted: vi.fn() });
    expect(() => { session.update({ title: "Song" }, true, false); session.dispose(); }).not.toThrow();
  });
});

it("feature-detects navigator.mediaSession", () => {
  const t = setup();
  vi.stubGlobal("navigator", { mediaSession: t.target });
  const session = createMediaSession({ metadata: t.metadata, setMuted: t.mute });
  session.update({ title: "Native session" }, true, false);
  expect(t.target.metadata?.title).toBe("Native session");
  session.dispose();
});


it("binds item metadata and cover, restores local studio volume, and clears on leave", async () => {
  const target = setup().target;
  vi.stubGlobal("navigator", { mediaSession: target });
  vi.stubGlobal("MediaMetadata", class { constructor(value: MediaMetadataInit) { Object.assign(this, value); } });
  const item = { itemId: "upload", source: "UPLOAD" as const, sourceRef: "upload", title: "Uploaded track", durationMs: 60_000,
    thumbnailUrl: null, addedBy: { userId: "u", name: "Adder" }, perform: false, lyrics: "NONE" as const, hasCover: true };
  const store = createStore<PlaybackStoreState>(() => ({ channelId: "studio:s", state: null,
    presentedNowPlaying: { item, startedAtServerMs: 0, delayMs: 0 }, player: "playing", preciseFallback: false, alignmentAvailable: false,
    volume: 0.45, hallVolume: 0.3, hallMuted: false }));
  const handlers = new Map<MediaSessionAction, MediaSessionActionHandler | null>();
  vi.spyOn(target, "setActionHandler").mockImplementation((action, handler) => { handlers.set(action, handler); });
  const setVolume = vi.fn((volume: number) => store.setState({ volume }));
  const setHallMuted = vi.fn((hallMuted: boolean) => store.setState({ hallMuted }));
  const fetchMedia = vi.fn(async () => ({ coverUrl: "https://cover.test/upload" })) as unknown as FetchMedia;
  const recover = vi.fn();
  const binding = bindPlaybackMediaSession({ store, setVolume, setHallMuted, recover }, () => "내 작업실", fetchMedia);
  await Promise.resolve();
  expect(target.metadata).toMatchObject({ title: "Uploaded track", artist: "Adder", album: "Loft · 내 작업실", artwork: [{ src: "https://cover.test/upload" }] });
  handlers.get("pause")?.({ action: "pause" });
  expect(store.getState().volume).toBe(0);
  expect(target.playbackState).toBe("paused");
  handlers.get("play")?.({ action: "play" });
  expect(store.getState().volume).toBe(0.45);
  expect(recover).toHaveBeenCalledWith("media-play");
  expect(target.playbackState).toBe("playing");
  store.setState({ channelId: "hall" });
  expect(target.metadata?.album).toBe("Loft · 1층");
  handlers.get("pause")?.({ action: "pause" });
  expect(setHallMuted).toHaveBeenLastCalledWith(true);
  expect(store.getState().hallVolume).toBe(0.3);
  store.setState({ presentedNowPlaying: null });
  expect(target.metadata).toBeNull();
  binding.dispose();
  expect(handlers.get("play")).toBeNull();
});

it("ignores a late upload cover after leaving and uses a thumbnail without fetching media", async () => {
  const target = setup().target;
  vi.stubGlobal("navigator", { mediaSession: target });
  vi.stubGlobal("MediaMetadata", class { constructor(value: MediaMetadataInit) { Object.assign(this, value); } });
  let resolve!: (value: { coverUrl: string }) => void;
  const fetchMedia = vi.fn(() => new Promise((done) => { resolve = done; })) as unknown as FetchMedia;
  const store = createStore<PlaybackStoreState>(() => ({ channelId: "hall", state: null,
    presentedNowPlaying: { item: { itemId: "1", source: "UPLOAD", sourceRef: "1", title: "Song", durationMs: 1000,
      thumbnailUrl: "https://cover.test/thumb", addedBy: { userId: "u", name: "Adder" }, perform: false, lyrics: "NONE", hasCover: false }, startedAtServerMs: 0, delayMs: 0 },
    player: "playing", preciseFallback: false, alignmentAvailable: false, volume: 0.8, hallVolume: 0.3, hallMuted: false }));
  const binding = bindPlaybackMediaSession({ store, setVolume() {}, setHallMuted() {} }, () => "studio", fetchMedia);
  expect(target.metadata?.artwork).toEqual([{ src: "https://cover.test/thumb" }]);
  expect(fetchMedia).not.toHaveBeenCalled();
  const np = store.getState().presentedNowPlaying!;
  store.setState({ presentedNowPlaying: { ...np, item: { ...np.item, itemId: "2", hasCover: true } } });
  binding.dispose();
  resolve({ coverUrl: "https://cover.test/late" });
  await Promise.resolve();
  expect(target.metadata).toBeNull();
});

it("Media Session play unmutes then recovers and keeps non-playing state truthful", () => {
  const handlers = new Map<MediaSessionAction, MediaSessionActionHandler | null>();
  const target = { setActionHandler: (key: MediaSessionAction, value: MediaSessionActionHandler | null) => handlers.set(key, value), playbackState: "none" } as unknown as MediaSession;
  const calls: string[] = [];
  const media = createMediaSession({ target, metadata: value => value as MediaMetadata,
    setMuted: muted => calls.push(`mute:${muted}`), recover: () => calls.push("recover") });
  media.update({ title: "Song" }, false, false);
  handlers.get("play")?.({ action: "play" });
  expect(calls).toEqual(["mute:false", "recover"]); expect(target.playbackState).toBe("paused");
  handlers.get("pause")?.({ action: "pause" }); expect(calls).toEqual(["mute:false", "recover", "mute:true"]); media.dispose();
});

it("feeds SoundCloud lock-screen title, artist and artwork from Loft metadata", () => {
  const target = setup().target;
  vi.stubGlobal("navigator", { mediaSession: target });
  vi.stubGlobal("MediaMetadata", class { constructor(value: MediaMetadataInit) { Object.assign(this, value); } });
  const store = createStore<PlaybackStoreState>(() => ({ channelId: "hall", state: null,
    presentedNowPlaying: { item: { itemId: "sc", source: "SOUNDCLOUD", sourceRef: "123", title: "Artist - Track - Part two", durationMs: 1000,
      thumbnailUrl: "https://i1.sndcdn.com/art.jpg", addedBy: { userId: "u", name: "Adder" }, perform: false, lyrics: "NONE", hasCover: false }, startedAtServerMs: 0, delayMs: 0 },
    player: "playing", preciseFallback: false, alignmentAvailable: false, volume: 0.8, hallVolume: 0.3, hallMuted: false }));
  const fetchMedia = vi.fn();
  const binding = bindPlaybackMediaSession({ store, setVolume() {}, setHallMuted() {} }, () => "room", fetchMedia);
  expect(target.metadata).toMatchObject({ title: "Track - Part two", artist: "Artist", artwork: [{ src: "https://i1.sndcdn.com/art.jpg" }] });
  expect(fetchMedia).not.toHaveBeenCalled();
  const np = store.getState().presentedNowPlaying!;
  store.setState({ presentedNowPlaying: { ...np, item: { ...np.item, title: "Unsplit title", thumbnailUrl: null } },
    soundCloudMetadata: { user: { username: "Widget artist" }, artwork_url: "https://i1.sndcdn.com/widget.jpg" } });
  expect(target.metadata).toMatchObject({ title: "Unsplit title", artist: "Widget artist", artwork: [{ src: "https://i1.sndcdn.com/widget.jpg" }] });
  binding.dispose();
});
