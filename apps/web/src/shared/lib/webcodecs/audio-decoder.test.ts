import { afterEach, expect, it, vi } from "vitest";

import { stubDecoderWorker } from "@/shared/lib/testing/fake-decoder-worker";

import { createAudioDecoder, type DecodedAudioData } from "./audio-decoder";

type Init = { output(audio: object): void; error(error: unknown): void };
/** A scripted WebCodecs AudioDecoder: outputs and flushes are released by the test. */
function fakeCodec() {
  const instances: { init: Init; config?: object; chunks: { timestamp: number; data: Uint8Array }[]; flushes: (() => void)[]; closed: boolean }[] = [];
  class AudioDecoder {
    readonly entry: (typeof instances)[number];
    state = "unconfigured";
    constructor(init: Init) { this.entry = { init, chunks: [], flushes: [], closed: false }; instances.push(this.entry); }
    configure(config: object) { this.entry.config = config; this.state = "configured"; }
    decode(chunk: { timestamp: number; data: Uint8Array }) { if (chunk.data.length === 0) throw new Error("empty packet"); this.entry.chunks.push(chunk); }
    flush() { return new Promise<void>((resolve) => this.entry.flushes.push(resolve)); }
    close() { this.entry.closed = true; this.state = "closed"; }
  }
  const emit = (index: number, timestamp: number, channels = 1) => instances[index]!.init.output({ timestamp, numberOfFrames: 4, numberOfChannels: channels, sampleRate: 44100, close: vi.fn(),
    copyTo: (plane: Float32Array, { planeIndex }: { planeIndex: number }) => plane.fill(planeIndex + timestamp / 1000) });
  return { AudioDecoder, EncodedAudioChunk: class { constructor(init: object) { return init; } }, instances, emit };
}
const settle = async () => { for (let i = 0; i < 5; i++) await Promise.resolve(); };
const read = (audio: DecodedAudioData, planeIndex = 0) => { const plane = new Float32Array(audio.numberOfFrames); audio.copyTo(plane, { planeIndex, format: "f32-planar" }); return [...plane]; };
afterEach(() => { vi.unstubAllGlobals(); });

it("decodes in the worker: configure, copied packets, ordered multi-channel outputs, flush after them", async () => {
  const codec = fakeCodec(), { workers } = stubDecoderWorker(codec);
  vi.stubGlobal("AudioDecoder", class { constructor() { throw new Error("main-thread AudioDecoder used"); } });
  const outputs: DecodedAudioData[] = [], error = vi.fn();
  const decoder = createAudioDecoder({ output: (audio) => outputs.push(audio), error });
  expect(workers[0]!.url).toMatch(/audio-decoder\.worker\.js$/u);
  decoder.configure({ codec: "mp3", sampleRate: 44100, numberOfChannels: 2 });
  const packet = new Uint8Array([1, 2, 3]);
  decoder.decode(packet, 26122); decoder.decode(packet, 52244);
  const flushed = vi.fn(); void decoder.flush().then(flushed);
  await settle();
  expect(decoder.thread).toBe("worker"); expect(packet).toEqual(new Uint8Array([1, 2, 3]));
  expect(codec.instances[0]!.config).toEqual({ codec: "mp3", sampleRate: 44100, numberOfChannels: 2 });
  expect(codec.instances[0]!.chunks).toEqual([{ type: "key", timestamp: 26122, data: packet }, { type: "key", timestamp: 52244, data: packet }]);
  codec.emit(0, 26122, 2); codec.emit(0, 52244, 2); codec.instances[0]!.flushes[0]!();
  await settle();
  expect(outputs.map((audio) => [audio.timestamp, audio.numberOfChannels, audio.sampleRate])).toEqual([[26122, 2, 44100], [52244, 2, 44100]]);
  expect(read(outputs[0]!, 1)).toEqual([27.122, 27.122, 27.122, 27.122].map(Math.fround));
  expect(flushed).toHaveBeenCalledOnce(); expect(error).not.toHaveBeenCalled();
  decoder.close(); expect(workers[0]!.terminate).toHaveBeenCalledOnce();
});

