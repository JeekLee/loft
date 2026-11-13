/** WebCodecs Audio types are not yet part of TypeScript's DOM declarations. */
export type DecodedAudio = { timestamp: number; numberOfFrames: number; copyTo(p: Float32Array<ArrayBuffer>, options: { planeIndex: number; format: string }): void; close(): void };
export type Decoder = { readonly state: string; decode(data: Uint8Array<ArrayBuffer>, timestampUs: number): void; close(): void };
type NativeDecoder = { state: string; configure(c: object): void; decode(chunk: unknown): void; close(): void };
const OPUS = { codec: "opus", sampleRate: 48000, numberOfChannels: 1 };

/** Main-thread WebCodecs decoder. Short-lived uses only (sender lock calibration): see opusWorkerDecoder. */
export function opusDecoder(output: (audio: DecodedAudio) => void, error: (error: unknown) => void): Decoder {
  const api = globalThis as unknown as { AudioDecoder: new (init: object) => NativeDecoder; EncodedAudioChunk: new (init: object) => unknown };
  const decoder = new api.AudioDecoder({ output, error });
  decoder.configure(OPUS);
  return {
    get state() { return decoder.state; },
    decode: (data, timestampUs) => decoder.decode(new api.EncodedAudioChunk({ type: "key", timestamp: timestampUs, data })),
    close: () => decoder.close(),
  };
}

type WorkerMessage = { type: "output"; timestamp: number; pcm: Float32Array<ArrayBuffer> } | { type: "error"; message: string };
/**
 * Continuous decoding in a dedicated worker (M21 P3, ADR-0017). Chromium's AudioDecoder keeps one decode in flight and
 * needs a turn of its owner's event loop for each packet, so on a busy main thread (task-queue cycle > 20 ms) it falls
 * below real time and the backlog never drains. The worker's loop only serves the decoder; outputs come back in order.
 */
export function opusWorkerDecoder(output: (audio: DecodedAudio) => void, error: (error: unknown) => void): Decoder {
  const worker = new Worker(new URL("./opus-decoder.worker.js", import.meta.url), { type: "module" });
  let state = "configured";
  const failed = (cause: unknown) => {
    if (state === "closed") return;
    state = "closed"; worker.terminate(); error(cause);
  };
  worker.onmessage = ({ data }: MessageEvent<WorkerMessage>) => {
    if (state === "closed") return;
    if (data.type === "error") { failed(new Error(`PRF-decode: ${data.message}`)); return; }
    const pcm = data.pcm;
    output({ timestamp: data.timestamp, numberOfFrames: pcm.length, copyTo: (target) => target.set(pcm), close: () => {} });
  };
  worker.onerror = (event) => { event.preventDefault(); failed(new Error(`PRF-decode: worker ${event.message}`)); };
  worker.onmessageerror = () => failed(new Error("PRF-decode: worker message"));
  return {
    get state() { return state; },
    decode: (data, timestampUs) => {
      if (state === "closed") throw new Error("PRF-decode: decoder closed");
      const copy = data.slice();
      worker.postMessage({ type: "decode", timestamp: timestampUs, data: copy }, [copy.buffer]);
    },
    close: () => { if (state !== "closed") { state = "closed"; worker.terminate(); } },
  };
}
export function decodePacket(decoder: Decoder, data: Uint8Array<ArrayBuffer>, rtp: number) {
  decoder.decode(data, Math.round(rtp / 48000 * 1e6));
}
export function packetSamples(data: Uint8Array): number {
  const toc = data[0];
  if (toc === undefined) return 0;
  const config = toc >>> 3;
  const ms = config >= 16 ? 2.5 * (1 << (config & 3)) : config >= 12 ? 10 * (1 << (config & 1)) : [10, 20, 40, 60][config & 3]!;
  const code = toc & 3;
  const count = code === 0 ? 1 : code === 3 ? ((data[1] ?? 0) & 63) : 2;
  return count * ms <= 120 ? count * ms * 48 : 0;
}
