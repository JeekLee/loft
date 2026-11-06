import { clientEnv } from "@/shared/config/client-env";
import { measureDecoderOffset } from "@/shared/lib/codec-delay";
import fixture44100 from "@/shared/lib/codec-delay/mp3-44100.mp3?url";
import fixture48000 from "@/shared/lib/codec-delay/mp3-48000.mp3?url";

import { splitMp3 } from "./mp3-frames";

export const MP3_DECODER_DELAY_SAMPLES = 529;
const measurements = new Map<number, Promise<number>>();
/** One bounded probe per requested rate. Failed/expired attempts can be retried. */
export function mp3DecoderDelay(sampleRate: number): Promise<number> {
  const rate = sampleRate === 44100 ? 44100 : 48000;
  const cached = measurements.get(rate);
  if (cached) return cached;
  const controller = new AbortController();
  let complete = false;
  let resolve!: (value: number) => void;
  const measurement = new Promise<number>(done => { resolve = done; });
  measurements.set(rate, measurement);
  const finish = (value: number, failed: boolean) => {
    if (complete) return;
    complete = true; clearTimeout(timer);
    if (failed) {
      if (measurements.get(rate) === measurement) measurements.delete(rate);
      controller.abort();
    }
    resolve(value);
  };
  const timer = setTimeout(() => finish(MP3_DECODER_DELAY_SAMPLES, true), 2000);
  void (async () => {
    const response = await fetch(rate === 44100 ? fixture44100 : fixture48000, { signal: controller.signal });
    if (!response.ok) throw new Error("MP3 calibration fetch failed");
    const bytes = await response.arrayBuffer();
    controller.signal.throwIfAborted();
    const packets = splitMp3(new Uint8Array(bytes)).map(frame => frame.data);
    return await measureDecoderOffset("mp3", rate, packets, 2304, controller.signal) - 576;
  })().then(value => finish(value, false), () => finish(MP3_DECODER_DELAY_SAMPLES, true));
  return measurement;
}

// Fire-and-forget: neither a slow network nor a native flush can block import or render.
// The app's 48k path is prewarmed; other rates are measured only when actually loaded.
if (clientEnv.features.perform && typeof (globalThis as { AudioDecoder?: unknown }).AudioDecoder === "function") {
  void mp3DecoderDelay(48000);
}