it("falls back to a main-thread decoder when the worker has no AudioDecoder, replaying early commands in order", async () => {
  stubDecoderWorker({});
  const main = fakeCodec();
  vi.stubGlobal("AudioDecoder", main.AudioDecoder); vi.stubGlobal("EncodedAudioChunk", main.EncodedAudioChunk);
  const outputs: DecodedAudioData[] = [];
  const decoder = createAudioDecoder({ output: (audio) => outputs.push(audio), error: vi.fn() });
  decoder.configure({ codec: "opus", sampleRate: 48000, numberOfChannels: 1 });
  decoder.decode(new Uint8Array([7]), 20000);
  const flushed = vi.fn(); void decoder.flush().then(flushed);
  expect(decoder.thread).toBe("pending");
  await settle();
  expect(decoder.thread).toBe("main");
  expect(main.instances[0]!.config).toEqual({ codec: "opus", sampleRate: 48000, numberOfChannels: 1 });
  decoder.decode(new Uint8Array([8]), 40000);
  expect(main.instances[0]!.chunks.map((chunk) => [chunk.timestamp, [...chunk.data]])).toEqual([[20000, [7]], [40000, [8]]]);
  main.emit(0, 20000); main.instances[0]!.flushes[0]!(); await settle();
  expect(outputs.map((audio) => audio.timestamp)).toEqual([20000]); expect(flushed).toHaveBeenCalledOnce();
  decoder.close(); expect(main.instances[0]!.closed).toBe(true);
});

it.each(["constructor throws", "fails before ready"])("falls back to the main thread when the worker %s", async (how) => {
  const main = fakeCodec();
  vi.stubGlobal("AudioDecoder", main.AudioDecoder); vi.stubGlobal("EncodedAudioChunk", main.EncodedAudioChunk);
  let failWorker = () => {};
  vi.stubGlobal("Worker", class {
    onerror: ((e: { message: string; preventDefault(): void }) => void) | null = null;
    constructor() { if (how === "constructor throws") throw new Error("CSP"); failWorker = () => this.onerror?.({ message: "load failed", preventDefault: vi.fn() }); }
    postMessage() {} terminate = vi.fn();
  });
  const error = vi.fn();
  const decoder = createAudioDecoder({ output: vi.fn(), error });
  decoder.configure({ codec: "opus", sampleRate: 48000, numberOfChannels: 1 }); decoder.decode(new Uint8Array([1]), 0);
  failWorker();
  expect(decoder.thread).toBe("main"); expect(error).not.toHaveBeenCalled();
  expect(main.instances[0]!.chunks).toHaveLength(1);
});

it.each(["decode error message", "worker crash after ready", "undeliverable message"])("a %s fails once: error path, worker terminated, pending flush rejected, nothing after", async (kind) => {
  const codec = fakeCodec(), { workers } = stubDecoderWorker(codec);
  const output = vi.fn(), error = vi.fn();
  const decoder = createAudioDecoder({ output, error });
  decoder.configure({ codec: "opus", sampleRate: 48000, numberOfChannels: 1 });
  await settle();
  const flush = decoder.flush(); const rejected = vi.fn(); void flush.catch(rejected);
  const worker = workers[0] as unknown as { onerror(e: object): void; onmessageerror(): void };
  if (kind === "decode error message") { decoder.decode(new Uint8Array(0), 0); await settle(); }
  else if (kind === "worker crash after ready") worker.onerror({ message: "crash", preventDefault: vi.fn() });
  else worker.onmessageerror();
  await settle();
  expect(error).toHaveBeenCalledOnce(); expect(decoder.state).toBe("closed");
  expect(workers[0]!.terminate).toHaveBeenCalledOnce(); expect(rejected).toHaveBeenCalledOnce();
  codec.emit(0, 0); await settle();
  expect(output).not.toHaveBeenCalled(); expect(error).toHaveBeenCalledOnce();
  expect(() => decoder.decode(new Uint8Array([1]), 0)).toThrow(/closed/u);
});

it("close terminates the worker, aborts pending flushes and drops late outputs", async () => {
  const codec = fakeCodec(), { workers, live } = stubDecoderWorker(codec);
  const output = vi.fn(), error = vi.fn();
  const decoder = createAudioDecoder({ output, error });
  decoder.configure({ codec: "opus", sampleRate: 48000, numberOfChannels: 1 }); decoder.decode(new Uint8Array([1]), 0);
  const flush = decoder.flush(); await settle();
  codec.emit(0, 0);
  decoder.close(); decoder.close();
  await expect(flush).rejects.toMatchObject({ name: "AbortError" });
  await settle();
  expect(output).not.toHaveBeenCalled(); expect(error).not.toHaveBeenCalled();
  expect(workers[0]!.terminate).toHaveBeenCalledOnce(); expect(live()).toBe(0);
  await expect(decoder.flush()).rejects.toMatchObject({ name: "InvalidStateError" });
});
