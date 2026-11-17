import { describe, expect, it } from "vitest";

import { createAudioElementPlayer } from "./audio-element-player";

import { splitMp3 } from "./mp3-frames";
import { mp3DecoderDelay } from "./mp3-delay";
import { trimDecodedChunk } from "./precise-mp3-player";

const frame = () => { const a = new Uint8Array(417); a.set([255, 251, 144, 64]); return a; };
describe("precise mp3", () => {
  it("splits frames on exact sample boundaries", () => {
    const bytes = new Uint8Array(834); bytes.set(frame()); bytes.set(frame(), 417);
    expect(splitMp3(bytes).map((f) => [f.sample, f.samples, f.sampleRate])).toEqual([[0,1152,44100],[1152,1152,44100]]);
  });
  it("trims encoder + decoder delay and final padding without rounding time", () => {
    expect(trimDecodedChunk(0, 1152, 1105, 3000)).toEqual({ offset: 1105, length: 47, songSample: 0 });
    expect(trimDecodedChunk(1152, 1152, 1105, 3000)).toEqual({ offset: 0, length: 1152, songSample: 47 });
    expect(trimDecodedChunk(3456, 1152, 1105, 3000)).toEqual({ offset: 0, length: 649, songSample: 2351 });
  });
});

import { afterEach, vi } from "vitest";

import { createPlaybackSession, type AudioTrackPlayer, type NowPlaying, type PlaybackMedia } from "@/entities/playback";
import type { SharedAudio } from "@/shared/lib/audio";

import { recordClientEvent } from "@/shared/lib/telemetry";
import { stubDecoderWorker } from "@/shared/lib/testing/fake-decoder-worker";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

import { createPreciseMp3Player, type DecodedAudio } from "./precise-mp3-player";

