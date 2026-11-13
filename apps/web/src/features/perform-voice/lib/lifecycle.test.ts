import { beforeEach, expect, it, vi } from "vitest";

import { clientEnv } from "@/shared/config/client-env";
import type { SharedAudio, SongAnchor } from "@/shared/lib/audio";
import { stamp } from "@/shared/lib/perform-audio/opus-padding";
import { recordClientEvent } from "@/shared/lib/telemetry";
import { stubDecoderWorker } from "@/shared/lib/testing/fake-decoder-worker";

import { startPerformReceiver } from "./receiver";
import { startPerformSender } from "./sender";

vi.mock("@/shared/lib/codec-delay", () => ({ opusDecoderAdjustment: async () => 0 }));
vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

function flowing(g: ReturnType<typeof graph>) {
  const ring = g.nodes.find(n => n.port.onmessage)!;
  ring.port.onmessage!({ data: { type: "scheduled", frames: 9600 } });
  ring.port.onmessage!({ data: { type: "played" } });
}
const anchor: SongAnchor = { ctxTimeAt: (p) => 1 + p / 1000, songPosAt: (t) => (t - 1) * 1000, onMove: () => () => {} };
/** Decoder outputs and errors cross the worker boundary asynchronously, as in the browser. */
const delivered = () => vi.advanceTimersByTimeAsync(0);
function deferred<T>() { let resolve!: (v: T) => void; const promise = new Promise<T>((r) => { resolve = r; }); return { promise, resolve }; }
function graph(timestampOffset = 0, deferredDecode = false, throwsDecode = false, workerHasDecoder = true) {
  const nodes: {
    connect: ReturnType<typeof vi.fn>; disconnect: ReturnType<typeof vi.fn>; stop: ReturnType<typeof vi.fn>; start: ReturnType<typeof vi.fn>;
    port: { onmessage: ((e: { data: object }) => void) | null; postMessage: ReturnType<typeof vi.fn>; close: ReturnType<typeof vi.fn> };
  }[] = [];
  function node() {
    const n = { connect: vi.fn((to: unknown) => { void to; return n; }), disconnect: vi.fn(), stop: vi.fn(), start: vi.fn(), offset: { value: 0 }, gain: { value: 0 },
      port: { onmessage: null as ((e: { data: object }) => void) | null, postMessage: vi.fn(), close: vi.fn() },
      stream: { getAudioTracks: () => [track], getTracks: () => [track] }, buffer: null as unknown };
    nodes.push(n); return n;
  }
  const track = { stop: vi.fn() } as unknown as MediaStreamTrack;
  const ctx = { sampleRate: 48000, currentTime: 0, destination: {}, audioWorklet: { addModule: vi.fn(async () => {}) },
    createMediaStreamSource: vi.fn(node), createMediaStreamDestination: node, createGain: node, createConstantSource: node,
    createBufferSource: node, createBuffer: () => ({ copyToChannel: vi.fn() }) };
  const inputTrack = { stop: vi.fn() } as unknown as MediaStreamTrack;
  const open = vi.fn(async () => ({ getTracks: () => [inputTrack] }) as MediaStream);
  const audio = { context: () => ctx, master: node, resume: async () => {}, isRunning: () => true } as unknown as SharedAudio;
  vi.stubGlobal("AudioWorkletNode", class { constructor() { return node(); } });
  const outputs: (() => void)[] = [];
  const decoders: { state: string; close: ReturnType<typeof vi.fn>; error(e: unknown): void }[] = [];
  const FakeDecoder = class {
    state = "configured";
    constructor(readonly init: { output(d: object): void; error(e: unknown): void }) { decoders.push({ state: this.state, close: this.close, error: init.error }); }
    configure() {}
    decode(c: { timestamp: number }) { if (throwsDecode) throw new Error("bad input"); const output = () => this.init.output({ timestamp: c.timestamp + timestampOffset, numberOfFrames: 960, numberOfChannels: 1, sampleRate: 48000, copyTo: (p: Float32Array) => p.fill(0.25), close: vi.fn() }); if (deferredDecode) outputs.push(output); else output(); }
    close = vi.fn(() => { this.state = "closed"; });
  };
  vi.stubGlobal("AudioDecoder", FakeDecoder);
  vi.stubGlobal("EncodedAudioChunk", class { constructor(init: object) { return init; } });
  // The listener ring decodes in a dedicated worker (shared/lib/webcodecs): the real worker source over the fake decoder.
  const { workers, live } = stubDecoderWorker(workerHasDecoder ? { AudioDecoder: FakeDecoder, EncodedAudioChunk: globalThis.EncodedAudioChunk } : {});
  return { audio, ctx, open, nodes, track, inputTrack, decoders, outputs, workers, live };
}
beforeEach(() => { vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: true }); });
it("receiver never decodes an unstamped frame, places stamped PCM via the shared anchor and unmutes fallback", async () => {
  vi.useFakeTimers(); const g = graph();
  let tap: ((f: RTCEncodedAudioFrame) => void) | null = null;
  const hooks = { setSenderTransform: vi.fn(), setReceiverTap: vi.fn((_id, _name, fn) => { tap = fn; }) };
  const mute = vi.fn(); const report = vi.fn();
  let audible = true; let changed = () => {};
  const r = startPerformReceiver({ hooks, performerIdentity: "p", itemId: "i", anchor, audio: g.audio, setNetEqMuted: mute, sendReport: report, audibility: { current: () => audible, subscribe: (fn) => { changed = fn; return () => {}; } } });
  expect(await r.ready).toBe(true);
  const plain = new Uint8Array([0xf8, 0]);
  const frame = (data: Uint8Array, rtpTimestamp = 1000, synchronizationSource = 1) => ({ data: data.slice().buffer, getMetadata: () => ({ rtpTimestamp, synchronizationSource }) }) as RTCEncodedAudioFrame;
  tap!(frame(plain)); await vi.advanceTimersByTimeAsync(50); expect(r.stats().decoded).toBe(0);
  tap!(frame(stamp(plain, 48000))); await vi.advanceTimersByTimeAsync(50);
  expect(r.stats().decoded).toBe(1);
  tap!(frame(stamp(plain, 96000), 10, 2)); await vi.advanceTimersByTimeAsync(50);
  expect(r.stats().decoded).toBe(2);
  const worklet = g.nodes.find((n) => n.port.postMessage.mock.calls.some(([m]) => m.type === "chunk"))!;
  expect(worklet.port.postMessage).toHaveBeenCalledWith(expect.objectContaining({ target: 96000 }), expect.anything());
  flowing(g); audible = false; changed(); expect(worklet.port.postMessage).toHaveBeenCalledWith({ type: "clear" });
  tap!(frame(stamp(plain, 96960), 970, 2)); await vi.advanceTimersByTimeAsync(50);
  expect(r.stats().decoded).toBe(2);
  worklet.port.onmessage!({ data: { marginMs: -10, chunks: 1 } });
  await vi.advanceTimersByTimeAsync(3900); expect(report).toHaveBeenCalledTimes(1);
  expect(report).toHaveBeenCalledWith(expect.objectContaining({ itemId: "i", lateChunks: 1 }));
  g.decoders.at(-1)!.error(new Error("decode")); await delivered(); expect(mute.mock.calls.map(([v]) => v)).toEqual([true, false]);
  expect(tap).toBeNull(); expect(worklet.port.postMessage).toHaveBeenCalledWith({ type: "stop" });
  expect(worklet.port.close).toHaveBeenCalledOnce(); r.stop(); vi.useRealTimers();
});
it("listener ring decodes in a worker, never on the main thread's AudioDecoder (M21 P3)", async () => {
  // Chromium advances an AudioDecoder one packet per turn of its owner's event loop; on a busy page the main-thread
  // decoder falls below real time (live L9: decodeQueueSize 0 → 106, then PRF-decode: backlog). Only the worker may decode.
  vi.useFakeTimers(); const g = graph();
  vi.stubGlobal("AudioDecoder", class { constructor() { throw new Error("main-thread AudioDecoder used"); } });
  let tap: ((f: RTCEncodedAudioFrame) => void) | null = null;
  const hooks = { setSenderTransform: vi.fn(), setReceiverTap: vi.fn((_id, _name, fn) => { tap = fn; }) };
  const onError = vi.fn();
  const r = startPerformReceiver({ hooks, performerIdentity: "p", itemId: "i", anchor, audio: g.audio, onError,
    audibility: { current: () => true, subscribe: () => () => {} }, setNetEqMuted() {}, sendReport() {} });
  expect(await r.ready).toBe(true);
  for (let i = 0; i < 3; i++) tap!({ data: stamp(new Uint8Array([0xf8, 0]), 48000 + i * 960).buffer,
    getMetadata: () => ({ rtpTimestamp: 1000 + i * 960, synchronizationSource: 1 }) } as RTCEncodedAudioFrame);
  await vi.advanceTimersByTimeAsync(100);
  expect(onError).not.toHaveBeenCalled();
  expect(r.stats().decoded).toBe(3); expect(g.workers).toHaveLength(1);
  expect(r.stats().decoderThread).toBe("worker");
  r.stop(); expect(g.workers[0]!.terminate).toHaveBeenCalledOnce(); vi.useRealTimers();
});
it("a worker without AudioDecoder falls back to the main thread, recorded and visible in the receiver stats", async () => {
  vi.useFakeTimers(); vi.mocked(recordClientEvent).mockClear(); const g = graph(0, false, false, false);
  let tap: ((f: RTCEncodedAudioFrame) => void) | null = null;
  const hooks = { setSenderTransform: vi.fn(), setReceiverTap: vi.fn((_id, _name, fn) => { tap = fn; }) };
  const r = startPerformReceiver({ hooks, performerIdentity: "p", itemId: "i", anchor, audio: g.audio, onError: vi.fn(),
    audibility: { current: () => true, subscribe: () => () => {} }, setNetEqMuted() {}, sendReport() {} });
  expect(await r.ready).toBe(true);
  tap!({ data: stamp(new Uint8Array([0xf8, 0]), 48000).buffer, getMetadata: () => ({ rtpTimestamp: 1000, synchronizationSource: 1 }) } as RTCEncodedAudioFrame);
  await vi.advanceTimersByTimeAsync(100);
  expect(r.stats().decoded).toBe(1); expect(r.stats().decoderThread).toBe("main");
  expect(recordClientEvent).toHaveBeenCalledWith("audio_decoder_main_thread", { reason: "unsupported" });
  r.stop(); vi.useRealTimers();
});
it("leaves no decoder worker behind across a session of songs: stop, drain then stop, source change, decoder failure", async () => {
  vi.useFakeTimers(); const g = graph();
  const start = () => {
    let tap: ((f: RTCEncodedAudioFrame) => void) | null = null;
    const hooks = { setSenderTransform: vi.fn(), setReceiverTap: vi.fn((_id, _name, fn) => { tap = fn; }) };
    const r = startPerformReceiver({ hooks, performerIdentity: "p", itemId: "i", anchor, audio: g.audio, onError: vi.fn(),
      audibility: { current: () => true, subscribe: () => () => {} }, setNetEqMuted() {}, sendReport() {} });
    const send = (source: number) => tap!({ data: stamp(new Uint8Array([0xf8, 0]), 48000).buffer,
      getMetadata: () => ({ rtpTimestamp: 1000, synchronizationSource: source }) } as RTCEncodedAudioFrame);
    return { r, send };
  };
  const a = start(); await a.r.ready; a.send(1); await delivered(); expect(g.live()).toBe(1);
  a.r.stop(); expect(g.live()).toBe(0);
  const b = start(); await b.r.ready; b.send(1); b.send(2); await delivered(); expect(g.live()).toBe(1);
  b.r.drain(); expect(g.live()).toBe(1); b.r.stop(); expect(g.live()).toBe(0);
  const c = start(); await c.r.ready; expect(g.live()).toBe(1);
  g.decoders.at(-1)!.error(new Error("decode")); await delivered(); expect(g.live()).toBe(0);
  c.r.stop(); expect(g.workers).toHaveLength(4); expect(g.live()).toBe(0);
  vi.useRealTimers();
});
it("stop during microphone acquisition releases late tracks and restores baseline once", async () => {
  const g = graph(), acquire = deferred<MediaStream>(); const restore = vi.fn();
  const transport = { hooks: { setSenderTransform: vi.fn(), setReceiverTap: vi.fn() }, suspendMicrophone: () => ({ ready: Promise.resolve(), restore }), publishTrack: vi.fn() };
  const s = startPerformSender({ transport, anchor0: anchor, calibratedLatencyMs: 120, audio: g.audio, openMicrophone: () => acquire.promise });
  await Promise.resolve(); const cleanup = s.stop(); acquire.resolve(await g.open());
  await cleanup;
  expect(await s.ready).toBe(false); expect(g.inputTrack.stop).toHaveBeenCalledOnce(); expect(transport.publishTrack).not.toHaveBeenCalled();
  expect(restore).toHaveBeenCalledOnce(); s.stop(); expect(restore).toHaveBeenCalledOnce();
});
it("stop during publication waits for unpublish before restoring mic and never leaves markers running", async () => {
  const g = graph(), published = deferred<() => Promise<void>>(); const order: string[] = [];
  const transport = { hooks: { setSenderTransform: vi.fn(), setReceiverTap: vi.fn() }, suspendMicrophone: () => ({ ready: Promise.resolve(), restore: () => { order.push("restore"); } }),
    publishTrack: vi.fn(() => published.promise) };
  const s = startPerformSender({ transport, anchor0: anchor, calibratedLatencyMs: 0, audio: g.audio, openMicrophone: g.open });
  await vi.waitFor(() => expect(transport.publishTrack).toHaveBeenCalledOnce());
  const cleanup = s.stop(); await Promise.resolve(); expect(order).toEqual([]);
  await vi.waitFor(() => expect(g.track.stop).toHaveBeenCalledOnce());
  published.resolve(async () => { order.push("unpublish"); }); await s.ready; await cleanup;
  expect(order).toEqual(["unpublish", "restore"]); expect(g.track.stop).toHaveBeenCalledOnce();
});
it("flag off creates no audio graph, microphone acquisition, transforms or publications", async () => {
  vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: false });
  const g = graph(); const transport = { hooks: { setSenderTransform: vi.fn(), setReceiverTap: vi.fn() }, suspendMicrophone: vi.fn(), publishTrack: vi.fn() };
  const s = startPerformSender({ transport, anchor0: anchor, calibratedLatencyMs: 0, audio: g.audio, openMicrophone: g.open });
  expect(await s.ready).toBe(false); expect(g.open).not.toHaveBeenCalled(); expect(transport.publishTrack).not.toHaveBeenCalled();
});
it("awaits shared mic lease release on stop and reports restoration failure", async () => {
  const g = graph(); let reject!: (error: Error) => void;
  const release = new Promise<void>((_resolve, fail) => { reject = fail; });
  const onError = vi.fn();
  const transport = { hooks: { setSenderTransform: vi.fn(), setReceiverTap: vi.fn() },
    suspendMicrophone: () => ({ ready: Promise.resolve(), restore: () => release }),
    publishTrack: vi.fn(async () => async () => {}) };
  const s = startPerformSender({ transport, anchor0: anchor, calibratedLatencyMs: 0, audio: g.audio, openMicrophone: g.open, onError });
  await vi.waitFor(() => expect(transport.publishTrack).toHaveBeenCalledOnce());
  let finished = false; const cleanup = s.stop().then(() => { finished = true; });
  await Promise.resolve(); await Promise.resolve(); expect(finished).toBe(false);
  const error = new Error("lease restore denied"); reject(error); await cleanup;
  expect(onError).toHaveBeenCalledOnce();
  expect((onError.mock.calls[0]![0] as AggregateError).errors).toContain(error); expect(await s.ready).toBe(false);
});
it("reports each cleanup failure, continues through lease restoration, and retries failed disposals", async () => {
  const g = graph(), onError = vi.fn(), restore = vi.fn(async () => {});
  const unpublish = vi.fn().mockRejectedValueOnce(new Error("unpublish failed")).mockResolvedValue(undefined);
  const hooks = { setSenderTransform: vi.fn(), setReceiverTap: vi.fn() };
  const transport = { hooks, suspendMicrophone: () => ({ ready: Promise.resolve(), restore }), publishTrack: vi.fn(async () => unpublish) };
  const s = startPerformSender({ transport, anchor0: anchor, calibratedLatencyMs: 0, audio: g.audio, openMicrophone: g.open, onError });
  await vi.waitFor(() => expect(transport.publishTrack).toHaveBeenCalledOnce());
  hooks.setSenderTransform.mockImplementationOnce(() => { throw new Error("hook failed"); });
  vi.mocked(g.inputTrack.stop).mockImplementationOnce(() => { throw new Error("track failed"); });
  await s.stop();
  expect(restore).toHaveBeenCalledOnce(); expect(g.track.stop).toHaveBeenCalledOnce();
  expect(onError).toHaveBeenCalledOnce();
  const failure = onError.mock.calls[0]![0] as AggregateError;
  expect(failure.errors.map((e: Error) => e.message).sort()).toEqual(["hook failed", "track failed", "unpublish failed"]);
  await s.stop();
  expect(unpublish).toHaveBeenCalledTimes(2); expect(g.inputTrack.stop).toHaveBeenCalledTimes(2);
  expect(g.track.stop).toHaveBeenCalledOnce(); expect(restore).toHaveBeenCalledOnce();
});
it("receiver releases NetEq and other resources despite a hook cleanup failure, then retries", async () => {
  const g = graph(), onError = vi.fn(), mute = vi.fn();
  const hooks = { setSenderTransform: vi.fn(), setReceiverTap: vi.fn() };
  const r = startPerformReceiver({ hooks, performerIdentity: "p", itemId: "i", anchor, audio: g.audio,
    audibility: { current: () => true, subscribe: () => () => {} }, setNetEqMuted: mute, sendReport() {}, onError });
  expect(await r.ready).toBe(true);
  flowing(g); hooks.setReceiverTap.mockImplementationOnce(() => { throw new Error("tap detach failed"); });
  r.stop(); expect(mute).toHaveBeenLastCalledWith(false); expect(g.workers[0]!.terminate).toHaveBeenCalledOnce();
  expect(onError).toHaveBeenCalledOnce(); expect((onError.mock.calls[0]![0] as AggregateError).errors).toHaveLength(1);
  r.stop(); expect(hooks.setReceiverTap).toHaveBeenCalledTimes(3); expect(g.workers[0]!.terminate).toHaveBeenCalledOnce();
});

