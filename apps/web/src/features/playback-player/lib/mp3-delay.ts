import { clientEnv } from "@/shared/config/client-env";
import { measureDecoderOffset } from "@/shared/lib/codec-delay";
import fixture44100 from "@/shared/lib/codec-delay/mp3-44100.mp3?url";
import fixture48000 from "@/shared/lib/codec-delay/mp3-48000.mp3?url";

import { splitMp3 } from "./mp3-frames";

const measurements = new Map<number, Promise<number>>();
/** LAME fixture: pulse at 2304, encoder delay 576; decoder delay measured independently. */
export function mp3DecoderDelay(sampleRate: number): Promise<number> {
  const rate = sampleRate === 44100 ? 44100 : 48000;
  let measurement = measurements.get(rate);
  if (!measurement) {
    measurement = (async () => {
      const response = await fetch(rate === 44100 ? fixture44100 : fixture48000);
      if (!response.ok) throw new Error("MP3 calibration fetch failed");
      const packets = splitMp3(new Uint8Array(await response.arrayBuffer())).map(frame => frame.data);
      return await measureDecoderOffset("mp3", rate, packets, 2304) - 576;
    })().catch((error: unknown) => { measurements.delete(rate); throw error; });
    measurements.set(rate, measurement);
  }
  return measurement;
}

// Complete the session's native probes before this module's callers can create a
// SongAnchor or start an output clock. A cold calibration must not run alongside
// the first song's scheduling. Unsupported codecs retain the existing retry /
// ordinary-playback fallback when the player actually requests that rate.
if (clientEnv.features.perform && typeof (globalThis as { AudioDecoder?: unknown }).AudioDecoder === "function") {
  await Promise.allSettled([mp3DecoderDelay(44100), mp3DecoderDelay(48000)]);
}
