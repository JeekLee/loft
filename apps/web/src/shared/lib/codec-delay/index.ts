import opus from "./opus.json";

type Audio = { numberOfFrames: number; copyTo(pcm: Float32Array, options: object): void; close(): void };
/** Decode a known pulse once, using raw packets (no container gapless/pre-skip handling). */
export async function measureDecoderOffset(codec: string, sampleRate: number, packets: readonly Uint8Array[], sourcePeak: number, signal?: AbortSignal): Promise<number> {
  const api = globalThis as unknown as {
    AudioDecoder: new (init: { output(data: Audio): void; error(error: unknown): void }) => {
      configure(config: object): void; decode(chunk: unknown): void; flush(): Promise<void>; close(): void;
    };
    EncodedAudioChunk: new (init: object) => unknown;
  };
  signal?.throwIfAborted();
  const pcm: Float32Array[] = [];
  let failure: unknown;
  const decoder = new api.AudioDecoder({ output(data) {
    try {
      if (signal?.aborted) return;
      const plane = new Float32Array(data.numberOfFrames);
      data.copyTo(plane, { planeIndex: 0, format: "f32-planar" }); pcm.push(plane);
    } finally { data.close(); }
  }, error(error) { failure = error; } });
  const abort = () => { try { decoder.close(); } catch { /* already closed */ } };
  signal?.addEventListener("abort", abort, { once: true });
  try {
    signal?.throwIfAborted();
    decoder.configure({ codec, sampleRate, numberOfChannels: 1 });
    let sample = 0;
    for (const packet of packets) {
      decoder.decode(new api.EncodedAudioChunk({ type: "key", timestamp: Math.round(sample / sampleRate * 1e6), data: packet }));
      sample += codec === "mp3" ? 1152 : 960;
    }
    await decoder.flush();
    if (failure) throw failure;
    let peak = 0, value = 0, index = 0;
    for (const plane of pcm) for (const x of plane) {
      if (Math.abs(x) > value) { value = Math.abs(x); peak = index; }
      index++;
    }
    if (value < 0.1 || peak < sourcePeak || peak - sourcePeak > 2304) throw new Error("Decoder calibration pulse missing");
    return peak - sourcePeak;
  } finally { signal?.removeEventListener("abort", abort); try { decoder.close(); } catch { /* native codec errors may close it first */ } }
}

let opusOffset: Promise<number> | undefined;
/** Chromium's sender/stamp calibration already includes the raw Opus 312 sample delay. */
export function opusDecoderAdjustment(): Promise<number> {
  opusOffset ??= measureDecoderOffset("opus", 48000, opus.packets.map(packet => new Uint8Array(packet)), opus.peak)
    .then(offset => offset - 312).catch((error: unknown) => { opusOffset = undefined; throw error; });
  return opusOffset;
}
