import { create, PerformStateSchema, ServerMessageSchema, type ServerMessage } from "@loft/protocol";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { stubChromiumCapabilities } from "@/shared/lib/browser-support.fixture";

import { createStore } from "zustand/vanilla";

import { createPerform } from "@/entities/perform";
import type { PlaybackItem, PlaybackSession, PlaybackStoreState } from "@/entities/playback";
import { createWorld } from "@/entities/world";

import { bindPerformSession, type PerformAudioPorts } from "./perform-binding";

beforeEach(stubChromiumCapabilities);

const item: PlaybackItem = {
  itemId: "song",
  source: "UPLOAD",
  sourceRef: "upload",
  title: "song",
  durationMs: 10000,
  thumbnailUrl: null,
  addedBy: { userId: "me", name: "Me" },
  perform: true,
  lyrics: "LRC",
  hasCover: false,
};
function setup() {
  const world = createWorld({ now: () => 0 });
  world.store.setState({
    status: "joined",
    selfUserId: "me",
    studio: { studioId: "room" } as NonNullable<ReturnType<typeof world.store.getState>["studio"]>,
  });
  const nowPlaying = { item, startedAtServerMs: 1000, delayMs: 500 };
  const store = createStore<PlaybackStoreState>()(() => ({
    channelId: "studio:room",
    state: {
      channelId: "studio:room",
      version: 1n,
      nowPlaying,
      upcoming: [],
      listenerDelayMs: 500,
    },
    presentedNowPlaying: nowPlaying,
    player: "playing",
    volume: 0.8,
    hallVolume: 0.3,
    hallMuted: false,
    preciseFallback: false, alignmentAvailable: true,
  }));
  let receive!: (message: ServerMessage) => void;
  const send = vi.fn();
  const anchor = {
    ctxTimeAt: () => 0,
    songPosAt: () => 0,
    onMove: () => () => {},
  };
  const audio: PerformAudioPorts = {
    anchor: vi.fn(() => anchor),
    sender: { start: vi.fn(), stop: vi.fn() },
    receiver: { start: vi.fn(), stop: vi.fn() },
    setDucking: vi.fn(),
    setGainOverride: vi.fn(),
    requestMicPermission: vi.fn(),
  };
  const perform = createPerform({
    getLatency: () => 120,
    open: async () => true,
  });
  const setPerformDelay = vi.fn();
  const off = bindPerformSession(
    perform,
    world,
    { store, setPerformDelay } as unknown as PlaybackSession,
    {
      send,
      onMessage: (handler) => {
        receive = handler;
        return () => {};
      },
    },
    audio,
  );
  const stage = (performerUserId = "me", itemId = "song", version = 1n) =>
    receive(
      create(ServerMessageSchema, {
        body: {
          case: "performState",
          value: create(PerformStateSchema, {
            studioId: "room",
            version,
            itemId,
            performerUserId,
            talkbackEnabled: true,
            performerConnected: true,
          }),
        },
      }),
    );
  return { world, store, audio, perform, off, stage, send, anchor, setPerformDelay };
}