it.each([-1, 1])("associates decoded PCM when WebCodecs rounds timestamp by %s microsecond", async (offset) => {
  vi.useFakeTimers(); const g = graph(offset);
  let tap: ((f: RTCEncodedAudioFrame) => void) | null = null;
  const hooks = { setSenderTransform: vi.fn(), setReceiverTap: vi.fn((_id, _name, fn) => { tap = fn; }) };
  const r = startPerformReceiver({ hooks, performerIdentity: "p", itemId: "i", anchor, audio: g.audio,
    audibility: { current: () => true, subscribe: () => () => {} }, setNetEqMuted() {}, sendReport() {} });
  expect(await r.ready).toBe(true);
  tap!({ data: stamp(new Uint8Array([0xf8, 0]), 48000).buffer, getMetadata: () => ({ rtpTimestamp: 1000 }) } as RTCEncodedAudioFrame);
  await vi.advanceTimersByTimeAsync(50);
  expect(r.stats().decoded).toBe(1);
  expect(g.nodes.some((n) => n.port.postMessage.mock.calls.some(([m]) => m.type === "chunk" && m.target === 96000))).toBe(true);
  r.stop(); vi.useRealTimers();
});

it.each([false, true])("resynchronizes reordered or dropped decoder outputs (drop=%s) and counts pending cleanup", async (drop) => {
  vi.useFakeTimers(); const g = graph(0, true);
  let tap: ((f: RTCEncodedAudioFrame) => void) | null = null;
  const hooks = { setSenderTransform: vi.fn(), setReceiverTap: vi.fn((_id, _name, fn) => { tap = fn; }) };
  const r = startPerformReceiver({ hooks, performerIdentity: "p", itemId: "i", anchor, audio: g.audio,
    audibility: { current: () => true, subscribe: () => () => {} }, setNetEqMuted() {}, sendReport() {} });
  expect(await r.ready).toBe(true);
  for (let i = 0; i < 3; i++) tap!({ data: stamp(new Uint8Array([0xf8, 0]), 48000 + i * 960).buffer,
    getMetadata: () => ({ rtpTimestamp: 1000 + i * 960 }) } as RTCEncodedAudioFrame);
  await vi.advanceTimersByTimeAsync(100);
  g.outputs[1]!(); if (!drop) g.outputs[0]!(); g.outputs[2]!(); await delivered();
  expect(r.stats().decoded).toBe(drop ? 2 : 3);
  expect(r.stats().decoderResyncs).toBeGreaterThan(0);
  const targets = g.nodes.flatMap((n) => n.port.postMessage.mock.calls.filter(([m]) => m.type === "chunk").map(([m]) => m.target));
  expect(targets).toEqual(drop ? [96960, 97920] : [96960, 96000, 97920]);
  r.stop(); expect(r.stats().pendingMetadata).toBe(0); expect(r.stats().drops.cleared).toBe(drop ? 1 : 0);
  vi.useRealTimers();
});