function harness(options: { clock?: { now: number; performanceNow: number }; browser?: boolean; late?: boolean; unsupported?: boolean; suspended?: boolean; bytes?: Uint8Array; delayed?: boolean; realFallback?: boolean; calibration?: boolean; delayProbe?: (rate: number) => Promise<number> } = {}) {
  vi.useFakeTimers();
  let offset = 0;
  let running = !options.suspended;
  const sources: { start: ReturnType<typeof vi.fn>; stop: ReturnType<typeof vi.fn>; buffer: AudioBuffer | null }[] = [];
  const gain = { gain: { value: 1 }, connect: vi.fn(), disconnect: vi.fn() };
  const constant = { offset: { value: 0 }, start: vi.fn(), stop: vi.fn(), connect: vi.fn(), disconnect: vi.fn() };
  const ctx = {
    currentTime: options.late ? 12 : 10,
    getOutputTimestamp: () => ({ contextTime: 10, performanceTime: 2000 }),
    createGain: () => gain, createAnalyser: () => ({ disconnect: vi.fn() }),
    createConstantSource: () => constant, destination: {},
    createMediaElementSource: () => ({ connect: vi.fn(), disconnect: vi.fn() }),
    createBuffer(channels: number, length: number, rate: number) {
      return { numberOfChannels: channels, length, duration: length / rate, sampleRate: rate, copyToChannel: vi.fn() };
    },
    createBufferSource() {
      const source = { start: vi.fn(), stop: vi.fn(), connect: vi.fn(), disconnect: vi.fn(), buffer: null, onended: null };
      sources.push(source); return source;
    },
  };
  let fallbackEvent: (event: import("@/entities/playback").PlayerEvent, position?: number) => void = () => {};
  const fallback = { load: vi.fn(), play: vi.fn(), seek: vi.fn(), positionMs: () => 1000, setVolume: vi.fn(), stop: vi.fn(),
    analyser: () => null, onEvent: (cb) => { fallbackEvent = cb; return () => {}; }, dispose: vi.fn() } satisfies AudioTrackPlayer;
  let errorCallback: (e: unknown) => void = () => {};
  const decode = vi.fn();
  const close = vi.fn();
  const frames = new Uint8Array(417 * 200);
  for (let i = 0; i < 200; i++) frames.set(frame(), i * 417);
  const resume = vi.fn(() => running ? Promise.resolve() : new Promise<void>(() => {}));
  let deliverBytes: (bytes: ArrayBuffer) => void = () => {};
  const bytesReady = new Promise<ArrayBuffer>(resolve => { deliverBytes = resolve; });
  const element = new EventTarget() as EventTarget & { currentTime: number; paused: boolean; ended: boolean; onended: (() => void) | null };
  Object.assign(element, { currentTime: 0, paused: true, ended: false, onended: null,
    setAttribute: vi.fn(), removeAttribute: vi.fn(), load: vi.fn(),
    play: async () => { element.paused = false; },
    pause: () => { element.paused = true; element.dispatchEvent(new Event("pause")); } });
  const shared: SharedAudio = { context: () => ctx as unknown as AudioContext, master: () => gain as unknown as GainNode,
    resume, isRunning: () => running };
  const realFallback = createAudioElementPlayer({ audio: shared, output: "shared-context", createElement: () => element as unknown as HTMLAudioElement });
  const player = createPreciseMp3Player({
    audio: { context: () => ctx as unknown as AudioContext, master: () => gain as unknown as GainNode,
      resume, isRunning: () => running } satisfies SharedAudio,
    fallback: options.realFallback ? realFallback : fallback, now: () => options.clock?.now ?? 100000, performanceNow: () => options.clock?.performanceNow ?? 2000, clockOffset: () => offset,
    fetchBytes: async () => options.delayed ? bytesReady : (options.bytes ?? frames).buffer as ArrayBuffer,
    decoderDelay: options.browser ? async () => 529 : options.delayProbe ?? (options.calibration ? mp3DecoderDelay : undefined),
    codecs: options.browser ? undefined : () => {
      return { chunk: (_data, timestamp) => timestamp, create(init) {
        if (options.unsupported) throw new Error("unsupported");
        errorCallback = init.error;
        decode.mockImplementation((timestamp: number) => init.output({ timestamp, numberOfFrames: 1152, numberOfChannels: 1, sampleRate: 44100,
          copyTo: vi.fn(), close } satisfies DecodedAudio));
        return { decode, configure: vi.fn(), flush: async () => {}, close: vi.fn() };
      } };
    },
  });
  player.prepare({ startedAtServerMs: 101000, delayMs: 0, item: { durationMs: 200 * 1152 / 44100 * 1000 } } as NowPlaying,
    { audioUrl: "mp3", encoderDelaySamples: 576, encoderPaddingSamples: 1000 } as PlaybackMedia);
  return { player, ctx, sources, fallback, decode, close, constant, resume, element,
    deliver: () => deliverBytes(frames.buffer), fallbackEvent,
    move: (delta = 40) => { offset -= delta; player.refreshAnchor(); },
    unlock: () => { running = true; player.play(); }, fail: () => errorCallback(new Error("mid-song")) };
}
afterEach(() => vi.useRealTimers());

it("schedules sample-contiguous chunks at anchor zero, decodes only three seconds ahead, releases AudioData", async () => {
  const h = harness();
  h.player.load("mp3", 0); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  expect(h.sources[0]!.start).toHaveBeenCalledWith(11, 0);
  for (let i = 1; i < h.sources.length; i++) {
    const prev = h.sources[i - 1]!;
    expect(h.sources[i]!.start.mock.calls[0]![0]).toBeCloseTo(prev.start.mock.calls[0]![0] + prev.buffer!.duration, 10);
  }
  expect(h.decode.mock.calls.length).toBeLessThan(100);
  expect(h.close).toHaveBeenCalledTimes(h.decode.mock.calls.length);
  expect(h.constant.offset.value).toBe(1e-6);
  h.player.dispose(); expect(h.constant.stop).toHaveBeenCalledOnce();
});

it("joins late at the right sample and rebases future chunks when the shared anchor moves", async () => {
  const h = harness({ late: true });
  h.player.load("mp3", 1000); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  const first = h.sources[0]!;
  expect(first.start.mock.calls[0]![0]).toBe(12);
  expect(first.start.mock.calls[0]![1]).toBeGreaterThan(0);
  const next = h.sources[1]!;
  const before = next.start.mock.calls[0]![0] as number;
  const count = h.sources.length;
  h.move();
  expect(first.stop).toHaveBeenCalledOnce();
  expect(next.stop).toHaveBeenCalledOnce();
  expect(h.sources.slice(count).some((source) => Math.abs(Number(source.start.mock.calls[0]![0]) - before - 0.04) < 1e-9)).toBe(true);
  h.player.dispose();
});

