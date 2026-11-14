/// <reference lib="dom" />
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import vm from "node:vm";

import type { Page } from "@playwright/test";

import { expect, test } from "./hermetic-fixtures";

/**
 * M21 P3 (row L9, ruling T23). Chromium advances an AudioDecoder one packet per turn of its owner's event loop. On a busy
 * main thread (task-queue cycle above the packet length) a main-thread decoder falls below real time and its backlog
 * never drains. Live under taskset 10-13: the listener ring's Opus decodeQueueSize grew 0 → 106 until PRF-decode: backlog,
 * and the precise mp3 backing decoder sat at 100-200 queued with its scheduled lead at 0 (late PCM discarded).
 * The load here is deterministic wall-clock busy work (24 chained 2 ms tasks = a 48 ms cycle), independent of CPU speed.
 * A raw main-thread AudioDecoder is the control that proves the load reproduces it; the product decoder
 * (shared/lib/webcodecs createAudioDecoder, used by the ring and the precise player) must run in its worker and keep up.
 */
type Packet = { data: number[]; timestamp: number };
type Result = { name: string; thread: string | null; packets: number; outputs: number; backlogAtEnd: number; maxBacklog: number; failure: string | null };

async function underLoad(page: Page, input: { packets: Packet[] | "opus"; periodMs: number; config: { codec: string; sampleRate: number; numberOfChannels: number } }) {
  await page.route("**/perform-decoder-probe", (route) => route.fulfill({ contentType: "text/html", body: "<html></html>" }));
  await page.goto("/perform-decoder-probe");
  return await page.evaluate(async ({ packets: given, periodMs, config }) => {
    const modulePath = "/src/shared/lib/webcodecs/audio-decoder.ts";
    type Handle = { readonly thread?: string; configure(c: object): void; decode(data: Uint8Array, timestampUs: number): void; close(): void };
    type Init = { output(audio: { close(): void }): void; error(error: unknown): void };
    const { createAudioDecoder } = await import(modulePath) as { createAudioDecoder(init: Init): Handle };
    type Native = new (init: object) => { configure(c: object): void; encode(d: unknown): void; decode(c: unknown): void; flush(): Promise<void>; close(): void };
    const api = globalThis as unknown as { AudioEncoder: Native; AudioDecoder: Native; AudioData: new (init: object) => unknown; EncodedAudioChunk: new (init: object) => unknown };
    let packets: { data: Uint8Array; timestamp: number }[];
    if (given === "opus") {
      // 6 s of 20 ms Opus packets, as a performer's track carries them.
      packets = [];
      const encoder = new api.AudioEncoder({ output: (chunk: { byteLength: number; timestamp: number; copyTo(d: Uint8Array): void }) => {
        const data = new Uint8Array(chunk.byteLength); chunk.copyTo(data); packets.push({ data, timestamp: chunk.timestamp });
      }, error: (error: unknown) => { throw error; } });
      encoder.configure({ codec: "opus", sampleRate: 48000, numberOfChannels: 1, bitrate: 64000 });
      for (let i = 0; i < 300; i++) {
        const pcm = Float32Array.from({ length: 960 }, (_, k) => 0.3 * Math.sin(2 * Math.PI * 440 * (i * 960 + k) / 48000));
        encoder.encode(new api.AudioData({ format: "f32-planar", sampleRate: 48000, numberOfFrames: 960, numberOfChannels: 1, timestamp: i * 20_000, data: pcm }));
      }
      await encoder.flush(); encoder.close();
    } else packets = given.map(({ data, timestamp }) => ({ data: new Uint8Array(data), timestamp }));
    const mainThread = (init: Init): Handle => {
      const decoder = new api.AudioDecoder(init);
      return { configure: (c) => decoder.configure(c), decode: (data, timestamp) => decoder.decode(new api.EncodedAudioChunk({ type: "key", timestamp, data })), close: () => decoder.close() };
    };
    const run = async (name: "main-thread control" | "product") => {
      let outputs = 0, failure: string | null = null, sent = 0, maxBacklog = 0;
      const init: Init = { output: (audio) => { outputs++; audio.close(); }, error: (error) => { failure = String(error); } };
      const decoder = name === "product" ? createAudioDecoder(init) : mainThread(init);
      decoder.configure(config);
      let busy = true;
      const channel = new MessageChannel();
      channel.port1.onmessage = () => {
        if (!busy) return;
        const end = performance.now() + 2;
        while (performance.now() < end) { /* the page's other work */ }
        channel.port2.postMessage(0);
      };
      for (let chain = 0; chain < 24; chain++) channel.port2.postMessage(0);
      const start = performance.now();
      await new Promise<void>((resolve) => {
        const feed = () => {
          const due = Math.min(packets.length, Math.floor((performance.now() - start) / periodMs) + 1);
          while (sent < due) { const packet = packets[sent++]!; decoder.decode(packet.data, packet.timestamp); }
          maxBacklog = Math.max(maxBacklog, sent - outputs);
          if (sent >= packets.length) resolve(); else setTimeout(feed, 0);
        };
        feed();
      });
      const backlogAtEnd = sent - outputs, thread = decoder.thread ?? null;
      busy = false; channel.port1.close();
      decoder.close();
      return { name, thread, packets: sent, outputs, backlogAtEnd, maxBacklog, failure };
    };
    return [await run("main-thread control"), await run("product")];
  }, input);
}

