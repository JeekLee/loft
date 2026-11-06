import { create, PerformStateSchema, ServerMessageSchema, type ServerMessage } from "@loft/protocol";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { stubChromiumCapabilities } from "@/shared/lib/browser-support.fixture";

import { createStore } from "zustand/vanilla";

import { createPerform } from "@/entities/perform";
import type { PlaybackSession, PlaybackStoreState } from "@/entities/playback";
import { createVoiceSession, type VoiceSessionOptions } from "@/entities/voice";
import { createWorld } from "@/entities/world";
import { clientEnv } from "@/shared/config/client-env";
import { sharedAudio } from "@/shared/lib/audio";
import { showToast } from "@/shared/ui/toast";

import { createBrowserPerformAudio } from "./perform-adapters";
import { bindPerformSession } from "./perform-binding";

beforeEach(stubChromiumCapabilities);

vi.mock("@/shared/ui/toast", async (load) => ({ ...await load<typeof import("@/shared/ui/toast")>(), showToast: vi.fn() }));
vi.mock("@/shared/lib/codec-delay", () => ({ opusDecoderAdjustment: async () => 0 }));
const finalizers: (() => void)[] = [];
beforeEach(() => {
  vi.useFakeTimers(); vi.mocked(showToast).mockClear();
  vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: true });
});
afterEach(async () => { finalizers.splice(0).forEach((f) => f()); await vi.advanceTimersByTimeAsync(0); vi.useRealTimers(); vi.restoreAllMocks(); vi.unstubAllGlobals(); });
const flush = () => vi.advanceTimersByTimeAsync(0);
function setup(self = true) {
  const nodes: { stop: ReturnType<typeof vi.fn>; disconnect: ReturnType<typeof vi.fn>; port: { postMessage: ReturnType<typeof vi.fn>; close: ReturnType<typeof vi.fn> } }[] = [];
  const tracks: { stop: ReturnType<typeof vi.fn> }[] = [];
  const track = () => { const t = { stop: vi.fn() }; tracks.push(t); return t as unknown as MediaStreamTrack; };
  function node() {
    const t = track();
    const n = { connect: (_to: unknown) => { void _to; return n; }, stop: vi.fn(), disconnect: vi.fn(), start: vi.fn(), gain: { value: 0 }, offset: { value: 0 },
      port: { onmessage: null, postMessage: vi.fn(), close: vi.fn() }, stream: { getTracks: () => [t], getAudioTracks: () => [t] }, buffer: null };
    nodes.push(n); return n;
  }
  const ctx = { sampleRate: 48000, currentTime: 0, destination: {}, createGain: node, createConstantSource: node,
    createMediaStreamSource: node, createMediaStreamDestination: node, createBufferSource: node,
    createBuffer: () => ({ copyToChannel() {} }), audioWorklet: { addModule: vi.fn(async () => {}) } };
  vi.spyOn(sharedAudio, "context").mockReturnValue(ctx as unknown as AudioContext);
  vi.spyOn(sharedAudio, "master").mockImplementation(() => node() as unknown as GainNode);
  const inputs: MediaStreamTrack[] = [];
  const getUserMedia = vi.fn(async () => { const t = track(); inputs.push(t); return { getTracks: () => [t] }; });
  vi.stubGlobal("navigator", { mediaDevices: { getUserMedia } });
  vi.stubGlobal("AudioWorkletNode", class { constructor() { return node(); } });
  const decoders: { close: ReturnType<typeof vi.fn> }[] = [];
  vi.stubGlobal("AudioDecoder", class {
    state = "configured"; close = vi.fn(() => { this.state = "closed"; });
    constructor() { decoders.push(this); } configure() {} decode() {}
  });
  const events: Parameters<VoiceSessionOptions["createRoom"]>[0][] = [];
  let connect!: () => void;
  const gate = new Promise<void>((resolve) => { connect = resolve; });
  const cleanups: ReturnType<typeof vi.fn>[] = [];
  const publish = vi.fn(async () => { const cleanup = vi.fn(async () => {}); cleanups.push(cleanup); return cleanup; });
  const voice = createVoiceSession({ createRoom: (e) => { events.push(e); return {
    connect: () => events.length === 1 ? gate : Promise.resolve(), disconnect() {}, setSubscriptionPermissions() {}, publications: () => [], setSubscribed() {},
    setMicrophoneEnabled: async () => "ok", switchInputDevice: async () => {}, startAudio: async () => {}, publishPerformTrack: publish,
  }; }, fetchToken: async () => ({ token: "fake", url: "fake" }),
    audio: { attach() {}, detach() {}, setGain() {}, canPlayback: () => true, onPlaybackChange: () => () => {}, resume: async () => {}, rms: () => null, dispose() {} },
    devices: { available: () => true, list: async () => [], onChange: () => () => {}, requestPermission: async () => "granted" }, storage: null,
    positions: { getState: () => ({ selfUserId: "me", positions: {} }), subscribe: () => () => {} },
    onUnauthorized() {}, schedule: (fn, ms) => { const t = setTimeout(fn, ms); return () => clearTimeout(t); }, random: () => 0,
  });
  const lease = vi.spyOn(voice, "acquireMicLease");
  const senderHook = vi.spyOn(voice.encodedAudio, "setSenderTransform"), receiverHook = vi.spyOn(voice.encodedAudio, "setReceiverTap");
  const clearInterval = vi.spyOn(globalThis, "clearInterval");
  const anchor = { ctxTimeAt: () => 10, songPosAt: () => 0, onMove: vi.fn(() => vi.fn()) };
  const world = createWorld({ now: () => 0 });
  world.store.setState({ status: "joined", selfUserId: "me", studio: { studioId: "room" } as never });
  const np = { item: { itemId: "song", perform: true, addedBy: { userId: self ? "me" : "other" } }, startedAtServerMs: 1000, delayMs: 500 };
  const store = createStore<PlaybackStoreState>()(() => ({ state: { channelId: "studio:room", nowPlaying: np, upcoming: [] }, alignmentAvailable: true }) as unknown as PlaybackStoreState);
  const playback = { store, alignmentAvailable: () => true, songAnchor: () => anchor, setPerformDelay() {} } as unknown as PlaybackSession;
  let receive!: (m: ServerMessage) => void;
  const perform = createPerform({ getLatency: () => 120, open: async () => true });
  const off = bindPerformSession(perform, world, playback,
    { onMessage: (fn) => { receive = fn; return () => {}; }, send() {} }, createBrowserPerformAudio(playback, voice));
  voice.worldJoined("me");
  const stage = () => receive(create(ServerMessageSchema, { body: { case: "performState", value: create(PerformStateSchema, {
    studioId: "room", itemId: "song", version: 1n, performerUserId: self ? "me" : "other", performerConnected: true,
  }) } }));
  finalizers.push(() => { off(); voice.dispose(); });
  return { perform, ctx, voice, lease, senderHook, receiverHook, clearInterval, world, events, connect, stage, publish, cleanups, getUserMedia, inputs, nodes, decoders, store, anchor };
}
it.each([true, false])("stage before SFU connect waits, then starts the real F7 %s role", async (self) => {
  const s = setup(self); await flush(); s.stage(); await flush();
  expect(s.getUserMedia).not.toHaveBeenCalled(); expect(s.decoders).toHaveLength(0);
  s.connect(); await flush();
  if (self) { expect(s.publish).toHaveBeenCalledOnce(); expect(s.lease).toHaveBeenCalledWith("perform", "suspend"); }
  else expect(s.decoders).toHaveLength(1);
});
for (const reason of ["transient", "removed", "duplicate_identity", "client"] as const) it.each([true, false])(`SFU-only ${reason} cleans real F7 %s and recovery acquires fresh ownership`, async (self) => {
  const s = setup(self); await flush(); s.connect(); await flush(); if (self) await s.voice.enableMic(); s.stage(); await flush();
  const oldInput = s.inputs[0], oldDecoder = s.decoders[0];
  const oldNodes = [...s.nodes]; const oldLease = self ? await s.lease.mock.results[0]!.value : null;
  const release = oldLease ? vi.spyOn(oldLease, "release") : null;
  s.events[0]!.disconnected(reason); await flush();
  if (self) { expect(oldInput!.stop).toHaveBeenCalledOnce(); expect(s.cleanups[0]).toHaveBeenCalledOnce(); expect(release).toHaveBeenCalledOnce(); expect(s.senderHook).toHaveBeenLastCalledWith("perform", null); }
  expect(oldDecoder!.close).toHaveBeenCalledOnce();
  if (!self) {
    const ring = oldNodes.find((n) => n.port.postMessage.mock.calls.some(([v]) => v.type === "stop"));
    expect(s.receiverHook).toHaveBeenLastCalledWith("other", "perform", null); expect(s.clearInterval).toHaveBeenCalled();
    expect(s.anchor.onMove.mock.results[0]!.value).toHaveBeenCalledOnce();
    expect(ring).toBeDefined(); expect(ring!.port.close).toHaveBeenCalledOnce(); expect(ring!.disconnect).toHaveBeenCalledOnce();
  }
  if (reason !== "transient") s.voice.worldJoined("me");
  await vi.advanceTimersByTimeAsync(1000); await flush();
  expect(s.events).toHaveLength(2);
  if (self) { expect(s.publish).toHaveBeenCalledTimes(2); expect(s.lease).toHaveBeenCalledTimes(2); expect(s.inputs[1]).not.toBe(oldInput);
    expect(await s.lease.mock.results[1]!.value).not.toBe(oldLease);
    await oldLease!.release(); expect(s.voice.store.getState().mic).toBe("off");
  }
  else expect(s.decoders).toHaveLength(2);
  expect(s.decoders[1]).not.toBe(oldDecoder); expect(s.world.store.getState().status).toBe("joined");
});
it.each([true, false])("a failed real %s start reports once, ignores unrelated updates, and retries at the next SFU transition", async (self) => {
  const s = setup(self); await flush(); s.connect(); await flush();
  const acquisition = self ? s.getUserMedia : s.ctx.audioWorklet.addModule;
  acquisition.mockRejectedValueOnce(new Error("setup failed")); s.stage(); await flush();
  expect(showToast).toHaveBeenCalledTimes(self ? 1 : 0);
  if (!self) expect(s.perform.store.getState().listenerAlignment).toBe("fallback");
  for (let i = 0; i < 4; i++) s.store.setState({ player: "playing" });
  await flush(); expect(acquisition).toHaveBeenCalledOnce();
  s.events[0]!.reconnecting(); s.events[0]!.reconnected(); await flush();
  expect(acquisition).toHaveBeenCalledTimes(2);
  if (self) expect(s.publish).toHaveBeenCalledOnce(); else expect(s.decoders).toHaveLength(1);
});