it.each([false, true])("clears metadata on decoder error/reset and rejects stale outputs (throws=%s)", async (throwsDecode) => {
  vi.useFakeTimers(); const g = graph(0, true, throwsDecode);
  let tap: ((f: RTCEncodedAudioFrame) => void) | null = null;
  const hooks = { setSenderTransform: vi.fn(), setReceiverTap: vi.fn((_id, _name, fn) => { tap = fn; }) };
  const onError = vi.fn();
  const r = startPerformReceiver({ hooks, performerIdentity: "p", itemId: "i", anchor, audio: g.audio, onError,
    audibility: { current: () => true, subscribe: () => () => {} }, setNetEqMuted() {}, sendReport() {} });
  await r.ready;
  const frame = (source: number) => ({ data: stamp(new Uint8Array([0xf8, 0]), 48000).buffer,
    getMetadata: () => ({ rtpTimestamp: 1000, synchronizationSource: source }) }) as RTCEncodedAudioFrame;
  tap!(frame(1)); await vi.advanceTimersByTimeAsync(50);
  if (throwsDecode) {
    expect(onError).toHaveBeenCalledOnce(); expect(r.stats().drops.decodeError).toBe(1);
  } else {
    // A new source replaces the decoder; the old worker is terminated, so its late output never reaches the ring.
    tap!(frame(2)); expect(g.workers[0]!.terminate).toHaveBeenCalledOnce(); g.outputs[0]!(); await delivered();
    expect(r.stats().decoded).toBe(0);
    await vi.advanceTimersByTimeAsync(50);
    g.decoders.at(-1)!.error(new Error("decoder failed")); await delivered();
    expect(onError).toHaveBeenCalledOnce();
  }
  expect(r.stats().pendingMetadata).toBe(0); expect(r.stats().drops.cleared).toBeGreaterThan(0);
  r.stop(); vi.useRealTimers();
});