function judge(results: Result[], label: string, minControlBacklog: number, maxProductBacklog: number) {
  const [main, product] = results;
  expect(main!.backlogAtEnd, `${label}: the load must reproduce the main-thread decoder falling behind`).toBeGreaterThan(minControlBacklog);
  expect(product!.thread, `${label}: the product decoder runs in its worker`).toBe("worker");
  expect(product!.failure, `${label}: product decoder failure`).toBeNull();
  expect(product!.maxBacklog, `${label}: product decoder backlog (packets)`).toBeLessThanOrEqual(maxProductBacklog);
  expect(product!.backlogAtEnd, `${label}: product decoder backlog at the end`).toBeLessThanOrEqual(maxProductBacklog);
}

test("listener ring Opus decoding keeps real time while the main thread's task queue is saturated", async ({ page }, info) => {
  // Default 30 s timeout: measured 12.2–13.1 s (n=5, e2e:hermetic --cpus 10-13, default workers, M21 FINAL).
  const results = await underLoad(page, { packets: "opus", periodMs: 20, config: { codec: "opus", sampleRate: 48000, numberOfChannels: 1 } });
  await info.attach("decoder-load-opus.json", { body: JSON.stringify(results, null, 2), contentType: "application/json" });
  // Control: one decode per 48 ms cycle delivers ≈ 125 of 301 (measured 125, backlog 176 at default and 10-13).
  // Product: within 300 ms (15 packets) of real time, outputs included: they still wait one 48 ms main-thread cycle to
  // be delivered (measured max 6-9). The ring's D is ≥ 400 ms.
  judge(results, "Opus", 60, 15);
});

// lamejs's published CommonJS entry has missing globals; its bundled encoder is self-contained (as in precise-mp3.spec).
function toneMp3(seconds: number) {
  const require = createRequire(import.meta.url);
  const sandbox = vm.createContext({});
  vm.runInContext(readFileSync(require.resolve("lamejs/lame.all.js"), "utf8"), sandbox);
  const lame = vm.runInContext("lamejs", sandbox) as { Mp3Encoder: new (channels: number, rate: number, kbps: number) => { encodeBuffer(left: Int16Array, right: Int16Array): Int8Array; flush(): Int8Array } };
  const rate = 44100, left = new Int16Array(rate * seconds);
  for (let i = 0; i < left.length; i++) left[i] = Math.round(8000 * Math.sin(2 * Math.PI * 440 * i / rate));
  const encoder = new lame.Mp3Encoder(2, rate, 128), chunks: Buffer[] = [];
  for (let at = 0; at < left.length; at += 1152) chunks.push(Buffer.from(encoder.encodeBuffer(left.subarray(at, at + 1152), left.subarray(at, at + 1152))));
  chunks.push(Buffer.from(encoder.flush()));
  return Buffer.concat(chunks);
}

test("precise mp3 backing decoding keeps real time while the main thread's task queue is saturated", async ({ page }, info) => {
  // Local budget: measured 19.6–20.2 s (n=5, e2e:hermetic --cpus 10-13, default workers, M21 FINAL), mostly the two
  // real-time loaded decodes of the 8 s backing plus the lamejs encode. The default 30 s would leave 1.5× of the
  // max; 60 s keeps 3×.
  test.setTimeout(60_000);
  const mp3 = toneMp3(8);
  await page.route("**/perform-decoder-probe", (route) => route.fulfill({ contentType: "text/html", body: "<html></html>" }));
  await page.goto("/perform-decoder-probe");
  // The product's own frame splitter, as the precise player feeds its decoder.
  const packets = await page.evaluate(async (bytes) => {
    const framePath = "/src/features/playback-player/lib/mp3-frames.ts";
    const { splitMp3 } = await import(framePath) as { splitMp3(b: Uint8Array): { data: Uint8Array; sample: number; sampleRate: number }[] };
    return splitMp3(new Uint8Array(bytes)).map((frame) => ({ data: [...frame.data], timestamp: Math.round(frame.sample / frame.sampleRate * 1e6) }));
  }, [...mp3]);
  expect(packets.length).toBeGreaterThan(250);
  const results = await underLoad(page, { packets, periodMs: 1152 / 44.1, config: { codec: "mp3", sampleRate: 44100, numberOfChannels: 2 } });
  await info.attach("decoder-load-mp3.json", { body: JSON.stringify(results, null, 2), contentType: "application/json" });
  // 26.1 ms stereo frames: the control at one decode per 48 ms cycle falls ≈ 45% behind. The precise player decodes
  // 3 s ahead; the product stays within 15 frames (390 ms) of the feed throughout.
  judge(results, "mp3", 60, 15);
});