describe("perform binding against F5/F6/F7/F8 ports", () => {
  it("starts the sender with the SAME anchor and calibration, stops on empty state and restores through sender.stop", () => {
    const s = setup();
    s.stage();
    expect(s.setPerformDelay).toHaveBeenLastCalledWith(0);
    expect(s.audio.sender!.start).toHaveBeenCalledWith({
      itemId: "song",
      anchor: s.anchor,
      latencyMs: 120,
    });
    s.stage("me", "song", 2n);
    expect(s.audio.sender!.start).toHaveBeenCalledTimes(1);
    s.stage("me", "", 3n);
    expect(s.setPerformDelay).toHaveBeenLastCalledWith(0, true);
    expect(s.audio.sender!.stop).toHaveBeenCalledTimes(1);
    s.off();
  });
  it("starts the audience ring and applies 0.4 ducking / NetEq zero, restores on disconnect", () => {
    const s = setup();
    s.stage("other");
    expect(s.audio.receiver!.start).toHaveBeenCalledWith({
      itemId: "song",
      performerId: "other",
      anchor: s.anchor,
      report: expect.any(Function),
      onAlignment: expect.any(Function),
    });
    expect(s.audio.setDucking).toHaveBeenCalledWith(0.4);
    expect(s.audio.setGainOverride).not.toHaveBeenCalled();
    s.world.store.setState({ status: "offline" });
    expect(s.audio.receiver!.stop).toHaveBeenCalledTimes(1);
    expect(s.audio.setDucking).toHaveBeenLastCalledWith(null);
    expect(s.audio.setGainOverride).toHaveBeenLastCalledWith("other", null);
    expect(s.perform.store.getState().active).toBeNull();
    s.off();
  });
  it("waits for item identity to match and stops when playback advances", () => {
    const s = setup();
    s.stage("me", "future");
    expect(s.audio.sender!.start).not.toHaveBeenCalled();
    s.stage("me", "song", 2n);
    s.store.setState({
      state: { ...s.store.getState().state!, nowPlaying: null },
    });
    expect(s.audio.sender!.stop).toHaveBeenCalledTimes(1);
    s.off();
  });
  it("announces each own next perform item once, asks permission, and serializes talkback commands", () => {
    const s = setup();
    const state = { ...s.store.getState().state!, upcoming: [item] };
    s.store.setState({ state });
    s.perform.store.setState({ turnItemId: null });
    s.store.setState({ state: { ...state, version: 2n } });
    expect(s.audio.requestMicPermission).toHaveBeenCalledTimes(1);
    expect(s.perform.store.getState().turnItemId).toBeNull();
    s.perform.hold(true);
    s.perform.hold(false);
    s.perform.setTalkbackEnabled(false);
    expect(s.send.mock.calls.map(([message]) => message.body)).toEqual([
      {
        case: "talkbackHold",
        value: expect.objectContaining({ holding: true }),
      },
      {
        case: "talkbackHold",
        value: expect.objectContaining({ holding: false }),
      },
      {
        case: "setTalkbackEnabled",
        value: expect.objectContaining({ enabled: false }),
      },
    ]);
    s.off();
  });
  it("leaves the normal voice path intact when precise playback falls back", () => {
    const s = setup();
    vi.mocked(s.audio.anchor).mockReturnValue(null);
    s.stage("other");
    expect(s.audio.receiver!.start).not.toHaveBeenCalled();
    expect(s.audio.setGainOverride).not.toHaveBeenCalled();
    s.off();
  });
});

it("clears the turn card when the queued item starts and ignores another channel's queue", () => {
  const s = setup();
  s.store.setState({
    state: { ...s.store.getState().state!, upcoming: [item] },
  });
  expect(s.perform.store.getState().turnItemId).toBe("song");
  s.store.setState({ state: { ...s.store.getState().state!, upcoming: [] } });
  expect(s.perform.store.getState().turnItemId).toBeNull();
  s.store.setState({
    state: {
      ...s.store.getState().state!,
      channelId: "studio:other",
      upcoming: [{ ...item, itemId: "foreign" }],
    },
  });
  expect(s.audio.requestMicPermission).toHaveBeenCalledTimes(1);
  s.off();
});

it("stops the ring on a precise-player fallback and restarts against the shared anchor when ready again", () => {
  const s = setup();
  s.stage("other");
  vi.mocked(s.audio.anchor).mockReturnValue(null);
  s.store.setState({ player: "loading" });
  expect(s.audio.receiver!.stop).toHaveBeenCalledTimes(1);
  expect(s.audio.setGainOverride).toHaveBeenLastCalledWith("other", null);
  vi.mocked(s.audio.anchor).mockReturnValue(s.anchor);
  s.store.setState({ player: "playing" });
  expect(s.audio.receiver!.start).toHaveBeenCalledTimes(2);
  s.off();
});

it("forwards current listener margin reports as 122, ignores reports from a stopped ring", () => {
  const s = setup();
  s.stage("other");
  const options = vi.mocked(s.audio.receiver!.start).mock.calls[0]![0];
  const report = { itemId: "song", chunks: 250, lateChunks: 1, minMarginMs: -5, p01MarginMs: 90 };
  expect(options).toHaveProperty("report");
  (options as typeof options & { report(value: typeof report): void }).report(report);
  expect(s.send).toHaveBeenCalledWith(
    expect.objectContaining({ body: { case: "performMarginReport", value: expect.objectContaining(report) } }),
  );
  s.stage("other", "", 2n);
  (options as typeof options & { report(value: typeof report): void }).report(report);
  expect(s.send).toHaveBeenCalledTimes(1);
  s.off();
});