it("drains already received PCM without disconnecting the ring, and authorization loss still clears it immediately", async () => {
  vi.useFakeTimers(); const g = graph();
  let tap: ((f: RTCEncodedAudioFrame) => void) | null = null, changed = () => {};
  const hooks = { setSenderTransform: vi.fn(), setReceiverTap: vi.fn((_id, _name, fn) => { tap = fn; }) };
  let audible = true; const drain = vi.fn();
  const r = startPerformReceiver({ hooks, performerIdentity: "p", itemId: "i", anchor, audio: g.audio,
    setNetEqMuted: vi.fn(), sendReport: vi.fn(), audibility: {
      current: () => audible, drain, subscribe: (fn) => { changed = fn; return () => {}; },
    } });
  expect(await r.ready).toBe(true);
  const oldTap = tap!;
  oldTap({ data: stamp(new Uint8Array([0xf8, 0]), 48000).buffer,
    getMetadata: () => ({ rtpTimestamp: 1000, synchronizationSource: 1 }) } as RTCEncodedAudioFrame);
  await vi.advanceTimersByTimeAsync(50);
  const ring = g.nodes.find((n) => n.port.postMessage.mock.calls.some(([m]) => m.type === "chunk"))!;
  r.drain();
  expect(drain).toHaveBeenCalledOnce(); expect(tap).toBeNull();
  expect(ring.disconnect).not.toHaveBeenCalled();
  expect(ring.port.postMessage).not.toHaveBeenCalledWith({ type: "clear" });
  expect(ring.port.postMessage).not.toHaveBeenCalledWith({ type: "stop" });
  flowing(g); audible = false; changed();
  expect(ring.port.postMessage).toHaveBeenCalledWith({ type: "clear" });
  const next = startPerformReceiver({ hooks, performerIdentity: "p", itemId: "next", anchor, audio: g.audio,
    setNetEqMuted: vi.fn(), sendReport: vi.fn(), audibility: { current: () => true, subscribe: () => () => {} } });
  expect(await next.ready).toBe(true); const nextTap = tap;
  r.stop(); expect(ring.disconnect).toHaveBeenCalledOnce(); expect(tap).toBe(nextTap);
  expect(tap).not.toBeNull(); next.stop(); vi.useRealTimers();
});