it.each([true, false])("falls back and disables alignment on unsupported=%s or a mid-song error", async (unsupported) => {
  const warning = vi.spyOn(console, "warn").mockImplementation(() => {});
  const h = harness({ unsupported });
  const alignment = vi.fn(); h.player.onAlignmentChange(alignment);
  h.player.load("mp3", 0); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  if (!unsupported) { expect(h.player.alignmentAvailable()).toBe(true); h.fail(); }
  expect(h.player.alignmentAvailable()).toBe(false);
  expect(alignment).toHaveBeenLastCalledWith(false);
  expect(h.fallback.load).toHaveBeenCalledWith("mp3", 0);
  expect(h.fallback.play).not.toHaveBeenCalled();
  h.ctx.currentTime = 11;
  await vi.advanceTimersByTimeAsync(1000);
  expect(h.fallback.play).toHaveBeenCalledOnce();
  expect(warning).toHaveBeenCalled();
  h.player.dispose(); warning.mockRestore();
});

/** The browser's mp3 AudioDecoder as the worker sees it: one 1152-sample mono output per packet. */
function workerMp3() {
  const decoded: number[] = [], errors: ((e: unknown) => void)[] = [];
  const AudioDecoder = class {
    state = "unconfigured";
    constructor(readonly init: { output(a: object): void; error(e: unknown): void }) { errors.push(init.error); }
    configure() { this.state = "configured"; }
    decode(chunk: { timestamp: number }) { decoded.push(chunk.timestamp); this.init.output({ timestamp: chunk.timestamp, numberOfFrames: 1152, numberOfChannels: 1, sampleRate: 44100, copyTo: vi.fn(), close: vi.fn() }); }
    async flush() {} close() { this.state = "closed"; }
  };
  return { ...stubDecoderWorker({ AudioDecoder }), decoded, errors };
}
it("decodes the browser's mp3 in a worker, never on the main thread's AudioDecoder (M21 P3)", async () => {
  // Chromium advances an AudioDecoder one packet per turn of its owner's event loop; on a busy page the main-thread
  // backing decoder fell behind (live: decodeQueueSize 100-200, scheduled lead 0, 238 late chunks discarded).
  const w = workerMp3();
  vi.stubGlobal("AudioDecoder", class { constructor() { throw new Error("main-thread AudioDecoder used"); } });
  const warning = vi.spyOn(console, "warn").mockImplementation(() => {});
  const h = harness({ browser: true });
  h.player.load("mp3", 0); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  expect(warning).not.toHaveBeenCalled(); expect(h.fallback.load).not.toHaveBeenCalled();
  expect(h.player.alignmentAvailable()).toBe(true);
  expect(w.workers).toHaveLength(1); expect(w.decoded.length).toBeGreaterThan(0);
  expect(h.sources[0]!.start).toHaveBeenCalledWith(11, 0);
  expect(h.player.decoderThread()).toBe("worker");
  h.player.dispose(); expect(w.live()).toBe(0); expect(h.player.decoderThread()).toBeNull();
  warning.mockRestore(); vi.unstubAllGlobals();
});
it("a worker without AudioDecoder falls back to the main thread, recorded and visible to diagnostics", async () => {
  stubDecoderWorker({}); vi.mocked(recordClientEvent).mockClear();
  const decoded: number[] = [];
  vi.stubGlobal("AudioDecoder", class {
    state = "unconfigured";
    constructor(readonly init: { output(a: object): void }) {}
    configure() { this.state = "configured"; }
    decode(chunk: { timestamp: number }) { decoded.push(chunk.timestamp); this.init.output({ timestamp: chunk.timestamp, numberOfFrames: 1152, numberOfChannels: 1, sampleRate: 44100, copyTo: vi.fn(), close: vi.fn() }); }
    async flush() {} close() { this.state = "closed"; }
  });
  vi.stubGlobal("EncodedAudioChunk", class { constructor(init: object) { return init; } });
  const h = harness({ browser: true });
  h.player.load("mp3", 0); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  expect(h.player.alignmentAvailable()).toBe(true); expect(decoded.length).toBeGreaterThan(0);
  expect(h.player.decoderThread()).toBe("main");
  expect(recordClientEvent).toHaveBeenCalledWith("audio_decoder_main_thread", { reason: "unsupported" });
  h.player.dispose(); vi.unstubAllGlobals();
});
it("keeps at most one decoder worker: terminated on seek, anchor move, track change, stop and dispose", async () => {
  const w = workerMp3();
  const h = harness({ browser: true, late: true });
  h.player.load("mp3", 1000); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  expect(w.workers).toHaveLength(1); expect(w.live()).toBe(1);
  h.player.seek(2000); await vi.advanceTimersByTimeAsync(0);
  expect(w.workers[0]!.terminate).toHaveBeenCalledOnce(); expect(w.workers).toHaveLength(2); expect(w.live()).toBe(1);
  h.move(); await vi.advanceTimersByTimeAsync(0);
  expect(w.workers).toHaveLength(3); expect(w.live()).toBe(1);
  h.player.prepare({ startedAtServerMs: 102000, delayMs: 0, item: { durationMs: 1000 } } as NowPlaying, { audioUrl: "mp3-2" } as PlaybackMedia);
  expect(w.live()).toBe(0);
  const again = () => h.player.prepare({ startedAtServerMs: 101000, delayMs: 0, item: { durationMs: 200 * 1152 / 44100 * 1000 } } as NowPlaying,
    { audioUrl: "mp3", encoderDelaySamples: 576, encoderPaddingSamples: 1000 } as PlaybackMedia);
  again(); h.player.load("mp3", 0); h.player.play(); await vi.advanceTimersByTimeAsync(0);
  expect(w.live()).toBe(1);
  h.player.stop(); expect(w.live()).toBe(0);
  again(); h.player.load("mp3", 0); h.player.play(); await vi.advanceTimersByTimeAsync(0);
  expect(w.live()).toBe(1);
  h.player.dispose(); expect(w.live()).toBe(0);
  vi.unstubAllGlobals();
});
it("a worker decode error takes the existing fallback path and leaves no worker", async () => {
  const w = workerMp3();
  const warning = vi.spyOn(console, "warn").mockImplementation(() => {});
  const h = harness({ browser: true });
  h.player.load("mp3", 0); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  expect(h.player.alignmentAvailable()).toBe(true);
  w.errors.at(-1)!(new Error("EncodingError")); await vi.advanceTimersByTimeAsync(0);
  expect(h.player.alignmentAvailable()).toBe(false); expect(h.fallback.load).toHaveBeenCalledWith("mp3", 0);
  expect(String(warning.mock.calls[0]![1])).toMatch(/EncodingError/u); expect(w.live()).toBe(0);
  h.player.dispose(); warning.mockRestore(); vi.unstubAllGlobals();
});

