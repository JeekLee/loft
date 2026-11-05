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

function harness(options: { late?: boolean; unsupported?: boolean; suspended?: boolean } = {}) {
  vi.useFakeTimers();
  let offset = 0;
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
  const player = createPreciseMp3Player({
    audio: { context: () => ctx as unknown as AudioContext, master: () => gain as unknown as GainNode,
      resume: () => options.suspended ? new Promise<void>(() => {}) : Promise.resolve(), isRunning: () => !options.suspended } satisfies SharedAudio,
    fallback, now: () => 100000, performanceNow: () => 2000, clockOffset: () => offset,
    fetchBytes: async () => frames.buffer,
    codecs: () => {
      if (options.unsupported) throw new Error("unsupported");
      return { chunk: () => null, create(init) {
        errorCallback = init.error;
        decode.mockImplementation(() => init.output({ numberOfFrames: 1152, numberOfChannels: 1, sampleRate: 44100,
          copyTo: vi.fn(), close } satisfies DecodedAudio));
        return { decode, configure: vi.fn(), flush: async () => {}, close: vi.fn() };
      } };
    },
  });
  player.prepare({ startedAtServerMs: 101000, delayMs: 0 } as NowPlaying,
    { audioUrl: "mp3", encoderDelaySamples: 576, encoderPaddingSamples: 1000 } as PlaybackMedia);
  return { player, ctx, sources, fallback, decode, close, constant,
    move: () => { offset = -40; player.refreshAnchor(); }, fail: () => errorCallback(new Error("mid-song")) };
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
  expect(first.stop).not.toHaveBeenCalled();
  expect(next.stop).toHaveBeenCalledOnce();
  expect(h.sources[count]!.start.mock.calls[0]![0]).toBeCloseTo(before + 0.04, 10);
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
