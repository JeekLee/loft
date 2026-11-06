import { create, PerformStateSchema, ServerMessageSchema, type ServerMessage } from "@loft/protocol";
import { beforeEach, afterEach, expect, it, vi } from "vitest";
import { stubChromiumCapabilities } from "@/shared/lib/browser-support.fixture";

import { createPerform } from "@/entities/perform";
import { createPlaybackSession, type NowPlaying, type PlaybackMedia, type PlaybackState } from "@/entities/playback";
import { createWorld } from "@/entities/world";
import { createSongAnchor, type ManagedSongAnchor } from "@/shared/lib/audio";

import { bindPerformSession } from "./perform-binding";

beforeEach(stubChromiumCapabilities);

const flush = async () => { await Promise.resolve(); await Promise.resolve(); };
const cleanups: (() => void)[] = [];
afterEach(() => { cleanups.splice(0).forEach((f) => f()); vi.useRealTimers(); });

/** Real session/binding/stores/anchor; only the external player and transport are fake. */
async function setup(self: boolean, delayMs = 500, activeStage = true) {
  vi.useFakeTimers();
  let now = 9000, anchor: ManagedSongAnchor | null = null;
  const player = () => ({
    load: vi.fn(), play: vi.fn(), seek: vi.fn(), stop: vi.fn(), setVolume: vi.fn(),
    positionMs: () => anchor?.songPosAt(now / 1000) ?? null,
    onEvent: () => () => {}, dispose: vi.fn(), analyser: () => null, mount: vi.fn(),
  });
  const anchors = new Map<string, ManagedSongAnchor>();
  const prepareAnchor = (np: NowPlaying, d: number) => {
    const key = `${np.item.itemId}@${np.startedAtServerMs}`;
    let mapping = anchors.get(key);
    if (!mapping) {
      mapping = createSongAnchor({
        context: { getOutputTimestamp: () => ({ contextTime: now / 1000, performanceTime: now }) },
        now: () => now, performanceNow: () => now, clockOffset: () => 0,
        startedAtServerMs: np.startedAtServerMs, delayMs: d,
      });
      anchors.set(key, mapping);
    }
    return mapping;
  };
  const precise = {
    ...player(),
    prepare: (np: NowPlaying, _media: PlaybackMedia, d = np.delayMs) => {
      anchor = prepareAnchor(np, d);
    },
    prepareAnchor, anchor: () => anchor, alignmentAvailable: () => anchor !== null,
    onAlignmentChange: () => () => {}, refreshAnchor: () => {}, setDelay: (d: number) => anchor?.setDelay(d),
  };
  const playback = createPlaybackSession({
    now: () => now, clockOffset: () => 0, requestPlayback: () => {},
    fetchMedia: async () => ({ audioUrl: "media", expiresAt: 100000, coverUrl: null, lyrics: "", lyricsKind: "LRC", encoderDelaySamples: null, encoderPaddingSamples: null }),
    soundcloud: player(), audio: player(), preciseAudio: precise,
    unlock: { report: () => {}, clear: () => {} }, storage: null,
  });
  const item = {
    itemId: "song", source: "UPLOAD", sourceRef: "upload", title: "song", durationMs: 10000,
    thumbnailUrl: null, addedBy: { userId: self ? "me" : "singer", name: "Singer" },
    perform: true, lyrics: "LRC", hasCover: false,
  } as const;
  const np = { item, startedAtServerMs: 0, delayMs };
  const world = createWorld({ now: () => now });
  world.store.setState({ status: "joined", selfUserId: "me", studio: { studioId: "room" } as NonNullable<ReturnType<typeof world.store.getState>["studio"]> });
  let receive!: (m: ServerMessage) => void;
  const runs: { stop: ReturnType<typeof vi.fn>; drain: ReturnType<typeof vi.fn>; anchor: import("@/shared/lib/audio").SongAnchor | null }[] = [];
  const receiver = {
    start: vi.fn(({ anchor: runAnchor }: { anchor: import("@/shared/lib/audio").SongAnchor }) => { const run = { stop: vi.fn(), drain: vi.fn(), anchor: runAnchor }; runs.push(run); return run; }),
    stop: vi.fn(),
  };
  const sender = { start: vi.fn(), stop: vi.fn() };
  const off = bindPerformSession(createPerform(), world, playback, {
    send: () => {}, onMessage: (fn) => { receive = fn; return () => {}; },
  }, {
    anchor: (requested) => playback.songAnchor(requested),
    receiver, sender, setDucking: () => {}, setGainOverride: () => {}, requestMicPermission: () => {},
  });
  const state = (next: NowPlaying | null, version = 2n): PlaybackState => ({
    channelId: "studio:room", version, nowPlaying: next, upcoming: [], listenerDelayMs: delayMs,
  });
  const stage = (id: string, version: bigint, performerUserId = self ? "me" : "singer") => receive(create(ServerMessageSchema, {
    body: { case: "performState", value: create(PerformStateSchema, {
      studioId: "room", version, itemId: id, performerUserId, performerConnected: true, talkbackEnabled: true,
    }) },
  }));
  playback.setChannel("studio:room"); if (activeStage) stage("song", 1n);
  playback.receive(state(np, 1n)); await flush();
  cleanups.push(() => { off(); playback.dispose(); });
  return { playback, precise, receiver, sender, runs, world, stage, np, state,
    advance: async (ms: number) => { now += ms; await vi.advanceTimersByTimeAsync(ms); },
  };
}