it("trims final padding after compensating the decoder's synthesis delay", async () => {
  const h = harness();
  h.player.load("mp3", 0); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  h.ctx.currentTime = 15;
  await vi.advanceTimersByTimeAsync(100);
  const last = h.sources.at(-1)!;
  // 1152 - (1000 padding - 529 decoder delay); audible duration stays total - encoder - padding.
  expect(last.buffer!.length).toBe(681);
  expect(last.start.mock.calls[0]![0] + last.buffer!.duration).toBeCloseTo(11 + (200 * 1152 - 576 - 1000) / 44100, 10);
  h.player.dispose();
});

it("stopping aborts an unsupported decoder fallback scheduled before song zero", async () => {
  const warning = vi.spyOn(console, "warn").mockImplementation(() => {});
  const h = harness({ unsupported: true });
  h.player.load("mp3", 0); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  h.player.stop();
  await vi.advanceTimersByTimeAsync(2000);
  expect(h.fallback.play).not.toHaveBeenCalled();
  h.player.dispose(); warning.mockRestore();
});

it("reports autoplay blocked even when Chromium leaves resume() pending until a gesture", async () => {
  const h = harness({ suspended: true });
  const event = vi.fn(); h.player.onEvent(event);
  h.player.load("mp3", 0); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  expect(event).toHaveBeenCalledWith("blocked");
  h.player.dispose();
});