it("a script worker failure restores ordinary NetEq output and disposes aligned ownership", async () => {
  vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: true });
  const g = graph(), mute = vi.fn(), onError = vi.fn();
  let broken: (() => void) | undefined;
  const hooks = { setSenderTransform() {}, setReceiverTap: vi.fn((_id: string, _name: string, fn: unknown, error?: () => void) => {
    void _id; void _name;
    if (fn) broken = error;
  }) };
  const receiver = startPerformReceiver({ hooks, performerIdentity: "p", itemId: "i", anchor, audio: g.audio,
    setNetEqMuted: mute, onError, sendReport() {}, audibility: { current: () => true, subscribe: () => () => {} } });
  expect(await receiver.ready).toBe(true);
  expect(mute).not.toHaveBeenCalled(); flowing(g);
  expect(mute).toHaveBeenLastCalledWith(true);
  broken!();
  expect(mute).toHaveBeenLastCalledWith(false);
  expect(onError).toHaveBeenCalledOnce();
  expect(hooks.setReceiverTap).toHaveBeenLastCalledWith("p", "perform", null);
  receiver.stop();
});

it("never mutes without usable worklet PCM, restores a stalled ring, and exempts intentional drain", async () => {
  vi.useFakeTimers();
  const g = graph(), mute = vi.fn();
  let tap: ((f: RTCEncodedAudioFrame) => void) | null = null;
  const r = startPerformReceiver({ hooks: { setSenderTransform() {}, setReceiverTap: (_id, _name, fn) => { tap = fn; } },
    performerIdentity: "p", itemId: "i", anchor, audio: g.audio, setNetEqMuted: mute, sendReport() {},
    audibility: { current: () => true, subscribe: () => () => {} } });
  await r.ready;
  await vi.advanceTimersByTimeAsync(1100); expect(mute).not.toHaveBeenCalled();
  for (let i = 0; i < 10; i++) {
    tap!({ data: new Uint8Array([0xf8, 0]).buffer, getMetadata: () => ({ rtpTimestamp: i * 960 }) } as RTCEncodedAudioFrame);
    await vi.advanceTimersByTimeAsync(20);
  }
  expect(mute).not.toHaveBeenCalled();
  const ring = g.nodes.find(n => n.port.onmessage)!;
  for (let i = 0; i < 26; i++) {
    ring.port.onmessage!({ data: { type: "scheduled", frames: 960 } });
    ring.port.onmessage!({ data: { type: "played" } });
    await vi.advanceTimersByTimeAsync(20);
  }
  expect(mute).toHaveBeenLastCalledWith(true);
  await vi.advanceTimersByTimeAsync(1000); expect(mute).toHaveBeenLastCalledWith(false);
  r.drain(); const calls = mute.mock.calls.length;
  await vi.advanceTimersByTimeAsync(1500); expect(mute).toHaveBeenCalledTimes(calls);
  r.stop(); vi.useRealTimers();
});