for (const d of [400, 1500]) for (const next of [false, true]) for (const stageFirst of [false, true]) {
  const label = `D=${d}, ${next ? "next perform" : "IDLE"}, ${stageFirst ? "stage" : "playback"} first`;
  it(`drains the listener's real presented-item lifetime: ${label}`, async () => {
    const s = await setup(false, d), oldAnchor = s.playback.songAnchor();
    await s.advance(1000);
    expect(s.precise.positionMs()).toBe(10000 - d);
    const following = next ? { ...s.np, item: { ...s.np.item, itemId: "next" }, startedAtServerMs: 11500 } : null;
    const stageEnd = () => s.stage(next ? "next" : "", 2n);
    if (stageFirst) stageEnd();
    s.playback.receive(s.state(following));
    if (!stageFirst) stageEnd();
    expect(s.playback.store.getState().presentedNowPlaying).toBe(s.np);
    expect(s.runs[0]!.drain).toHaveBeenCalledOnce();
    expect(s.runs[0]!.stop).not.toHaveBeenCalled();
    if (next) {
      expect(s.runs).toHaveLength(2); // Incoming receiver runs concurrently, on its own shared anchor.
      expect(s.runs[1]!.anchor).not.toBe(oldAnchor);
      expect(s.runs[1]!.anchor!.ctxTimeAt(0)).toBeCloseTo((11500 + d) / 1000);
    }
    // Scheduled final vocal remains on the outgoing accompaniment's unmodified mapping.
    expect(oldAnchor!.ctxTimeAt(9900)).toBeCloseTo((9900 + d) / 1000);
    await s.advance(d - 1);
    expect(s.runs[0]!.stop).not.toHaveBeenCalled();
    await s.advance(1); await flush();
    expect(s.runs[0]!.stop).toHaveBeenCalledOnce();
    expect(s.playback.store.getState().presentedNowPlaying?.item.itemId ?? null).toBe(next ? "next" : null);
    if (next) {
      // A following receiver must have a distinct anchor, never the old item's mapping.
      s.stage("next", 3n);
      expect(s.runs.length).toBeGreaterThanOrEqual(2);
      expect(s.runs.at(-1)!.anchor).toBe(s.playback.songAnchor());
    }
  });
  it(`does not rewind/replay the performer: ${label}`, async () => {
    const s = await setup(true, d), oldAnchor = s.playback.songAnchor();
    const moves = vi.fn(); oldAnchor!.onMove(moves);
    await s.advance(1000); expect(s.precise.positionMs()).toBe(10000);
    const following = next ? { ...s.np, item: { ...s.np.item, itemId: "next", addedBy: { userId: "other", name: "Other" } }, startedAtServerMs: 11500 } : null;
    if (stageFirst) s.stage("", 2n);
    s.playback.receive(s.state(following));
    if (!stageFirst) s.stage("", 2n);
    expect(oldAnchor!.songPosAt(10)).toBe(10000);
    expect(oldAnchor!.ctxTimeAt(9900)).toBeCloseTo(9.9);
    expect(moves).not.toHaveBeenCalled();
    expect(s.playback.store.getState().presentedNowPlaying).toBe(following);
    await flush();
    if (next) expect(s.playback.songAnchor()!.ctxTimeAt(0)).toBeCloseTo((11500 + d) / 1000);
  });
}
it.each([400, 1500])("stage loss mid-item preserves the performer's scheduled position at D=%s", async (d) => {
  const s = await setup(true, d), anchor = s.playback.songAnchor()!;
  s.stage("", 2n);
  expect(s.precise.positionMs()).toBe(9000);
  expect(anchor.ctxTimeAt(9500)).toBeCloseTo(9.5);
  expect(s.sender.stop).toHaveBeenCalledOnce();
});
it.each(["skip", "delete"])("%s before the natural-end window stops immediately", async () => {
  const s = await setup(false);
  s.playback.receive(s.state(null));
  expect(s.runs[0]!.stop).toHaveBeenCalledOnce();
  expect(s.runs[0]!.drain).not.toHaveBeenCalled();
});
it("leaving the room cancels an already draining receiver immediately", async () => {
  const s = await setup(false, 1500); await s.advance(1000);
  s.stage("", 2n); expect(s.runs[0]!.stop).not.toHaveBeenCalled();
  s.world.store.setState({ status: "offline" });
  expect(s.runs[0]!.stop).toHaveBeenCalledOnce();
});
it("an absent adder joining after song start keeps listener D when the song has no stage", async () => {
  const s = await setup(true, 1500, false);
  expect(s.precise.positionMs()).toBe(7500);
  s.stage("", 1n);
  expect(s.playback.songAnchor()!.ctxTimeAt(9800)).toBeCloseTo(11.3);
  expect(s.sender.start).not.toHaveBeenCalled();
});
