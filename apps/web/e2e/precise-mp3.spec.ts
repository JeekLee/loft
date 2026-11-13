/// <reference lib="dom" />
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import vm from "node:vm";

import { expect, test } from "./hermetic-fixtures";

// lamejs's published CommonJS entry has missing globals; its bundled encoder is self-contained.
function clickMp3(sampleRate: number) {
  const require = createRequire(import.meta.url);
  const sandbox = vm.createContext({});
  vm.runInContext(readFileSync(require.resolve("lamejs/lame.all.js"), "utf8"), sandbox);
  const encode = vm.runInContext("lamejs", sandbox) as {
    Mp3Encoder: new (channels: number, rate: number, kbps: number) => {
      encodeBuffer(samples: Int16Array): Int8Array; flush(): Int8Array;
    };
  };
  const samples = new Int16Array(sampleRate * 2);
  for (const pos of [sampleRate / 2, sampleRate * 1.5]) {
    for (let n = -96; n <= 96; n++) samples[pos + n] = Math.round(24_000 * Math.cos(2 * Math.PI * 3000 * n / sampleRate) * Math.exp(-n * n / 800));
  }
  const encoder = new encode.Mp3Encoder(1, sampleRate, 128);
  const chunks: Buffer[] = [];
  for (let at = 0; at < samples.length; at += 1152) chunks.push(Buffer.from(encoder.encodeBuffer(samples.subarray(at, at + 1152))));
  chunks.push(Buffer.from(encoder.flush()));
  return Buffer.concat(chunks);
}

