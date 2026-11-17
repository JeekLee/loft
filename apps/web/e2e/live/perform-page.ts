/// <reference lib="dom" />
import { writeFile } from "node:fs/promises";
import { expect, test, type Page, type Browser } from "@playwright/test";
import { ClientMessageSchema, create, fromBinary, toBinary, type ClientMessage, type ServerMessage } from "@loft/protocol";

import type { ClientBodyInit } from "./live-client";
import { analyseBeat, beatMs, beepHz, clickHz, summariseErrors } from "./perform-measurement";
import { installPerformObservers } from "./perform-trace";
import { performMp3 } from "./perform-mp3";
import { type ItemDto, PUBLIC, track } from "./playback-page";
import { onFailure, pageLabel, watchContext, watchIce, watchResponsiveness, wireSummary } from "./support/diagnostics";
import { onboardThroughScreens, pageApi, recordWire } from "./world-page";

type Chunk = { frame: number; renderFrame: number; sequence: number; pcm: Float32Array };
type Hook = { enableSinger(): void; anchorTime(ms: number): number | null; startRecording(): Promise<void>;
  stopRecording(): void; recording(): { chunks: Chunk[]; rate: number; gaps: number } };
type Globals = { __loftPerformTest?: Hook; __loftPerform?: { sender(): { locked?: boolean } | null; receiver(): { decoded?: number; [key: string]: unknown } | null };
  __loftVoice?: { subscribedIds(): string[]; allowedIds(): string[] } };

export const stage = (frames: readonly ServerMessage[]) => {
  const message = frames.findLast((m) => m.body.case === "performState");
  return message?.body.case === "performState" ? message.body.value : null;
};
export const voiceIds = (page: Page, method: "subscribedIds" | "allowedIds") =>
  page.evaluate((m) => (globalThis as Globals).__loftVoice?.[m]() ?? [], method);
export const enableSinger = (page: Page) => page.evaluate(() => {
  const hook = (globalThis as Globals).__loftPerformTest;
  if (!hook) throw new Error("Dev perform hook missing");
  hook.enableSinger();
});
export const locked = (page: Page) => page.evaluate(() => (globalThis as Globals).__loftPerform?.sender()?.locked ?? false);
export const decoded = (page: Page) => page.evaluate(() => (globalThis as Globals).__loftPerform?.receiver()?.decoded ?? 0);
type ThreadCounts = Record<string, number>;
type DecoderThreads = { ring: ThreadCounts; backing: ThreadCounts; fallbacks: unknown[]; samples: number };
export async function startCapture(page: Page) {
  await page.evaluate(async () => {
    const hook = (globalThis as Globals).__loftPerformTest;
    if (!hook) throw new Error("Dev perform hook missing");
    // M21 P3: where both continuous decoders run, over the whole capture window, not one read at its end. A decoder
    // rebuilt by an allowed anchor move is briefly "pending" until its worker reports; a fallback to "main" (or a
    // replaced decoder that fell back) must still be seen. Every 50 ms: count each thread value and latch any
    // audio_decoder_main_thread client event (the event ring holds 200, far more than 50 ms of events).
    type Sampler = DecoderThreads & { timer: ReturnType<typeof setInterval>; sweep(): void };
    const g = globalThis as { __loftDecoderThreads?: Sampler; __loftPlayback?: { decoderThread?(): string | null };
      __loftPerform?: { receiver(): { decoderThread?: string | null } | null }; __LOFT_E2E__?: { events?: readonly { name: string; at: number; data?: object }[] } };
    if (g.__loftDecoderThreads) clearInterval(g.__loftDecoderThreads.timer);
    const seen = new Set<unknown>();
    // The event ring is the page's whole history, so `fallbacks` covers this page so far, not only the capture window.
    const sweep = () => {
      for (const event of g.__LOFT_E2E__?.events ?? []) {
        if (event.name === "audio_decoder_main_thread" && !seen.has(event)) { seen.add(event); sampler.fallbacks.push(event); }
      }
    };
    const sampler: Sampler = { ring: {}, backing: {}, fallbacks: [], samples: 0, sweep, timer: setInterval(() => {
      sampler.samples++;
      const ring = String(g.__loftPerform?.receiver()?.decoderThread ?? "none"), backing = String(g.__loftPlayback?.decoderThread?.() ?? "none");
      sampler.ring[ring] = (sampler.ring[ring] ?? 0) + 1;
      sampler.backing[backing] = (sampler.backing[backing] ?? 0) + 1;
      sweep();
    }, 50) };
    g.__loftDecoderThreads = sampler;
    await hook.startRecording();
  });
}

