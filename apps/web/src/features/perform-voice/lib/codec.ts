import { createAudioDecoder } from "@/shared/lib/webcodecs";

/** WebCodecs Audio types are not yet part of TypeScript's DOM declarations. */
export type DecodedAudio = { timestamp: number; numberOfFrames: number; copyTo(p: Float32Array<ArrayBuffer>, options: { planeIndex: number; format: string }): void; close(): void };
export type Decoder = { readonly state: string; /** Where decoding runs (continuous decoders only). */ readonly thread?: string; decode(data: Uint8Array<ArrayBuffer>, timestampUs: number): void; close(): void };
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

/**
 * The listener ring's continuous decoder runs in a dedicated worker (M21 P3, ADR-0017; shared/lib/webcodecs): a
 * main-thread AudioDecoder falls below real time on a busy page and the ring's backlog never drains.
 */
export function opusWorkerDecoder(output: (audio: DecodedAudio) => void, error: (error: unknown) => void): Decoder {
  const decoder = createAudioDecoder({ output, error });
  decoder.configure(OPUS);
  return decoder;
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