it("resyncs the reviewer's four frames across an embedded empty ID3 tag and corrupt spans", () => {
  const id3 = new Uint8Array([73, 68, 51, 4, 0, 0, 0, 0, 0, 0]);
  for (const span of [id3, new Uint8Array([1, 2, 3, 4, 5])]) {
    const bytes = new Uint8Array([...frame(), ...frame(), ...span, ...frame(), ...frame()]);
    expect(splitMp3(bytes).map((f) => f.sample)).toEqual([0, 1152, 2304, 3456]);
  }
});
it("rejects an unrecoverable interior span rather than returning a shortened stream", () => {
  expect(() => splitMp3(new Uint8Array([...frame(), ...frame(), 1, 2, 3, 4]))).toThrow();
});

it("unlock resumes a failed decoder's context but shares one future fallback deadline", async () => {
  const warning = vi.spyOn(console, "warn").mockImplementation(() => {});
  const h = harness({ unsupported: true, suspended: true });
  h.player.load("mp3", 0); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  h.unlock(); h.unlock();
  expect(h.resume).toHaveBeenCalledTimes(3);
  await vi.advanceTimersByTimeAsync(0);
  expect(vi.getTimerCount()).toBe(1);
  expect(h.fallback.play).not.toHaveBeenCalled();
  h.ctx.currentTime = 11;
  h.ctx.currentTime = 11;
  await vi.advanceTimersByTimeAsync(1000);
  expect(h.fallback.play).toHaveBeenCalledOnce();
  h.player.dispose(); warning.mockRestore();
});
it("a short stream enters fallback instead of claiming aligned silence", async () => {
  const warning = vi.spyOn(console, "warn").mockImplementation(() => {});
  const h = harness({ bytes: frame() });
  h.player.load("mp3", 0); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  expect(h.player.alignmentAvailable()).toBe(false);
  expect(h.fallback.load).toHaveBeenCalled();
  h.player.dispose(); warning.mockRestore();
});
it.each([40, -40])("realigns to the authoritative anchor after a signed %i ms move and rebuilds discarded audio", async (delta) => {
  const h = harness({ late: true });
  h.player.load("mp3", 1000); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  const anchor = h.player.anchor()!;
  const moved = vi.fn(); anchor.onMove(moved);
  const zero = anchor.ctxTimeAt(0);
  const before = h.decode.mock.calls.length;
  h.move(delta);
  h.player.seek(99999); // R15: this must not invent a separate timeline.
  expect(anchor.ctxTimeAt(0)).toBeCloseTo(zero + delta / 1000);
  expect(moved).toHaveBeenCalledTimes(1);
  expect(moved).toHaveBeenCalledWith(expect.closeTo(delta));
  expect(h.decode.mock.calls.length).toBeGreaterThan(before);
  const target = Math.max(0, anchor.songPosAt(h.ctx.currentTime)) / 1000 * 44100 + 1105;
  const prime = Math.max(0, Math.floor(target / 1152) - 12);
  expect(h.decode.mock.calls[before]![0]).toBe(Math.round(prime * 1152 / 44100 * 1e6));
  const rebuilt = h.sources.filter((source) => source.stop.mock.calls.length === 0);
  expect(rebuilt[0]!.start.mock.calls[0]![0]).toBe(h.ctx.currentTime);
  expect(Number(rebuilt[0]!.start.mock.calls[0]![1])).toBeGreaterThan(0);
  expect(h.sources.at(-1)!.start.mock.calls[0]![0]).toBeGreaterThanOrEqual(h.ctx.currentTime);
  h.player.dispose();
});

it.each([undefined, "visible" as const])("refreshAnchor(%s) on one shifted output stamp does not move the anchor; a second one does", async (reason) => {
  const h = harness({ late: true });
  h.player.load("mp3", 1000); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  const moved = vi.fn(); h.player.anchor()!.onMove(moved);
  // A fresh output stamp 40 ms later than the earlier ones: a single reading is outvoted, by the earlier stamps on a
  // pump and by the mapping in force when the tab becomes visible (stamps from before hiding are dropped).
  h.ctx.getOutputTimestamp = () => ({ contextTime: 10.54, performanceTime: 2500 });
  h.player.refreshAnchor(reason);
  expect(moved).not.toHaveBeenCalled();
  // The next pump's fresh stamp confirms the shift: one move.
  h.ctx.getOutputTimestamp = () => ({ contextTime: 10.64, performanceTime: 2600 });
  h.player.refreshAnchor();
  expect(moved).toHaveBeenCalledExactlyOnceWith(expect.closeTo(40));
  h.player.dispose();
});