export async function uploadPerform(page: Page, seconds = 18, ending = false) {
  const xsrf = (await page.context().cookies()).find((c) => c.name === "XSRF-TOKEN")?.value ?? "";
  const response = await page.request.post("/api/uploads", {
    headers: { "X-XSRF-TOKEN": xsrf },
    multipart: { file: { name: "F10-clicks.mp3", mimeType: "audio/mpeg", buffer: performMp3(seconds, ending) }, title: "F10 clicks" },
  });
  expect(response.status(), await response.text()).toBe(201);
  return await response.json() as { id: string; durationMs: number };
}
export async function queuePerform(page: Page, uploadId: string, perform = true, studioId = PUBLIC) {
  const response = await pageApi(page, "POST", `/api/studios/${studioId}/queue`, { source: "UPLOAD", uploadId, perform });
  expect(response.status(), await response.text()).toBe(201);
  return await response.json() as ItemDto;
}

/** Compute on-page, return only beat outcomes/statistics, never megabytes of PCM through the protocol. */
export async function measure(page: Page, firstBeat: number, lastBeat: number, validate = true) {
  // Serve this pure test module through Vite; it never enters the app/production module graph.
  const result = await page.evaluate(async ({ firstBeat, lastBeat }) => {
    const modulePath = "/e2e/live/perform-measurement.ts";
    const dsp = await import(modulePath) as { analyseBeat: typeof analyseBeat; summariseErrors: typeof summariseErrors;
      beatMs: typeof beatMs; clickHz: typeof clickHz; beepHz: typeof beepHz };
    const hook = (globalThis as Globals).__loftPerformTest!;
    hook.stopRecording();
    const { chunks, rate, gaps } = hook.recording();
    const sampler = (globalThis as { __loftDecoderThreads?: DecoderThreads & { timer: ReturnType<typeof setInterval>; sweep(): void } }).__loftDecoderThreads;
    // A final sweep: a fallback event recorded after the last 50 ms tick is still latched.
    if (sampler) { clearInterval(sampler.timer); sampler.sweep(); }
    const decoderThreads: DecoderThreads | null = sampler ? { ring: sampler.ring, backing: sampler.backing, fallbacks: sampler.fallbacks, samples: sampler.samples } : null;
    if (!chunks.length) throw new Error("No captured final mix");
    const origin = chunks[0]!.frame, end = chunks.at(-1)!.frame + chunks.at(-1)!.pcm.length;
    const pcm = new Float32Array(end - origin);
    for (const chunk of chunks) pcm.set(chunk.pcm, chunk.frame - origin);
    const clockAnomalies = chunks.slice(1).flatMap((chunk, i) => {
      const previous = chunks[i]!, expected = previous.renderFrame + previous.pcm.length;
      return chunk.renderFrame === expected ? [] : [{ frame: chunk.frame, sequence: chunk.sequence, expected, actual: chunk.renderFrame,
        deltaFrames: chunk.renderFrame - expected, songMs: (chunk.frame / rate - hook.anchorTime(0)!) * 1000 }];
    });
    // The anchor in force (ruling T18, ADR-0017): the product re-anchors when its mapping drifts > 20 ms and both the
    // backing and the voice ring follow. Each beat is judged against the mapping that was in force when it played,
    // from the dev-only move log (src/app/perform-test-trace.ts): zero(t) = final zero − Σ moves after t.
    type Move = { ctxTime: number; deltaMs: number; songBeforeMs: number; songAfterMs: number };
    const moves = ((globalThis as { __loftAnchorMoves?: Move[] }).__loftAnchorMoves ?? []).map((move) => ({ ...move }));
    const finalZero = hook.anchorTime(0)!;
    const zeroAt = (ctx: number) => finalZero - moves.filter((move) => move.ctxTime > ctx).reduce((sum, move) => sum + move.deltaMs / 1000, 0);
    const inForce = (songMs: number) => {
      let at = finalZero + songMs / 1000;
      for (let i = 0; i < 3; i++) at = zeroAt(at) + songMs / 1000;
      return at;
    };
    // A forward re-anchor (the song jumps ahead, songAfterMs > songBeforeMs) legitimately skips the song window it
    // sweeps; the backing also restarts its decoder there (precise-mp3 realignDecoder), audible again within one
    // 100 ms pump. So a beat whose 30 ms click overlaps [songBeforeMs, songAfterMs + 100 ms] of a forward move > 20 ms
    // may be skipped; nothing else may.
    const CLICK_MS = 30, REALIGN_MS = 100;
    const sweptBy = (songMs: number) => moves.find((move) => move.songAfterMs - move.songBeforeMs > 20 &&
      songMs + CLICK_MS >= move.songBeforeMs && songMs <= move.songAfterMs + REALIGN_MS) ?? null;
    const beats = [];
    for (let beat = firstBeat; beat <= lastBeat; beat++) {
      const expected = Math.round(inForce(dsp.beatMs(beat)) * rate) - origin;
      const outcome = dsp.analyseBeat(pcm, rate, expected, dsp.clickHz(beat), dsp.beepHz(beat), 0.24, 0.3);
      const skippedBy = outcome.kind === "ok" ? null : sweptBy(dsp.beatMs(beat));
      beats.push({ beat, ...outcome, clickOffsetMs: (outcome.clickSample - expected) * 1000 / rate, skippedBy });
    }
    const beatsNearClockAnomaly = beats.filter((beat) => clockAnomalies.some((anomaly) => Math.abs(origin + beat.clickSample - anomaly.frame) * 1000 / rate <= 50)).map((beat) => beat.beat);
    type Trace = { type: string; at: number; ctxTime?: number; rtp?: number; sample?: number | null; timestamp?: number; marginMs?: number; [key: string]: unknown };
    const diagnostics = (globalThis as { __loftTrace?: Trace[] }).__loftTrace ?? [];
    const missingTimelines = beats.filter((beat) => beat.kind !== "ok").map((beat) => {
      const ms = dsp.beatMs(beat.beat), expectedCtx = hook.anchorTime(ms)!;
      const frames = diagnostics.filter((e) => e.type === "encoded" && e.sample != null && Math.abs(e.sample / 48 - ms) < 80);
      return { beat: beat.beat, kind: beat.kind, frames: frames.map((frame) => {
        const timestamp = Math.round(frame.rtp! / 48000 * 1e6);
        const decoded = diagnostics.find((e) => e.type === "decoded" && e.timestamp != null && Math.abs(e.timestamp - timestamp) <= 2);
        return { ...frame, submitted: diagnostics.some((e) => e.type === "decode-input" && e.timestamp === timestamp),
          decoded: !!decoded, decodedTimestamp: decoded?.timestamp, timestampDeltaUs: decoded?.timestamp == null ? null : decoded.timestamp - timestamp,
          placement: diagnostics.filter((e) => e.type === "ring-margin" && e.timestamp != null && Math.abs(e.timestamp - timestamp) <= 2) };
      }), timeline: diagnostics.filter((e) => (e.ctxTime != null && e.ctxTime >= expectedCtx - 1.2 && e.ctxTime <= expectedCtx + 0.3) ||
        ["voice-state", "lease-acquire", "lease-result", "lease-release", "anchor", "anchor-move"].includes(e.type)) };
    });
    const inputTimes = new Set(diagnostics.filter((event) => event.type === "decode-input").map((event) => event.timestamp));
    const placedTimes = new Set(diagnostics.filter((event) => event.type === "ring-margin").map((event) => event.timestamp));
    const roundedTimes = diagnostics.filter((event) => event.type === "decoded" && event.timestamp != null && !inputTimes.has(event.timestamp) &&
      (inputTimes.has(event.timestamp - 1) || inputTimes.has(event.timestamp + 1))).map((event) => event.timestamp);
    const traceSummary = { nativeRoundedOutputs: roundedTimes.length, roundedOutputsPlaced: roundedTimes.filter((timestamp) => placedTimes.has(timestamp)).length,
      encodedFrames: diagnostics.filter((event) => event.type === "encoded").length,
      decodedChunks: diagnostics.filter((event) => event.type === "decoded").length,
      ringPlacements: diagnostics.filter((event) => event.type === "ring-placement").length };
    const complete = beats.filter((beat) => beat.kind === "ok");
    const skippedBeats = beats.filter((beat) => beat.skippedBy).map((beat) => ({ beat: beat.beat, kind: beat.kind, move: beat.skippedBy }));
    const measuredN = beats.length - skippedBeats.length;
    const offsets = complete.map((beat) => beat.clickOffsetMs).sort((a, b) => a - b);
    const clickOffsetMedianMs = offsets.length ? offsets[Math.floor(offsets.length / 2)]! : null;
    const stats = complete.length ? dsp.summariseErrors(complete.map((beat) => beat.errorMs)) : { n: 0, p50: null, p95: null, max: null };
    return { traceSummary, requestedN: beats.length, measuredN, skippedBeats, anchorMoves: moves, clickOffsetMedianMs, dropoutPct: 100 * (measuredN - complete.length) / Math.max(1, measuredN), diagnostics, missingTimelines, receiver: (globalThis as Globals).__loftPerform?.receiver() ?? null,
      decoderThreads, gaps, clockAnomalies, beatsNearClockAnomaly, beats, ...stats };
  }, { firstBeat, lastBeat });
  if (result.diagnostics.length) {
    const tracePath = test.info().outputPath(`perform-trace-${test.info().attachments.length}.json`);
    await writeFile(tracePath, JSON.stringify(result.diagnostics));
    await test.info().attach("perform-trace.json", { path: tracePath, contentType: "application/json" });
  }
  console.log("M6 alignment", JSON.stringify({ ...result, diagnostics: undefined }));
  // Kept with the test before any assertion, so a failed measurement has its beats and clock anomalies (L1).
  // On disk (outputPath), not only in the reporter's memory: the gate keeps the output directory.
  const measurementPath = test.info().outputPath(`perform-measurement-${test.info().attachments.length}.json`);
  await writeFile(measurementPath, JSON.stringify({ ...result, diagnostics: undefined }, null, 2));
  await test.info().attach("perform-measurement.json", { path: measurementPath, contentType: "application/json" });
  if (validate) assertMeasurement(result);
  return result;
}

