/** WebCodecs Audio types are not yet part of TypeScript's DOM declarations. */
export type DecodedAudio = { timestamp: number; numberOfFrames: number; copyTo(p: Float32Array<ArrayBuffer>, options: { planeIndex: number; format: string }): void; close(): void };
export type Decoder = { state: string; decode(chunk: unknown): void; close(): void };
export function opusDecoder(output: (audio: DecodedAudio) => void, error: (error: unknown) => void): Decoder {
  const api = globalThis as unknown as { AudioDecoder: new (init: object) => Decoder & { configure(c: object): void } };
  const decoder = new api.AudioDecoder({ output, error });
  decoder.configure({ codec: "opus", sampleRate: 48000, numberOfChannels: 1 });
  return decoder;
}
export function decodePacket(decoder: Decoder, data: Uint8Array<ArrayBuffer>, rtp: number) {
  const api = globalThis as unknown as { EncodedAudioChunk: new (init: object) => unknown };
  decoder.decode(new api.EncodedAudioChunk({ type: "key", timestamp: Math.round(rtp / 48000 * 1e6), data }));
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