it("moves song position backward beyond already-decoded PCM and rebuilds it without a fake seek event", async () => {
  const h = harness(); h.player.load("mp3", 0); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  h.ctx.currentTime = 15;
  await vi.advanceTimersByTimeAsync(100);
  const anchor = h.player.anchor()!;
  const moved = vi.fn(); anchor.onMove(moved);
  const before = h.decode.mock.calls.length;
  // Positive mapping movement means this client now hears an earlier song position.
  h.move(4000);
  expect(anchor.songPosAt(15)).toBeCloseTo(0);
  expect(h.decode.mock.calls[before]![0]).toBe(0);
  expect(h.sources.at(-1)!.start.mock.calls[0]![0]).toBeGreaterThan(15);
  h.player.seek(-123456);
  expect(moved).toHaveBeenCalledTimes(1);
  expect(moved).toHaveBeenCalledWith(expect.closeTo(4000));
  h.player.dispose();
});

it("prepares an incoming shared anchor without moving/stopping outgoing scheduled sources, then adopts that exact mapping", async () => {
  const h = harness(); h.player.load("mp3", 0); h.player.play(); await vi.advanceTimersByTimeAsync(0);
  const old = h.player.anchor()!, sources = [...h.sources];
  const np = { item: { itemId: "next", durationMs: 5000 }, startedAtServerMs: 108000, delayMs: 1500 } as NowPlaying;
  const incoming = h.player.prepareAnchor(np, 1500)!;
  expect(incoming).not.toBe(old); expect(incoming.ctxTimeAt(0)).toBeCloseTo(19.5);
  expect(h.player.anchor()).toBe(old);
  expect(sources.every((source) => source.stop.mock.calls.length === 0)).toBe(true);
  h.move(40); expect(incoming.ctxTimeAt(0)).toBeCloseTo(19.54);
  const count = h.sources.length; h.ctx.currentTime = 19.4;
  h.player.prepare(np, { audioUrl: "mp3", encoderDelaySamples: 576, encoderPaddingSamples: 1000 } as PlaybackMedia, 1500);
  expect(h.player.anchor()).toBe(incoming);
  h.player.load("mp3", 0); h.player.play(); await vi.advanceTimersByTimeAsync(0);
  expect(h.sources[count]!.start.mock.calls[0]![0]).toBeCloseTo(incoming.ctxTimeAt(0));
  h.player.dispose();
});

