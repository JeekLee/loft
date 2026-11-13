import { readFileSync } from "node:fs";
import vm from "node:vm";

import { expect, it, vi } from "vitest";

import { opusWorkerDecoder } from "./codec";

const source = readFileSync(new URL("./opus-decoder.worker.js", import.meta.url), "utf8");
type Init = { output(audio: object): void; error(error: unknown): void };
function load(options: { configureThrows?: boolean; decodeThrows?: boolean } = {}) {
  const posted: { message: { type: string; [key: string]: unknown }; transfer?: unknown[] }[] = [];
  const decoders: { init: Init; chunks: { timestamp: number; data: Uint8Array }[]; configured?: object }[] = [];
  const self = { onmessage: null as ((e: { data: object }) => void) | null,
    postMessage: (message: { type: string }, transfer?: unknown[]) => { posted.push({ message, transfer }); } };
  class AudioDecoder {
    readonly entry: (typeof decoders)[number];
    constructor(init: Init) { this.entry = { init, chunks: [] }; decoders.push(this.entry); }
    configure(config: object) { if (options.configureThrows) throw new Error("unsupported"); this.entry.configured = config; }
    decode(chunk: { timestamp: number; data: Uint8Array }) { if (options.decodeThrows) throw new Error("bad packet"); this.entry.chunks.push(chunk); }
  }
  vm.runInNewContext(source, { self, AudioDecoder, EncodedAudioChunk: class { constructor(init: object) { return init; } }, Float32Array, String });
  return { self, posted, decoders };
}

it("decodes posted packets with a 48 kHz mono Opus decoder and returns PCM in order, transferred", () => {
  const w = load(), data = new Uint8Array([0xf8, 1]);
  expect(w.decoders[0]!.configured).toEqual({ codec: "opus", sampleRate: 48000, numberOfChannels: 1 });
  w.self.onmessage!({ data: { type: "decode", timestamp: 20833, data } });
  expect(w.decoders[0]!.chunks).toEqual([{ type: "key", timestamp: 20833, data }]);
  const close = vi.fn();
  for (const timestamp of [20833, 40833]) w.decoders[0]!.init.output({ timestamp, numberOfFrames: 960, close,
    copyTo: (pcm: Float32Array, options: object) => { expect(options).toEqual({ planeIndex: 0, format: "f32-planar" }); pcm.fill(0.5); } });
  expect(w.posted.map(({ message }) => message.timestamp)).toEqual([20833, 40833]);
  const [first] = w.posted;
  expect(first!.message.type).toBe("output");
  expect(first!.message.pcm).toEqual(new Float32Array(960).fill(0.5));
  expect(first!.transfer).toEqual([(first!.message.pcm as Float32Array).buffer]);
  expect(close).toHaveBeenCalledTimes(2);
});

it.each([
  ["configure", { configureThrows: true }],
  ["decode", { decodeThrows: true }],
])("reports a %s failure once and decodes nothing after it", (_name, options) => {
  const w = load(options);
  w.self.onmessage!({ data: { type: "decode", timestamp: 0, data: new Uint8Array([0xf8]) } });
  w.self.onmessage!({ data: { type: "decode", timestamp: 20000, data: new Uint8Array([0xf8]) } });
  expect(w.posted.map(({ message }) => message.type)).toEqual(["error"]);
});

it("forwards an asynchronous decoder error", () => {
  const w = load();
  w.decoders[0]!.init.error(new Error("EncodingError"));
  expect(w.posted).toEqual([{ message: { type: "error", message: "Error: EncodingError" }, transfer: undefined }]);
});

class FakeWorker {
  static last: FakeWorker;
  onmessage: ((e: { data: object }) => void) | null = null;
  onerror: ((e: { message: string; preventDefault(): void }) => void) | null = null;
  onmessageerror: (() => void) | null = null;
  sent: { message: { type: string; timestamp: number; data: Uint8Array }; transfer: unknown[] }[] = [];
  terminate = vi.fn();
  constructor(readonly url: URL, readonly options: object) { FakeWorker.last = this; }
  postMessage(message: FakeWorker["sent"][number]["message"], transfer: unknown[]) { this.sent.push({ message, transfer }); }
}

it("main-thread wrapper sends a copy of each packet and exposes outputs with the decoder contract", () => {
  vi.stubGlobal("Worker", FakeWorker);
  const output = vi.fn(), error = vi.fn();
  const decoder = opusWorkerDecoder(output, error), worker = FakeWorker.last;
  expect(String(worker.url)).toMatch(/opus-decoder\.worker\.js$/u); expect(worker.options).toEqual({ type: "module" });
  const data = new Uint8Array([0xf8, 7]);
  decoder.decode(data, 20833);
  const [sent] = worker.sent;
  expect(sent!.message).toEqual({ type: "decode", timestamp: 20833, data: new Uint8Array([0xf8, 7]) });
  expect(sent!.message.data.buffer).not.toBe(data.buffer); expect(sent!.transfer).toEqual([sent!.message.data.buffer]);
  worker.onmessage!({ data: { type: "output", timestamp: 20833, pcm: new Float32Array([0.25, -0.25]) } });
  const audio = output.mock.calls[0]![0] as { timestamp: number; numberOfFrames: number; copyTo(p: Float32Array): void };
  const pcm = new Float32Array(2); audio.copyTo(pcm);
  expect(audio).toMatchObject({ timestamp: 20833, numberOfFrames: 2 }); expect(pcm).toEqual(new Float32Array([0.25, -0.25]));
  decoder.close(); expect(decoder.state).toBe("closed"); expect(worker.terminate).toHaveBeenCalledOnce();
  worker.onmessage!({ data: { type: "output", timestamp: 40833, pcm: new Float32Array(2) } });
  expect(output).toHaveBeenCalledOnce(); expect(error).not.toHaveBeenCalled();
  expect(() => decoder.decode(data, 40833)).toThrow(/closed/u);
  vi.unstubAllGlobals();
});

it.each(["error message", "worker error", "message error"])("main-thread wrapper fails once on a %s and terminates", (kind) => {
  vi.stubGlobal("Worker", FakeWorker);
  const error = vi.fn(), decoder = opusWorkerDecoder(vi.fn(), error), worker = FakeWorker.last;
  const fire = () => {
    if (kind === "error message") worker.onmessage!({ data: { type: "error", message: "Error: bad" } });
    else if (kind === "worker error") worker.onerror!({ message: "boom", preventDefault: vi.fn() });
    else worker.onmessageerror!();
  };
  fire(); fire();
  expect(error).toHaveBeenCalledOnce(); expect(String(error.mock.calls[0]![0])).toMatch(/PRF-decode/u);
  expect(decoder.state).toBe("closed"); expect(worker.terminate).toHaveBeenCalledOnce();
  vi.unstubAllGlobals();
});