test("generated click MP3: raw decoder delay and final scheduled mix, with/without Info LAME tag", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ status: 401, contentType: "application/json", body: "{}" }));
  await page.goto("/");
  let measured = 0, refreshesMoved = 0;
  for (const sampleRate of [48000, 44100]) {
  const mp3 = clickMp3(sampleRate);
  const results = await page.evaluate(async ({ bytes, sampleRate }) => {
    // Vite serves the actual production implementation for the measurement.
    const modulePath = "/src/features/playback-player/lib/precise-mp3-player.ts";
    const framePath = "/src/features/playback-player/lib/mp3-frames.ts";
    const { createPreciseMp3Player } = await import(modulePath);
    const { splitMp3 } = await import(framePath);
    const api = globalThis as unknown as {
      AudioDecoder: new (init: { output(data: { numberOfFrames: number; copyTo(p: Float32Array, o: { planeIndex: number; format: string }): void; close(): void }): void; error(e: unknown): void }) => {
        configure(c: object): void; decode(c: unknown): void; flush(): Promise<void>; close(): void;
      };
      EncodedAudioChunk: new (init: object) => unknown;
    };
    const raw = new Uint8Array(bytes);
    type Move = { deltaMs: number; contextTime: number; zeroAfter: number; planned: boolean };
    const output: { tagged: boolean; droppedFrames: number; rawDelaySamples: number; errorsMs: number[]; swept: number[]; refreshSlipMs: number | null; refreshMoved: boolean;
      startup: number; moves: Move[] }[] = [];
    for (const tagged of [false, true]) {
      // A standards-shaped Info metadata frame carrying LAME's delay/padding fields; no encoded audio in it.
      const header = new Uint8Array(Math.floor(144000 * 128 / sampleRate));
      header.set([255, 251, sampleRate === 48000 ? 148 : 144, 192]);
      header.set(new TextEncoder().encode("Info"), 21);
      header.set([0, 0, 0, 1], 25); // frame count field present
      header.set([0, 0, 0, splitMp3(raw).length], 29);
      header.set(new TextEncoder().encode("LAME3.100"), 33);
      const padding = splitMp3(raw).length * 1152 - 576 - sampleRate * 2;
      header.set([576 >> 4, (576 & 15) << 4 | padding >> 8, padding & 255], 54);
      const file = tagged ? new Uint8Array([...header, ...raw]) : raw;
      const pcm: Float32Array[] = [];
      const decoder = new api.AudioDecoder({ output(data) {
        const plane = new Float32Array(data.numberOfFrames); data.copyTo(plane, { planeIndex: 0, format: "f32-planar" });
        pcm.push(plane); data.close();
      }, error(e) { throw e; } });
      decoder.configure({ codec: "mp3", sampleRate, numberOfChannels: 1 });
      for (const frame of splitMp3(file)) decoder.decode(new api.EncodedAudioChunk({ type: "key", data: frame.data, timestamp: Math.round(frame.sample / sampleRate * 1e6) }));
      await decoder.flush(); decoder.close();
      const joined = new Float32Array(pcm.reduce((n, p) => n + p.length, 0));
      let at = 0; for (const p of pcm) { joined.set(p, at); at += p.length; }
      let peak = 0; for (let i = sampleRate / 2 - 5000; i < sampleRate / 2 + 5000; i++) if (Math.abs(joined[i]!) > Math.abs(joined[peak]!)) peak = i;

      const ctx = new AudioContext({ sampleRate: 48000 });
      await ctx.resume();
      const master = ctx.createGain(); master.connect(ctx.destination);
      // Under CPU contention Chromium renders several quanta per callback and the worklet's
      // `currentFrame` can stay at X for k blocks, then jump to X + 128·(k + 1): the rendered
      // stream is contiguous, only the label is stale (F20/KI-058, P1-report). A click in such a
      // block reads exactly one quantum early, so label each block max(currentFrame, previous + 128).
      // The raw label travels along so the model is checked, not trusted (labelFaults below).
      const worklet = `class Capture extends AudioWorkletProcessor {
        process(inputs) { const p = inputs[0]?.[0]; if (!p) return true;
          this.next = Math.max(currentFrame, this.next ?? 0);
          this.port.postMessage({frame:this.next, raw:currentFrame, pcm:p.slice()}); this.next += p.length; return true; }
      } registerProcessor('capture',Capture);`;
      const url = URL.createObjectURL(new Blob([worklet], { type: "text/javascript" }));
      await ctx.audioWorklet.addModule(url); URL.revokeObjectURL(url);
      const capture = new AudioWorkletNode(ctx, "capture"); master.connect(capture); capture.connect(ctx.destination);
      const captured: { frame: number; raw: number; pcm: Float32Array }[] = [];
      // Capture the mapping used to schedule each buffer, rather than reinterpreting
      // already-rendered audio using an anchor that legitimately moved afterward.
      const scheduled: { from: number; to: number; zero: number; cancelled: boolean }[] = [];
      const createSource = ctx.createBufferSource.bind(ctx);
      ctx.createBufferSource = () => {
        const source = createSource(), startSource = source.start.bind(source), stopSource = source.stop.bind(source);
        let entry: typeof scheduled[number] | undefined;
        source.start = (when = 0, offset = 0) => {
          const scheduledAnchor = player.anchor();
          if (scheduledAnchor && source.buffer) {
            const from = scheduledAnchor.songPosAt(when);
            entry = { from, to: from + (source.buffer.duration - offset) * 1000, zero: scheduledAnchor.ctxTimeAt(0), cancelled: false };
            scheduled.push(entry);
          }
          startSource(when, offset);
        };
        source.stop = (when = 0) => {
          if (entry && Math.max(ctx.currentTime, when) < entry.zero + entry.to / 1000) {
            // A source may already have played the first click before cancellation.
            entry.to = Math.min(entry.to, (Math.max(ctx.currentTime, when) - entry.zero) * 1000);
            entry.cancelled = entry.to <= entry.from;
          }
          stopSource(when);
        };
        return source;
      };
      capture.port.onmessage = (e) => captured.push(e.data);
      const clockNow = () => performance.timeOrigin + performance.now();
      const start = clockNow() + 700;
      const fallback = { load() {}, play() {}, seek() {}, positionMs: () => null, setVolume() {}, stop() {}, analyser: () => null,
        onEvent: () => () => {}, dispose() {} };
      let offset = 0;
      const player = createPreciseMp3Player({ audio: { context: () => ctx, master: () => master, resume: () => ctx.resume(), isRunning: () => ctx.state === "running" },
        fallback, now: clockNow, performanceNow: () => performance.now(), clockOffset: () => offset,
        fetchBytes: async () => file.buffer });
      player.prepare({ startedAtServerMs: start, delayMs: 0, item: { durationMs: splitMp3(raw).length * 1152 / sampleRate * 1000 } }, { audioUrl: "click", encoderDelaySamples: 576,
        encoderPaddingSamples: padding });
      // Every anchor move is recorded; only the injected refresh below is planned. Under load the
      // product also follows output-clock slips (ADR-0017), and those are modelled, not ignored.
      const moves: Move[] = [];
      let planned = false;
      let offMove: (() => void) | undefined;
      let initialZero = NaN;
      const offAligned = player.onAlignmentChange((available: boolean) => {
        const moved = player.anchor()!;
        if (available && !offMove) initialZero = moved.ctxTimeAt(0);
        if (available && !offMove) offMove = moved.onMove((deltaMs: number) => moves.push({ deltaMs, contextTime: ctx.currentTime, zeroAfter: moved.ctxTimeAt(0), planned }));
      });
      // Wait on the audio clock and the captured mix, not wall-clock sleeps: a contended main
      // thread delivers capture messages late and runs timers late.
      // The deadline is in audio time and only turns a hang into a descriptive failure.
      const until = async (label: string, done: () => boolean, deadlineCtx: () => number, detail: () => string) => {
        while (!done()) {
          if (ctx.currentTime > deadlineCtx()) throw new Error(`${label} (ctx ${ctx.currentTime.toFixed(3)} s): ${detail()}`);
          await new Promise<void>((resolve) => setTimeout(resolve, 20));
        }
      };
      player.load("click", 0); player.play();
      // The first click has rendered under the startup anchor (pump refreshes it every 100 ms).
      await until("first click never rendered under an aligned player",
        () => player.alignmentAvailable() && ctx.currentTime > player.anchor()!.ctxTimeAt(500) + .1, () => 8,
        () => `aligned ${player.alignmentAvailable()}, click 500 at ctx ${player.anchor()?.ctxTimeAt(500).toFixed(3)} s`);
      const anchor = player.anchor();

      let refreshSlipMs: number | null = null;
      let refreshMoved = false;
      if (tagged) {
        const beforeMove = anchor.ctxTimeAt(0);
        offset = sampleRate === 48000 ? -40 : 40;
        planned = true; player.refreshAnchor(); planned = false;
        // The refresh must land on the product's own output-timestamp mapping, which includes any
        // output-clock slip since the last move (the 20 ms deadband lets up to 20 ms accumulate,
        // and a stall can add more). Expected = injected −offset + that slip.
        const stamp = ctx.getOutputTimestamp();
        const expectedZero = stamp.contextTime! + (start - (clockNow() + offset + stamp.performanceTime! - performance.now())) / 1000;
        const expectedMs = (expectedZero - beforeMove) * 1000;
        refreshSlipMs = expectedMs + offset;
        const moved = refreshMoved = anchor.ctxTimeAt(0) !== beforeMove;
        // 2 ms: two output-timestamp readings straddling a render callback, not the click threshold.
        if (moved ? Math.abs(anchor.ctxTimeAt(0) - expectedZero) > .002 : Math.abs(expectedMs) > 22) {
          throw new Error(`Expected ADR-0017 anchor refresh: expected ${expectedMs.toFixed(1)} ms (slip ${refreshSlipMs.toFixed(1)} ms), moved ${((anchor.ctxTimeAt(0) - beforeMove) * 1000).toFixed(1)} ms`);
        }
      }
      // Both clicks, plus the search window, have reached this thread from the capture worklet.
      const lastFrame = () => Math.round((anchor.ctxTimeAt(1500) + .05) * 48000);
      await until("capture never reached the second click", () => (captured.at(-1)?.frame ?? 0) > lastFrame(),
        () => anchor.ctxTimeAt(1500) + 5, () => `frame ${lastFrame()}, last delivered ${captured.at(-1)?.frame}`);
      // Guard the label model. A stale label may only heal onto the contiguous count; a heal
      // below it, or currentFrame going backwards, would mean repeated frames. A forward step is a
      // quantum the worklet never processed (dropped under load, permanent in the data). Only a
      // label-only step exactly cancelling a mis-schedule could hide one, and the data shows no
      // such steps: every click reads 0 ms after them, and a −128-frame mis-schedule still fails.
      const labelFaults = captured.flatMap((block, i) => {
        const previous = captured[i - 1];
        if (!previous) return [];
        const next = previous.frame + 128;
        const healed = previous.raw < previous.frame && block.raw !== previous.raw;
        return block.raw < previous.raw || (healed && block.raw < next)
          ? [{ block: i, raw: block.raw, previousRaw: previous.raw, next }] : [];
      });
      const droppedFrames = captured.at(-1)!.frame - captured[0]!.frame - 128 * (captured.length - 1);
      if (labelFaults.length) throw new Error(`Capture label left the stale-label model: ${JSON.stringify(labelFaults.slice(0, 5))}`);
      const errorsMs: number[] = [];
      const swept: number[] = [];
      // An unplanned forward move skips the song positions between the old and the new mapping at
      // that instant (ADR-0017: stay on the shared timeline). A click there is legitimately never
      // heard; 10 ms covers main-thread vs render-thread time at the move. Any other absence fails.
      const sweptBy = (songMs: number) => moves.find((move) => {
        const after = (move.contextTime - move.zeroAfter) * 1000, before = after + move.deltaMs;
        return !move.planned && move.deltaMs < 0 && songMs >= before - 10 && songMs <= after + 10;
      });
      for (const songMs of [500, 1500]) {
        const placement = scheduled.findLast(entry => !entry.cancelled && songMs >= entry.from && songMs < entry.to);
        if (!placement && sweptBy(songMs)) { swept.push(songMs); continue; }
        if (!placement) throw new Error(`Click never scheduled: ${songMs} ms, moves ${JSON.stringify(moves)}`);
        // The click must play on the mapping in force when it plays, not just the one its source was
        // scheduled with: a player that ignored a move would keep a stale, uncancelled source. Within
        // 10 ms of a move (main-thread vs render time) either side's mapping is accepted.
        const inForce = new Set([initialZero]);
        for (const move of moves) {
          const playsAt = [...inForce].map(zero => zero + songMs / 1000);
          if (playsAt.every(at => move.contextTime < at - .01)) inForce.clear();
          if (playsAt.some(at => move.contextTime < at + .01)) inForce.add(move.zeroAfter);
        }
        if (![...inForce].some(zero => Math.abs(zero - placement.zero) < 1e-9)) {
          throw new Error(`Click ${songMs} ms scheduled on a stale anchor: zero ${placement.zero}, in force ${JSON.stringify([...inForce])}, moves ${JSON.stringify(moves)}`);
        }
        const expectedFrame = Math.round((placement.zero + songMs / 1000) * 48000);
        let best = { value: 0, frame: 0 };
        for (const block of captured) for (let i = 0; i < block.pcm.length; i++) {
          const frame = block.frame + i;
          if (Math.abs(frame - expectedFrame) < 300 && Math.abs(block.pcm[i]!) > best.value) best = { value: Math.abs(block.pcm[i]!), frame };
        }
        if (best.value < 0.1) throw new Error(`Missing click in final mix: ${songMs} ms, moves ${JSON.stringify(moves)}`);
        errorsMs.push((best.frame - expectedFrame) / 48);
      }
      for (const move of moves) if (Math.abs(move.deltaMs) <= 20) throw new Error("Anchor refreshed below ADR-0017 threshold");
      offMove?.(); offAligned();
      output.push({ tagged, refreshMoved, droppedFrames, rawDelaySamples: peak - sampleRate / 2, errorsMs, swept, refreshSlipMs, moves, startup: moves.filter(move => move.contextTime < .7).length });
      player.dispose(); capture.disconnect(); await ctx.close();
    }
    return output;
  }, { bytes: [...mp3], sampleRate });
  console.log("F5 MP3 measurement", sampleRate, JSON.stringify(results));
  for (const result of results) {
    expect(result.rawDelaySamples).toBe(1105);
    for (const error of result.errorsMs) expect(Math.abs(error)).toBeLessThanOrEqual(1);
    measured += result.errorsMs.length;
    if (result.refreshMoved) refreshesMoved++;
  }
  }
  // Swept clicks are rare (one load-induced slip); a run cannot pass by skipping its clicks.
  expect(measured).toBeGreaterThanOrEqual(7);
  // A concurrent slip may cancel one injected refresh, not every one: the move path must run.
  expect(refreshesMoved).toBeGreaterThanOrEqual(1);
});