describe("session with the real precise adapter", () => {
  function sessionHarness(options: { delayed?: boolean; unsupported?: boolean; realFallback?: boolean } = {}) {
    const h = harness(options);
    let now = 100000;
    const native = { ...h.fallback, keepAlive: vi.fn(), onEvent: () => () => {} };
    const fetchMedia = vi.fn(async () => ({ audioUrl: "mp3", expiresAt: 999999, encoderDelaySamples: 576, encoderPaddingSamples: 0, coverUrl: null }));
    const session = createPlaybackSession({ now: () => now, clockOffset: () => 0, requestPlayback: vi.fn(),
      fetchMedia, audio: native, preciseAudio: h.player,
      unlock: { report: vi.fn(), clear: vi.fn() }, storage: null });
    const np = { startedAtServerMs: 101000, delayMs: 0, item: { itemId: "perform", source: "UPLOAD", sourceRef: "upload",
      title: "Perform", durationMs: 5000, perform: true } } as NowPlaying;
    session.setChannel("studio:test");
    session.receive({ channelId: "studio:test", version: 1n, listenerDelayMs: 0, upcoming: [], nowPlaying: np });
    return { ...h, session, native, fetchMedia, advance(ms: number) { now += ms; h.ctx.currentTime += ms / 1000; } };
  }
  it("keeps native continuity through delayed bytes and future anchor until decoded audio is audible", async () => {
    const h = sessionHarness({ delayed: true });
    await vi.advanceTimersByTimeAsync(0);
    expect(h.session.store.getState().player).toBe("playing");
    expect(h.native.keepAlive).toHaveBeenLastCalledWith(true);
    h.deliver(); await vi.advanceTimersByTimeAsync(0);
    expect(h.sources.length).toBeGreaterThan(0);
    expect(h.native.keepAlive).toHaveBeenLastCalledWith(true);
    h.advance(1000); await vi.advanceTimersByTimeAsync(100);
    expect(h.native.keepAlive).toHaveBeenLastCalledWith(false);
    h.session.visibilityChanged(true); h.session.recover("media-play");
    expect(h.fetchMedia).toHaveBeenCalledOnce();
    expect(h.player.alignmentAvailable()).toBe(true);
    h.session.setChannel(null);
    expect(h.native.keepAlive).toHaveBeenLastCalledWith(false);
    h.session.dispose();
  });
  it.each(["interrupted", "ended"] as const)("recovers fallback %s at the current timeline and on return/media play", async event => {
    vi.spyOn(console, "warn").mockImplementation(() => {});
    const h = sessionHarness({ unsupported: true });
    await vi.advanceTimersByTimeAsync(0);
    h.advance(1000); await vi.advanceTimersByTimeAsync(1000);
    h.fallbackEvent("playing");
    h.advance(500);
    h.fallbackEvent(event, 100);
    await vi.advanceTimersByTimeAsync(0);
    expect(h.fallback.load.mock.calls.length).toBeGreaterThan(1);
    expect(h.fallback.seek).toHaveBeenLastCalledWith(500);
    // A second interruption stays bounded by the automatic item backoff.
    h.fallbackEvent(event, 100);
    expect(h.session.store.getState().player).toBe("unplayable");
    h.advance(2500); h.session.visibilityChanged(true);
    await vi.advanceTimersByTimeAsync(0);
    expect(h.fallback.seek).toHaveBeenLastCalledWith(3000);
    h.fallbackEvent(event, 100); h.session.recover("media-play");
    await vi.advanceTimersByTimeAsync(0);
    expect(h.fallback.seek).toHaveBeenLastCalledWith(3000);
    h.session.dispose(); vi.restoreAllMocks();
  });
  it.each(["pause", "stalled", "ended"])("recovers a real fallback element's %s without reacting to requested stop", async event => {
    vi.spyOn(console, "warn").mockImplementation(() => {});
    const h = sessionHarness({ unsupported: true, realFallback: true });
    await vi.advanceTimersByTimeAsync(0);
    h.advance(1000); await vi.advanceTimersByTimeAsync(1000);
    expect(h.session.store.getState().player).toBe("playing");
    h.advance(700); h.element.currentTime = 0.1;
    if (event === "ended") h.element.onended?.();
    else { if (event === "pause") h.element.paused = true; h.element.dispatchEvent(new Event(event)); }
    await vi.advanceTimersByTimeAsync(0);
    expect(h.session.store.getState().player).toBe("playing");
    expect(h.element.currentTime).toBeCloseTo(0.7);
    h.session.setChannel(null);
    expect(h.session.store.getState().player).toBe("idle");
    h.session.dispose();
    vi.restoreAllMocks();
  });

  it("preserves natural completion of the real fallback at the timeline end", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => {});
    const h = sessionHarness({ unsupported: true, realFallback: true });
    await vi.advanceTimersByTimeAsync(0);
    h.advance(1000); await vi.advanceTimersByTimeAsync(1000);
    h.advance(5000); h.element.currentTime = 5; h.element.ended = true;
    h.element.onended?.();
    h.session.visibilityChanged(true); h.session.recover("media-play");
    await vi.advanceTimersByTimeAsync(0);
    expect(h.fetchMedia).toHaveBeenCalledOnce();
    expect(h.native.keepAlive).toHaveBeenLastCalledWith(true);
    h.session.dispose(); vi.restoreAllMocks();
  });

});