it("a rapid SFU reconnect drains the old sender before installing its fresh hook and lease", async () => {
  const s = setup(); await flush(); s.connect(); await flush(); s.stage(); await flush();
  const firstHook = s.senderHook.mock.calls.at(-1)![1];
  s.events[0]!.reconnecting(); s.events[0]!.reconnected(); await flush();
  expect(s.publish).toHaveBeenCalledTimes(2); expect(s.lease).toHaveBeenCalledTimes(2);
  expect(s.senderHook.mock.calls.at(-1)![1]).toEqual(expect.any(Function));
  expect(s.senderHook.mock.calls.at(-1)![1]).not.toBe(firstHook);
  expect(s.cleanups[0]).toHaveBeenCalledOnce();
});

it("real subscribed zero-frame receiver publishes fallback, confirmed recovery and starvation to observable state", async () => {
  const s = setup(false); await flush(); s.connect(); await flush(); s.stage(); await flush();
  s.voice.store.setState({ audible: ["other"], subscribed: ["other"] });
  await vi.advanceTimersByTimeAsync(2995);
  expect(s.perform.store.getState().listenerAlignment).toBe("pending");
  await vi.advanceTimersByTimeAsync(5);
  expect(s.perform.store.getState().listenerAlignment).toBe("fallback");
  const ring = s.nodes.find(n => (n.port as unknown as { onmessage: unknown }).onmessage)!.port as unknown as { onmessage(e: { data: object }): void };
  for (let i = 0; i < 26; i++) {
    ring.onmessage({ data: { type: "scheduled", frames: 960 } });
    ring.onmessage({ data: { type: "played" } });
    await vi.advanceTimersByTimeAsync(20);
  }
  expect(s.perform.store.getState().listenerAlignment).toBe("aligned");
  await vi.advanceTimersByTimeAsync(1000);
  expect(s.perform.store.getState().listenerAlignment).toBe("fallback");
  expect(showToast).not.toHaveBeenCalled();
});
