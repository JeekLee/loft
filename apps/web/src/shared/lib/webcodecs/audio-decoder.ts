/** WebCodecs Audio types are not yet part of TypeScript's DOM declarations. */
import { recordClientEvent } from "@/shared/lib/telemetry";

export type DecodedAudioData = {
  timestamp: number; numberOfFrames: number; numberOfChannels: number; sampleRate: number;
  copyTo(destination: Float32Array, options: { planeIndex: number; format: "f32-planar" }): void;
  close(): void;
};
export type AudioDecoderConfig = { codec: string; sampleRate: number; numberOfChannels: number };
export type AudioDecoderInit = { output(audio: DecodedAudioData): void; error(error: unknown): void };
/** One continuous decode stream. Outputs arrive in decode order; after error() or close() nothing more is delivered. */
export type ContinuousAudioDecoder = {
  readonly state: "open" | "closed";
  /** Where decoding runs: the worker, or this thread when the worker has no AudioDecoder (or cannot start). */
  readonly thread: "pending" | "worker" | "main";
  configure(config: AudioDecoderConfig): void;
  decode(data: Uint8Array, timestampUs: number): void;
  flush(): Promise<void>;
  close(): void;
};
type Native = { state: string; configure(c: AudioDecoderConfig): void; decode(chunk: unknown): void; flush(): Promise<void>; close(): void };
type Command = { type: "configure"; config: AudioDecoderConfig } | { type: "decode"; timestamp: number; data: Uint8Array<ArrayBuffer> } | { type: "flush"; id: number };
type FromWorker = { type: "ready"; supported: boolean } | { type: "flushed"; id: number } | { type: "error"; message: string }
  | { type: "output"; timestamp: number; numberOfFrames: number; numberOfChannels: number; sampleRate: number; planes: Float32Array[] };

const createWorker = () => new Worker(new URL("./audio-decoder.worker.js", import.meta.url), { type: "module" });
function mainThreadDecoder(init: AudioDecoderInit) {
  const api = globalThis as unknown as { AudioDecoder?: new (init: AudioDecoderInit) => Native; EncodedAudioChunk: new (init: object) => unknown };
  if (!api.AudioDecoder) throw new Error("AudioDecoder unavailable");
  const decoder = new api.AudioDecoder(init);
  return {
    configure: (config: AudioDecoderConfig) => decoder.configure(config),
    decode: (data: Uint8Array, timestamp: number) => decoder.decode(new api.EncodedAudioChunk({ type: "key", timestamp, data })),
    flush: () => decoder.flush(),
    close: () => { if (decoder.state !== "closed") decoder.close(); },
  };
}

/**
 * Continuous decoding in a dedicated worker (M21 P3, ADR-0017). Chromium's AudioDecoder keeps one decode in flight and
 * needs a turn of its owner's event loop per packet: on a busy main thread (task-queue cycle above the packet length) it
 * falls below real time and its backlog never drains. Commands sent before the worker reports are kept; when the
 * worker has no AudioDecoder or cannot start, they are replayed in order on a main-thread decoder (same contract).
 * That fallback is the path this fix exists to avoid, so it is never silent: `audio_decoder_main_thread` with the reason,
 * and `thread` is reported in the ring's and the player's diagnostics.
 */