it("touch-primary never acquires mic or starts sender even for a PC-queued assignment", () => {
  vi.stubGlobal("window", { matchMedia: (query: string) => ({ matches: query === "(pointer: coarse)" }) });
  const s = setup();
  s.store.setState(state => ({ state: { ...state.state!, upcoming: [{ ...item, itemId: "next" }] } }));
  s.stage();
  expect(s.audio.sender!.start).not.toHaveBeenCalled();
  expect(s.audio.requestMicPermission).not.toHaveBeenCalled();
  s.off();
  vi.unstubAllGlobals();
});

it("missing listen APIs keeps NetEq at its ordinary gain without ducking or starting a ring", () => {
  vi.stubGlobal("RTCRtpReceiver", undefined);
  vi.stubGlobal("RTCRtpScriptTransform", undefined);
  const s = setup();
  s.stage("other");
  expect(s.audio.receiver!.start).not.toHaveBeenCalled();
  expect(s.audio.setDucking).not.toHaveBeenCalled();
  expect(s.audio.setGainOverride).not.toHaveBeenCalled();
  s.off();
});

it("missing performing API blocks a queued PC turn after switching browsers", () => {
  vi.stubGlobal("RTCRtpSender", undefined);
  const s = setup();
  s.store.setState({ state: { ...s.store.getState().state!, upcoming: [item] } });
  s.stage();
  expect(s.audio.requestMicPermission).not.toHaveBeenCalled();
  expect(s.audio.sender!.start).not.toHaveBeenCalled();
  s.off();
});

it("publishes per-item listener fallback, recovery and precise fallback with supported APIs", () => {
  const s = setup(); s.stage("other");
  const notify = vi.mocked(s.audio.receiver!.start).mock.calls[0]![0].onAlignment!;
  expect(s.perform.store.getState().listenerAlignment).toBe("pending");
  notify("fallback"); expect(s.perform.store.getState().listenerAlignment).toBe("fallback");
  notify("aligned"); expect(s.perform.store.getState().listenerAlignment).toBe("aligned");
  s.store.setState({ preciseFallback: true });
  expect(s.perform.store.getState().listenerAlignment).toBe("fallback");
  notify("aligned"); expect(s.perform.store.getState().listenerAlignment).toBe("fallback");
  s.store.setState({ preciseFallback: false });
  notify("aligned"); expect(s.perform.store.getState().listenerAlignment).toBe("aligned");
  s.store.setState({ state: { ...s.store.getState().state!, nowPlaying: null } });
  expect(s.perform.store.getState().listenerAlignment).toBe("pending");
  notify("fallback"); expect(s.perform.store.getState().listenerAlignment).toBe("pending");
  s.off();
});

it("bounds startup from subscription even before a precise anchor becomes ready", async () => {
  vi.useFakeTimers();
  const s = setup();
  s.audio.listenerAudible = () => true;
  vi.mocked(s.audio.anchor).mockReturnValue(null);
  s.stage("other");
  await vi.advanceTimersByTimeAsync(2999);
  expect(s.perform.store.getState().listenerAlignment).toBe("pending");
  await vi.advanceTimersByTimeAsync(1);
  expect(s.perform.store.getState().listenerAlignment).toBe("fallback");
  expect(s.audio.receiver!.start).not.toHaveBeenCalled();
  s.off(); vi.useRealTimers();
});

it("does not time out intentional inaudibility and cancels item startup timers on disposal", async () => {
  vi.useFakeTimers(); const s = setup(); let audible = false;
  s.audio.listenerAudible = () => audible;
  vi.mocked(s.audio.anchor).mockReturnValue(null);
  s.stage("other"); await vi.advanceTimersByTimeAsync(4000);
  expect(s.perform.store.getState().listenerAlignment).toBe("pending");
  audible = true; s.store.setState({ player: "loading" });
  await vi.advanceTimersByTimeAsync(2999);
  expect(s.perform.store.getState().listenerAlignment).toBe("pending");
  s.off(); await vi.advanceTimersByTimeAsync(10_000);
  expect(s.perform.store.getState().listenerAlignment).toBe("pending");
  vi.useRealTimers();
});

it("clears fallback on replaying the same item and ignores the retired receiver", () => {
  const s = setup(); s.stage("other");
  const stale = vi.mocked(s.audio.receiver!.start).mock.calls[0]![0].onAlignment!;
  stale("fallback");
  const current = s.store.getState().state!;
  s.store.setState({ state: { ...current, nowPlaying: { ...current.nowPlaying!, startedAtServerMs: 2000 } } });
  expect(s.perform.store.getState().listenerAlignment).toBe("pending");
  stale("fallback"); expect(s.perform.store.getState().listenerAlignment).toBe("pending");
  s.off();
});
