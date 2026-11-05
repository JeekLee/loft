import { describe, expect, it } from "vitest";

import { splitMp3 } from "./mp3-frames";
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

import type { AudioTrackPlayer, NowPlaying, PlaybackMedia } from "@/entities/playback";
import type { SharedAudio } from "@/shared/lib/audio";

import { createPreciseMp3Player, type DecodedAudio } from "./precise-mp3-player";

function harness(options: { late?: boolean; unsupported?: boolean; suspended?: boolean; bytes?: Uint8Array } = {}) {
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
    createBuffer(channels: number, length: number, rate: number) {
      return { numberOfChannels: channels, length, duration: length / rate, sampleRate: rate, copyToChannel: vi.fn() };
    },
    createBufferSource() {
      const source = { start: vi.fn(), stop: vi.fn(), connect: vi.fn(), disconnect: vi.fn(), buffer: null, onended: null };
      sources.push(source); return source;
    },
  };
  const fallback = { load: vi.fn(), play: vi.fn(), seek: vi.fn(), positionMs: () => 1000, setVolume: vi.fn(), stop: vi.fn(),
    analyser: () => null, onEvent: () => () => {}, dispose: vi.fn() } satisfies AudioTrackPlayer;
  let errorCallback: (e: unknown) => void = () => {};
  const decode = vi.fn();
  const close = vi.fn();
  const frames = new Uint8Array(417 * 200);
  for (let i = 0; i < 200; i++) frames.set(frame(), i * 417);
  const resume = vi.fn(() => running ? Promise.resolve() : new Promise<void>(() => {}));
  const player = createPreciseMp3Player({
    audio: { context: () => ctx as unknown as AudioContext, master: () => gain as unknown as GainNode,
      resume, isRunning: () => running } satisfies SharedAudio,
    fallback, now: () => 100000, performanceNow: () => 2000, clockOffset: () => offset,
    fetchBytes: async () => (options.bytes ?? frames).buffer as ArrayBuffer,
    codecs: () => {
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
  return { player, ctx, sources, fallback, decode, close, constant, resume,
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
  const incoming = h.player.prepareAnchor(np, 1500);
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