function countOutputLatencyReads() {
  const g = globalThis as { __loftOutputLatencyReads?: number };
  g.__loftOutputLatencyReads = 0;
  const proto = AudioContext.prototype;
  const stamp = proto.getOutputTimestamp, latency = Object.getOwnPropertyDescriptor(proto, "outputLatency");
  proto.getOutputTimestamp = function (this: AudioContext) { g.__loftOutputLatencyReads!++; return stamp.call(this); };
  if (latency?.get) Object.defineProperty(proto, "outputLatency", { ...latency,
    get(this: AudioContext) { g.__loftOutputLatencyReads!++; return latency.get!.call(this) as number; } });
}

/** How many times the page read the audio output latency (Firefox pages only; KI-066). */
export const outputLatencyReads = (page: Page) =>
  page.evaluate(() => (globalThis as { __loftOutputLatencyReads?: number }).__loftOutputLatencyReads ?? null);

export async function participant(browser: Browser, baseURL: string | undefined, name: string, label: string, scriptReceiver = false, startup: { deferVoiceJoin?: boolean } = {}) {
  const context = await browser.newContext({ baseURL,
    ...(browser.browserType().name() === "firefox" ? {} : { permissions: ["microphone", "local-network-access"] }),
  });
  // perform.spec launches its own Firefox: watch its contexts too.
  watchContext(context);
  let releaseVoiceJoin = () => {};
  let voiceJoinRequested = Promise.resolve();
  if (startup.deferVoiceJoin) {
    let requested = () => {};
    const gate = new Promise<void>((resolve) => { releaseVoiceJoin = resolve; });
    voiceJoinRequested = new Promise<void>((resolve) => { requested = resolve; });
    let closed = false;
    context.once("close", () => { closed = true; releaseVoiceJoin(); });
    // Prepare the page outside the finite song window, while retaining a genuinely
    // late SFU connection. The real request and response pass through when released.
    await context.route("**/api/voice/token", async (route) => {
      requested();
      await gate;
      if (!closed) await route.continue();
    });
  }

  await watchIce(context, label);
  if (scriptReceiver) await context.addInitScript((late: boolean) => {
    (globalThis as { __loftTestLateScriptReceiver?: boolean }).__loftTestLateScriptReceiver = late;
    const globals = globalThis as { __loftTestScriptReceiver?: boolean; __loftScriptConnections?: RTCPeerConnection[]; __loftScriptProbe?: { frames: number; errors: number; first?: object; last?: object } };
    globals.__loftTestScriptReceiver = true;
    globals.__loftScriptProbe = { frames: 0, errors: 0 };
    globals.__loftScriptConnections = [];
    const Channel = MessageChannel;
    globalThis.MessageChannel = class extends Channel {
      constructor() {
        super();
        this.port1.addEventListener("message", ({ data }: MessageEvent<{ type?: string; metadata?: object; timestamp?: number; data?: ArrayBuffer }>) => {
          const probe = globals.__loftScriptProbe!;
          if (data?.type === "error") probe.errors++;
          if (data?.type === "frame") {
            probe.frames++;
            probe.last = { metadata: data.metadata, timestamp: data.timestamp, bytes: data.data?.byteLength,
              tail: data.data ? [...new Uint8Array(data.data).slice(-8)] : [] };
            probe.first ??= probe.last;
          }
        });
      }
    };
    const Native = RTCPeerConnection;
    globalThis.RTCPeerConnection = class extends Native {
      constructor(config?: RTCConfiguration) {
        if ((config as RTCConfiguration & { encodedInsertableStreams?: boolean })?.encodedInsertableStreams) throw new Error("Standard receiver must not enable encodedInsertableStreams");
        super(config);
        globals.__loftScriptConnections!.push(this);
      }
    };
  }, process.env.LOFT_PERFORM_RECEIVER_TIMING === "late");
  // KI-066: Firefox must never read the output latency (the first read can deadlock the tab). Count the app's reads.
  if (browser.browserType().name() === "firefox") await context.addInitScript(countOutputLatencyReads);
  const diagnostics = process.env.LOFT_PERFORM_DIAGNOSTICS === "true";
  await context.addInitScript(installPerformObservers, diagnostics);
  if (diagnostics) await context.route(/\/ring-worklet\.js(?:\?.*)?$/u, async (route) => {
    if (new URL(route.request().url()).searchParams.has("url")) { await route.continue(); return; }
    const response = await route.fetch();
    let body = await response.text();
    const replacements = [
      ["const out = outputs[0]?.[0];", "let diagnosticHoles = 0; const out = outputs[0]?.[0];"],
      ["const at = frame + i, slot = at % CAPACITY;", "const at = frame + i, slot = at % CAPACITY; if (this.tags[slot] !== at) diagnosticHoles++;"],
      ["this.until = frame + out.length;", `this.until = frame + out.length;
        this.diagnosticHoles = (this.diagnosticHoles ?? 0) + diagnosticHoles;
        if (currentFrame >= (this.diagnosticNext ?? 0)) {
          this.port.postMessage({diagnostic:'render', frame:currentFrame, holes:this.diagnosticHoles});
          this.diagnosticHoles = 0; this.diagnosticNext = currentFrame + 2400;
        }`],
    ];
    for (const [from, to] of replacements) {
      if (!body.includes(from!)) throw new Error("Diagnostic worklet seam changed");
      body = body.replace(from!, to!);
    }
    // Observation only: the real ring placement/concealment/clock logic is untouched.
    await route.fulfill({ response, body });
  });
  const page = track(await context.newPage());
  if (scriptReceiver) {
    page.on("console", message => {
      if (message.type() === "error" || /encoded|perform_.*failed|PRF/u.test(message.text())) console.log("standard listener console", message.type(), message.text());
    });
    page.on("pageerror", error => console.log("standard listener error", String(error)));
  }
  const wire = recordWire(page), sent: ClientMessage[] = [];
  page.on("websocket", (socket) => {
    if (!new URL(socket.url()).pathname.endsWith("/ws")) return;
    socket.on("framesent", ({ payload }) => {
      if (typeof payload !== "string") sent.push(fromBinary(ClientMessageSchema, new Uint8Array(payload)));
    });
  });
  const id = await onboardThroughScreens(page, name, label);
  // L1 attribution (M18 DBG-report): the Node-side wire first, the page's own view last (it may be stalled).
  onFailure(`perform ${label} wire`, "node", async () => ({ page: pageLabel(page), userId: id, browser: browser.browserType().name(),
    ...wireSummary(wire), sent: sent.slice(-100).map((m) => m.body.case) }));
  onFailure(`perform ${label} page`, "page", () => performPageState(page));
  // F2: a stalled Firefox listener main thread leaves a dated per-thread sample (support/diagnostics.ts).
  if (browser.browserType().name() === "firefox") watchResponsiveness(page, `perform ${label}`);
  return { page, id, wire, sent, voiceJoinRequested, releaseVoiceJoin };
}

