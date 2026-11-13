/// <reference lib="dom" />
import { expect, test } from "./hermetic-fixtures";

/**
 * M21 P3 (row L9). Chromium advances an AudioDecoder one packet per turn of its owner's event loop. On a busy main thread
 * (task-queue cycle > 20 ms) a main-thread Opus decoder falls below real time and its backlog never drains: live, the
 * listener ring's decodeQueueSize grew 0 → 106 under taskset 10-13 until PRF-decode: backlog stopped the ring.
 * The load here is deterministic wall-clock busy work (24 chained 2 ms tasks = a 48 ms cycle), independent of CPU speed.
 * The main-thread decoder is the control that proves the load reproduces it; the listener ring's worker decoder must keep up.
 */
test("listener Opus decoding keeps real time while the main thread's task queue is saturated", async ({ page }, info) => {
  test.setTimeout(60_000);
  await page.route("**/perform-decoder-probe", (route) => route.fulfill({ contentType: "text/html", body: "<html></html>" }));
  await page.goto("/perform-decoder-probe");
  const results = await page.evaluate(async () => {
    const codecPath = "/src/features/perform-voice/lib/codec.ts";
    type Decoder = { decode(data: Uint8Array, timestampUs: number): void; close(): void };
    type Factory = (output: (audio: { close(): void }) => void, error: (error: unknown) => void) => Decoder;
    const codec = await import(codecPath) as { opusDecoder: Factory; opusWorkerDecoder: Factory };
    type Native = new (init: object) => { configure(c: object): void; encode(d: unknown): void; flush(): Promise<void>; close(): void };
    const api = globalThis as unknown as { AudioEncoder: Native; AudioData: new (init: object) => unknown };
    // 6 s of 20 ms Opus packets, as a performer's track carries them.
    const packets: { data: Uint8Array; timestamp: number }[] = [];
    const encoder = new api.AudioEncoder({ output: (chunk: { byteLength: number; timestamp: number; copyTo(d: Uint8Array): void }) => {
      const data = new Uint8Array(chunk.byteLength); chunk.copyTo(data); packets.push({ data, timestamp: chunk.timestamp });
    }, error: (error: unknown) => { throw error; } });
    encoder.configure({ codec: "opus", sampleRate: 48000, numberOfChannels: 1, bitrate: 64000 });
    for (let i = 0; i < 300; i++) {
      const pcm = Float32Array.from({ length: 960 }, (_, k) => 0.3 * Math.sin(2 * Math.PI * 440 * (i * 960 + k) / 48000));
      encoder.encode(new api.AudioData({ format: "f32-planar", sampleRate: 48000, numberOfFrames: 960, numberOfChannels: 1, timestamp: i * 20_000, data: pcm }));
    }
    await encoder.flush(); encoder.close();
    const run = async (name: "opusDecoder" | "opusWorkerDecoder") => {
      let outputs = 0, failure: string | null = null, sent = 0, maxBacklog = 0;
      const decoder = codec[name]((audio) => { outputs++; audio.close(); }, (error) => { failure = String(error); });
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
          const due = Math.min(packets.length, Math.floor((performance.now() - start) / 20) + 1);
          while (sent < due) { const packet = packets[sent++]!; decoder.decode(packet.data, packet.timestamp); }
          maxBacklog = Math.max(maxBacklog, sent - outputs);
          if (sent >= packets.length) resolve(); else setTimeout(feed, 0);
        };
        feed();
      });
      const backlogAtEnd = sent - outputs;
      busy = false; channel.port1.close();
      decoder.close();
      return { name, packets: sent, encoded: packets.length, outputs, backlogAtEnd, maxBacklog, failure };
    };
    return [await run("opusDecoder"), await run("opusWorkerDecoder")];
  });
  console.log("M21 P3 decoder under main-thread load", JSON.stringify(results));
  await info.attach("decoder-load.json", { body: JSON.stringify(results, null, 2), contentType: "application/json" });
  const [main, worker] = results;
  for (const result of results) expect(result.packets).toBe(result.encoded);
  // Control: at one decode per 48 ms cycle the main-thread decoder delivers ≈ 125 of 300 (measured 125, backlog 176).
  expect(main!.backlogAtEnd, "the load must reproduce the main-thread decoder falling behind").toBeGreaterThan(60);
  // The listener ring's decoder stays within 300 ms (15 packets) of real time throughout, outputs included: they still
  // wait one 48 ms main-thread cycle to be delivered (measured max 8). The ring's D is ≥ 400 ms.
  expect(worker!.failure).toBeNull();
  expect(worker!.maxBacklog, "worker decoder backlog (packets of 20 ms)").toBeLessThanOrEqual(15);
  expect(worker!.backlogAtEnd).toBeLessThanOrEqual(15);
});