it("keeps native anchor unavailable until a pending probe expires, then schedules with the 529 reference", async () => {
  const fetch = vi.fn(() => new Promise<Response>(() => {})); vi.stubGlobal("fetch", fetch);
  const h = harness({ calibration: true });
  h.player.load("mp3", 0); h.player.play();
  await vi.advanceTimersByTimeAsync(1999);
  expect(h.player.anchor()).toBeNull(); expect(h.player.prepareAnchor({ item: { itemId: "next" } } as NowPlaying, 500)).toBeNull();
  expect(h.sources).toHaveLength(0);
  await vi.advanceTimersByTimeAsync(1);
  expect(h.player.anchor()).not.toBeNull(); expect(h.player.usingFallback()).toBe(false);
  expect(h.sources[0]!.buffer!.length).toBe(47); // 1152 - (576 + 529)
  expect(h.sources[0]!.start).toHaveBeenCalledWith(11, 0);
  expect((fetch.mock.calls[0] as unknown as [string, RequestInit])[1].signal!.aborted).toBe(true);
  h.player.dispose();
});
it("does not establish a stale anchor after stopping during calibration", async () => {
  vi.stubGlobal("fetch", vi.fn(() => new Promise<Response>(() => {})));
  const h = harness({ calibration: true }); h.player.load("mp3", 0); h.player.play();
  await vi.advanceTimersByTimeAsync(10); h.player.stop();
  await vi.advanceTimersByTimeAsync(2000);
  expect(h.player.anchor()).toBeNull(); expect(h.sources).toHaveLength(0); h.player.dispose();
});

it("keeps ordinary fallback available for invalid media without establishing an uncalibrated anchor", async () => {
  const h = harness({ calibration: true, bytes: new Uint8Array(0) });
  h.player.load("mp3", 0); h.player.play(); await vi.advanceTimersByTimeAsync(0);
  expect(h.player.usingFallback()).toBe(true); expect(h.player.anchor()).toBeNull();
  expect(h.fallback.load).toHaveBeenCalledWith("mp3", 0); h.player.dispose();
});

it("applies a pending delay update to a previously prepared incoming mapping after calibration", async () => {
  let resolve!: (delay: number) => void;
  const delayProbe = vi.fn().mockResolvedValueOnce(529).mockImplementation(() => new Promise<number>(done => { resolve = done; }));
  const h = harness({ delayProbe }); h.player.load("mp3", 0); h.player.play(); await vi.advanceTimersByTimeAsync(0);
  const np = { item: { itemId: "next", durationMs: 5000 }, startedAtServerMs: 108000, delayMs: 1500 } as NowPlaying;
  const incoming = h.player.prepareAnchor(np, 1500)!;
  expect(incoming.ctxTimeAt(0)).toBeCloseTo(19.5);
  h.player.prepare(np, { audioUrl: "mp3", encoderDelaySamples: 576, encoderPaddingSamples: 1000 } as PlaybackMedia, 1500);
  h.player.setDelay(750); h.player.load("mp3", 0); h.player.play(); await vi.advanceTimersByTimeAsync(0);
  expect(h.player.anchor()).toBeNull(); resolve(529); await vi.advanceTimersByTimeAsync(0);
  expect(h.player.anchor()).toBe(incoming); expect(incoming.ctxTimeAt(0)).toBeCloseTo(18.75);
  h.player.dispose();
});

it("F7: render readiness does not mean the output deadline has passed", async () => {
  const clock = { now: 100000, performanceNow: 2000 };
  const h = harness({ clock });
  h.player.load("mp3", 0); h.player.play();
  await vi.advanceTimersByTimeAsync(0);
  const zero = h.player.anchor()!.ctxTimeAt(0);
  expect(zero).toBe(11);
  // Same output mapping (contextTime - performanceTime/1000 = 8), but the render head is 40ms ahead of output.
  clock.now = 100970; clock.performanceNow = 2970;
  h.ctx.currentTime = 11.01;
  h.ctx.getOutputTimestamp = () => ({ contextTime: 10.97, performanceTime: 2970 });
  await vi.advanceTimersByTimeAsync(100);
  expect(h.player.isAudible()).toBe(true);
  expect(h.sources[0]!.start.mock.calls[0]![0]).toBe(zero);
  // F7: the old wall/output-clock assertion rejects this valid schedule. The render-clock oracle accepts it.
  expect(clock.now).toBeLessThan(101000);
  expect(h.ctx.getOutputTimestamp().contextTime).toBeLessThan(zero);
  expect(h.ctx.currentTime).toBeGreaterThanOrEqual(zero);
  for (const source of h.sources) expect(source.start.mock.calls[0]![0]).toBeGreaterThanOrEqual(zero);
  h.player.dispose();
});