/** One participant's perform/voice/playback state as its page sees it. Each hook is optional (a performer's
 * `__loftPerform` has no receiver, a listener's no sender), and one failing read never loses the others. */
const performPageState = (page: Page) => page.evaluate(() => {
  const g = globalThis as unknown as Record<string, Record<string, unknown> | undefined>;
  const read = (hook: string, method: string): unknown => {
    const fn = g[hook]?.[method];
    if (typeof fn !== "function") return null;
    try { return (fn as () => unknown).call(g[hook]); } catch (error) { return { error: String(error) }; }
  };
  return {
    url: location.href, visibility: document.visibilityState, at: performance.timeOrigin + performance.now(),
    sender: read("__loftPerform", "sender"), receiver: read("__loftPerform", "receiver"),
    voice: { status: read("__loftVoice", "status"), version: read("__loftVoice", "version"),
      subscribed: read("__loftVoice", "subscribedIds"), allowed: read("__loftVoice", "allowedIds") },
    playback: { pos: read("__loftPlayback", "positionMs"), channel: read("__loftPlayback", "channelId"), item: read("__loftPlayback", "itemId"),
      decoderThread: read("__loftPlayback", "decoderThread") },
    scriptProbe: g.__loftScriptProbe ?? null,
    events: ((g.__LOFT_E2E__?.events ?? []) as unknown[]).slice(-120),
  };
});