export type MainThreadReason = "unsupported" | "worker_failed" | "constructor_threw";
export function createAudioDecoder(init: AudioDecoderInit): ContinuousAudioDecoder {
  let state: "open" | "closed" = "open", thread: "pending" | "worker" | "main" = "pending";
  let worker: Worker | null = null, main: ReturnType<typeof mainThreadDecoder> | null = null;
  const early: Command[] = [];
  const flushes = new Map<number, { resolve(): void; reject(error: unknown): void }>();
  let nextFlush = 0;
  const settleFlushes = (error: unknown) => { for (const flush of flushes.values()) flush.reject(error); flushes.clear(); };
  const stopWorker = () => { if (worker) { worker.onmessage = null; worker.onerror = null; worker.onmessageerror = null; worker.terminate(); worker = null; } };
  const fail = (error: unknown) => {
    if (state === "closed") return;
    state = "closed"; stopWorker(); main?.close(); settleFlushes(error); init.error(error);
  };
  const run = (command: Command) => {
    if (command.type === "configure") main!.configure(command.config);
    else if (command.type === "decode") main!.decode(command.data, command.timestamp);
    else {
      const { id } = command;
      main!.flush().then(() => { flushes.get(id)?.resolve(); flushes.delete(id); }, (error: unknown) => { flushes.get(id)?.reject(error); flushes.delete(id); });
    }
  };
  const toMainThread = (reason: MainThreadReason, detail?: string) => {
    if (state === "closed") return;
    stopWorker(); thread = "main";
    recordClientEvent("audio_decoder_main_thread", detail === undefined ? { reason } : { reason, detail });
    try {
      main = mainThreadDecoder({ output: (audio) => { if (state === "open") init.output(audio); }, error: fail });
      for (const command of early.splice(0)) run(command);
    } catch (error) { fail(error); }
  };
  const send = (command: Command) => {
    if (state === "closed") throw new Error("AudioDecoder closed");
    if (thread === "main") { run(command); return; }
    // `command.data` is decode()'s own copy (the caller may reuse its buffer). While the worker has not reported, that
    // copy is also kept for a main-thread replay, so it is cloned to the worker rather than transferred: one explicit
    // copy plus the structured clone postMessage makes (an implicit second copy, only for the few packets sent before
    // the worker reports), and never a use-after-transfer. Once the worker is confirmed, the copy is transferred.
    if (thread === "pending") early.push(command);
    if (!worker) return;
    if (command.type === "decode" && thread === "worker") worker.postMessage(command, [command.data.buffer]);
    else worker.postMessage(command);
  };
  try { worker = createWorker(); }
  catch (error) {
    worker = null;
    // Asynchronous like every other outcome: a failure never re-enters the caller before createAudioDecoder returns.
    queueMicrotask(() => toMainThread("constructor_threw", String(error)));
  }
  if (worker) {
    worker.onmessage = ({ data }: MessageEvent<FromWorker>) => {
      if (state === "closed") return;
      if (data.type === "ready") {
        if (data.supported) { thread = "worker"; early.length = 0; } else toMainThread("unsupported");
      } else if (data.type === "output") {
        const { planes } = data;
        init.output({ timestamp: data.timestamp, numberOfFrames: data.numberOfFrames, numberOfChannels: data.numberOfChannels, sampleRate: data.sampleRate,
          copyTo: (destination, { planeIndex }) => destination.set(planes[planeIndex]!.subarray(0, destination.length)), close: () => {} });
      } else if (data.type === "flushed") { flushes.get(data.id)?.resolve(); flushes.delete(data.id); }
      else fail(new Error(`AudioDecoder worker: ${data.message}`));
    };
    worker.onerror = (event) => {
      event.preventDefault();
      if (thread === "pending") toMainThread("worker_failed", event.message); else fail(new Error(`AudioDecoder worker failed: ${event.message}`));
    };
    worker.onmessageerror = () => fail(new Error("AudioDecoder worker: undeliverable message"));
  }
  return {
    get state() { return state; },
    get thread() { return thread; },
    configure: (config) => send({ type: "configure", config }),
    decode: (data, timestampUs) => send({ type: "decode", timestamp: timestampUs, data: data.slice() }),
    flush: () => {
      if (state === "closed") return Promise.reject(new DOMException("AudioDecoder closed", "InvalidStateError"));
      const id = ++nextFlush;
      const done = new Promise<void>((resolve, reject) => flushes.set(id, { resolve, reject }));
      send({ type: "flush", id });
      return done;
    },
    close: () => {
      if (state === "closed") return;
      state = "closed"; stopWorker(); main?.close();
      settleFlushes(new DOMException("AudioDecoder closed", "AbortError"));
    },
  };
}
