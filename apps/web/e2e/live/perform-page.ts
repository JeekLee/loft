/// <reference lib="dom" />
import { expect, type Page, type Browser } from "@playwright/test";
import { ClientMessageSchema, fromBinary, type ClientMessage, type ServerMessage } from "@loft/protocol";

import { analyseBeat, beatMs, beepHz, clickHz, summariseErrors } from "./perform-measurement";
import { performMp3 } from "./perform-mp3";
import { type ItemDto, PUBLIC, track } from "./playback-page";
import { onboardThroughScreens, pageApi, recordWire } from "./world-page";

type Chunk = { frame: number; renderFrame: number; sequence: number; pcm: Float32Array };
type Hook = { enableSinger(): void; anchorTime(ms: number): number | null; startRecording(): Promise<void>;
  stopRecording(): void; recording(): { chunks: Chunk[]; rate: number; gaps: number } };
type Globals = { __loftPerformTest?: Hook; __loftPerform?: { sender(): { locked?: boolean } | null; receiver(): { decoded?: number } | null };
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
export async function startCapture(page: Page) {
  await page.evaluate(async () => {
    const hook = (globalThis as Globals).__loftPerformTest;
    if (!hook) throw new Error("Dev perform hook missing");
    await hook.startRecording();
  });
}

export async function uploadPerform(page: Page, seconds = 18) {
  const xsrf = (await page.context().cookies()).find((c) => c.name === "XSRF-TOKEN")?.value ?? "";
  const response = await page.request.post("/api/uploads", {
    headers: { "X-XSRF-TOKEN": xsrf },
    multipart: { file: { name: "F10-clicks.mp3", mimeType: "audio/mpeg", buffer: performMp3(seconds) }, title: "F10 clicks",
      lyricsKind: "LRC", lyrics: "[00:00.50]하나\n[00:04.50]둘\n[00:08.50]셋" },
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
export async function measure(page: Page, firstBeat: number, lastBeat: number) {
  // Serve this pure test module through Vite; it never enters the app/production module graph.
  const result = await page.evaluate(async ({ firstBeat, lastBeat }) => {
    const modulePath = "/e2e/live/perform-measurement.ts";
    const dsp = await import(modulePath) as { analyseBeat: typeof analyseBeat; summariseErrors: typeof summariseErrors;
      beatMs: typeof beatMs; clickHz: typeof clickHz; beepHz: typeof beepHz };
    const hook = (globalThis as Globals).__loftPerformTest!;
    hook.stopRecording();
    const { chunks, rate, gaps } = hook.recording();
    if (!chunks.length) throw new Error("No captured final mix");
    const origin = chunks[0]!.frame, end = chunks.at(-1)!.frame + chunks.at(-1)!.pcm.length;
    const pcm = new Float32Array(end - origin);
    for (const chunk of chunks) pcm.set(chunk.pcm, chunk.frame - origin);
    const clockAnomalies = chunks.slice(1).flatMap((chunk, i) => {
      const previous = chunks[i]!, expected = previous.renderFrame + previous.pcm.length;
      return chunk.renderFrame === expected ? [] : [{ frame: chunk.frame, sequence: chunk.sequence, expected, actual: chunk.renderFrame,
        deltaFrames: chunk.renderFrame - expected, songMs: (chunk.frame / rate - hook.anchorTime(0)!) * 1000 }];
    });
    const beats = [];
    for (let beat = firstBeat; beat <= lastBeat; beat++) {
      const expected = Math.round(hook.anchorTime(dsp.beatMs(beat))! * rate) - origin;
      const outcome = dsp.analyseBeat(pcm, rate, expected, dsp.clickHz(beat), dsp.beepHz(beat), 0.24, 0.3);
      beats.push({ beat, ...outcome });
    }
    const beatsNearClockAnomaly = beats.filter((beat) => clockAnomalies.some((anomaly) => Math.abs(origin + beat.clickSample - anomaly.frame) * 1000 / rate <= 50)).map((beat) => beat.beat);
    return { gaps, clockAnomalies, beatsNearClockAnomaly, beats, ...dsp.summariseErrors(beats.map((b) => b.errorMs)) };
  }, { firstBeat, lastBeat });
  console.log("M6 alignment", JSON.stringify(result));
  expect(result.gaps, "contiguous final-mix recording").toBe(0);
  expect(result.beats.filter((b) => b.kind !== "ok"), "every requested beat is complete and detected").toEqual([]);
  expect(result.p95, "absolute final beep−MP3-click error p95 ms").toBeLessThanOrEqual(30);
  return result;
}

export async function participant(browser: Browser, baseURL: string | undefined, name: string, label: string) {
  const context = await browser.newContext({ baseURL, permissions: ["microphone", "local-network-access"] });
  // Real-ring injection belongs to the test process, not the F7 production implementation.
  await context.addInitScript(() => {
    const Native = AudioWorkletNode;
    const g = globalThis as { __loftRingTest?: { injectLate(): void } };
    globalThis.AudioWorkletNode = class extends Native {
      constructor(ctx: BaseAudioContext, name: string, options?: AudioWorkletNodeOptions) {
        super(ctx, name, options);
        if (name === "loft-perform-ring") g.__loftRingTest = { injectLate: () => {
          for (let i = 0; i < 10; i++) this.port.postMessage({ type: "chunk", target: Math.round((ctx.currentTime - 0.1) * 48000), pcm: new Float32Array(960) });
        } };
      }
    };
  });
  const page = track(await context.newPage());
  const wire = recordWire(page), sent: ClientMessage[] = [];
  page.on("websocket", (socket) => {
    if (!new URL(socket.url()).pathname.endsWith("/ws")) return;
    socket.on("framesent", ({ payload }) => {
      if (typeof payload !== "string") sent.push(fromBinary(ClientMessageSchema, new Uint8Array(payload)));
    });
  });
  const id = await onboardThroughScreens(page, name, label);
  return { page, id, wire, sent };
}