export function assertMeasurement(result: Awaited<ReturnType<typeof measure>>) {
  // M21 P3: both continuous decoders run in their worker; "main" is the recorded fallback that falls below real time on
  // a busy page (audio_decoder_main_thread). Every engine in the live matrix (Chromium, Firefox) has worker WebCodecs.
  // Judged over the whole capture window (startCapture's sampler), never one instantaneous read: "pending" (a decoder
  // rebuilt by an allowed anchor move, until its worker reports) and "none" (before the song) are not failures.
  const threads = result.decoderThreads;
  expect(threads, "decoder-thread sampler installed by startCapture").not.toBeNull();
  expect(threads!.fallbacks, "no audio_decoder_main_thread client event on this page up to the end of the measurement").toEqual([]);
  expect({ ring: threads!.ring.main ?? 0, backing: threads!.backing.main ?? 0 }, "neither decoder ever ran on the main thread").toEqual({ ring: 0, backing: 0 });
  expect({ ring: (threads!.ring.worker ?? 0) > 0, backing: (threads!.backing.worker ?? 0) > 0 }, "both decoders were seen running in their worker").toEqual({ ring: true, backing: true });
  expect(result.gaps, "no lost or duplicated final-mix capture blocks").toBe(0);
  // Only a beat swept by a recorded forward re-anchor may be missing, and at most one per browser (a run cannot pass
  // by skipping).
  expect(result.measuredN, "all requested beats but at most one are measured").toBeGreaterThanOrEqual(result.requestedN - 1);
  expect(result.beats.filter((beat) => beat.kind !== "ok" && !beat.skippedBy), "every requested beat is complete and detected (or swept by a recorded forward re-anchor)").toEqual([]);
  // The backing follows the anchor in force: every complete click keeps the same offset from it. The absolute offset
  // is not judged: the test recorder's frame labels can start whole 512-frame blocks off the context clock (0, −10.7,
  // −21.3 ms observed; P1's capture-label artefact), while within one recording the spread is ~0.1 ms. A backing that
  // ignored a move would sit a whole move (> 20 ms, the product's re-anchor threshold) off the others; 10 ms is half of it.
  expect(result.beats.filter((beat) => beat.kind === "ok" && Math.abs(beat.clickOffsetMs - (result.clickOffsetMedianMs ?? 0)) > 10)
    .map((beat) => ({ beat: beat.beat, clickOffsetMs: beat.clickOffsetMs, medianMs: result.clickOffsetMedianMs })),
  "every complete beat's click keeps the median offset from the anchor in force (±10 ms)").toEqual([]);
  expect(result.dropoutPct, "normal-network dropout %").toBeLessThanOrEqual(2);
  expect(result.p95, "absolute final beep−MP3-click error p95 ms").toBeLessThanOrEqual(30);
}