test("a pending calibration fetch never blocks application render", async ({ page }) => {
  await page.clock.install({ time: new Date("2026-11-07T00:00:00Z") });
  await page.clock.pauseAt(new Date("2026-11-07T00:00:00Z"));
  let probes = 0;
  await page.route("**/mp3-48000.mp3", () => { probes++; /* Hold until the browser's abort deadline. */ });
  await page.route("**/api/me", route => route.fulfill({ status: 401, json: {} }));
  // The probe is fired while the app's module graph evaluates. Wait for that request in real time
  // first: a cold graph at 4 cores takes several seconds (M21 INV ready gap), and the paused page
  // clock keeps the 2 s calibration deadline from moving meanwhile. Then only render frames remain.
  const probed = page.waitForRequest("**/mp3-48000.mp3");
  await page.goto("/", { waitUntil: "commit" });
  await probed;
  await expect.poll(async () => {
    // React's scheduler/animations may need a frame, but the 2s deadline stays pending.
    await page.clock.runFor(16);
    return page.locator("#root > *").count();
  }).toBeGreaterThan(0);
  expect(await page.evaluate(() => Date.now())).toBeLessThan(new Date("2026-11-07T00:00:02Z").getTime());
  await expect(page.locator("#root > *").first()).toBeVisible();
  await expect.poll(() => probes).toBe(1);
  // The deadline is still frozen: render did not wait for a completed probe.
  await page.clock.runFor(2000);
  await expect(page.locator("#root > *").first()).toBeVisible();
});
