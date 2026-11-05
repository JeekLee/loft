import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import vm from "node:vm";

import { beatMs, clickHz, RATE, tone } from "./perform-measurement";

/** Fresh real MPEG audio, no fixtures/binaries committed. The app/server normalise LAME's 576+529 samples. */
export function performMp3(seconds: number, ending = false): Buffer {
  const require = createRequire(import.meta.url), sandbox = vm.createContext({});
  vm.runInContext(readFileSync(require.resolve("lamejs/lame.all.js"), "utf8"), sandbox);
  const lame = vm.runInContext("lamejs", sandbox) as { Mp3Encoder: new (channels: number, rate: number, kbps: number) => {
    encodeBuffer(pcm: Int16Array): Int8Array; flush(): Int8Array;
  } };
  const pcm = new Int16Array(seconds * RATE);
  for (let beat = 0; beatMs(beat) + 30 < seconds * 1000; beat++) {
    const click = tone(clickHz(beat)), start = Math.round(beatMs(beat) * RATE / 1000);
    for (let i = 0; i < click.length; i++) pcm[start + i] = Math.round(click[i]! * 32767);
  }
  if (ending) {
    const click = tone(7000), start = Math.round((seconds - 0.2) * RATE);
    for (let i = 0; i < click.length; i++) pcm[start + i] = Math.round(click[i]! * 32767);
  }
  const encoder = new lame.Mp3Encoder(1, RATE, 192), chunks: Buffer[] = [];
  for (let at = 0; at < pcm.length; at += 1152) chunks.push(Buffer.from(encoder.encodeBuffer(pcm.subarray(at, at + 1152))));
  chunks.push(Buffer.from(encoder.flush()));
  return Buffer.concat(chunks);
}