/** Sends bytes on the application's authenticated /ws socket; bypasses only disabled UI handling. */
export async function sendWorldCommand(page: Page, body: ClientBodyInit) {
  const bytes = [...toBinary(ClientMessageSchema, create(ClientMessageSchema, { body }))];
  await page.evaluate((payload) => {
    const send = (globalThis as { __loftWorldSend?: (bytes: number[]) => void }).__loftWorldSend;
    if (!send) throw new Error("Real world socket hook missing");
    send(payload);
  }, bytes);
}

/** RequestSnapshot is handled by the world actor, sends a fresh stage baseline, then a fresh
 * audible set on the next hearing tick. FIFO delivery plus applied voice version is a barrier
 * for commands preceding this request on the same socket, including their hearing effects.
 */
export async function snapshotBarrier(peer: Awaited<ReturnType<typeof participant>>) {
  const from = peer.wire.length;
  const old = peer.wire.findLast((message) => message.body.case === "voiceAudibleSet");
  const version = old?.body.case === "voiceAudibleSet" ? old.body.value.version : 0n;
  await sendWorldCommand(peer.page, { case: "requestSnapshot", value: {} });
  const afterSnapshot = () => {
    const fresh = peer.wire.slice(from), index = fresh.findIndex((message) => message.body.case === "snapshot");
    return index < 0 ? [] : fresh.slice(index + 1);
  };
  await expect.poll(() => afterSnapshot().some((message) => message.body.case === "performState") &&
    afterSnapshot().some((message) => message.body.case === "voiceAudibleSet" && message.body.value.version > version),
    { message: "actor snapshot, stage baseline and subsequent fresh hearing tick delivered in order" }).toBe(true);
  const stage = afterSnapshot().findLast((message) => message.body.case === "performState");
  const audible = afterSnapshot().findLast((message) => message.body.case === "voiceAudibleSet");
  if (stage?.body.case !== "performState" || audible?.body.case !== "voiceAudibleSet") throw new Error("Incomplete actor barrier");
  const appliedVersion = () => peer.page.evaluate(() => (globalThis as { __loftVoice?: { version(): string } }).__loftVoice?.version() ?? "0");
  await expect.poll(async () => BigInt(await appliedVersion())).toBeGreaterThanOrEqual(audible.body.value.version);
  return { stage: stage.body.value, audible: audible.body.value };
}