it("publishes receiver startup timeout even while worklet loading hangs, and reports explicit failure", async () => {
  vi.useFakeTimers(); const g = graph(), loaded = deferred<void>(), onAlignment = vi.fn();
  g.ctx.audioWorklet.addModule.mockReturnValue(loaded.promise);
  const r = startPerformReceiver({ hooks: { setSenderTransform: vi.fn(), setReceiverTap: vi.fn() }, performerIdentity: "p", itemId: "i", anchor,
    audio: g.audio, audibility: { current: () => true, subscribe: () => () => {} }, setNetEqMuted: vi.fn(), sendReport() {}, onAlignment });
  await vi.advanceTimersByTimeAsync(2995); expect(onAlignment).not.toHaveBeenCalledWith("fallback");
  await vi.advanceTimersByTimeAsync(5); expect(onAlignment).toHaveBeenLastCalledWith("fallback");
  r.stop(); loaded.resolve(); await r.ready; vi.useRealTimers();
});

it("forwards real ring-confirmed alignment, starvation, recovery and decoder failure status", async () => {
  vi.useFakeTimers(); const g = graph(), onAlignment = vi.fn();
  const r = startPerformReceiver({ hooks: { setSenderTransform: vi.fn(), setReceiverTap: vi.fn() }, performerIdentity: "p", itemId: "i", anchor,
    audio: g.audio, audibility: { current: () => true, subscribe: () => () => {} }, setNetEqMuted: vi.fn(), sendReport() {}, onAlignment });
  await r.ready; flowing(g); expect(onAlignment).toHaveBeenLastCalledWith("aligned");
  await vi.advanceTimersByTimeAsync(1000); expect(onAlignment).toHaveBeenLastCalledWith("fallback");
  const ring = g.nodes.find(n => n.port.onmessage)!;
  for (let i = 0; i < 220; i++) {
    ring.port.onmessage!({ data: { type: "scheduled", frames: 960 } });
    ring.port.onmessage!({ data: { type: "played" } });
    await vi.advanceTimersByTimeAsync(20);
  }
  expect(onAlignment).toHaveBeenLastCalledWith("aligned");
  g.decoders.at(-1)!.error(new Error("decoder failure")); await delivered();
  expect(onAlignment).toHaveBeenLastCalledWith("fallback");
  r.stop(); vi.useRealTimers();
});
