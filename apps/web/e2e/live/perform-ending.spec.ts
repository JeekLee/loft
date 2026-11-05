import { expect, test, type Page } from "@playwright/test";

import { ApiSession } from "./live-client";
import { clearPublic, closeOpened, enterPublic, playbackOf, playing, PUBLIC } from "./playback-page";
import { participant, queuePerform, stage, startCapture, uploadPerform } from "./perform-page";
import type { analyseBeat } from "./perform-measurement";

test.skip(process.env.VITE_FEATURE_PERFORM !== "true", "perform live acceptance opts into the feature");
test.afterEach(async () => {
  await closeOpened();
  const admin = await ApiSession.admin(); await clearPublic(admin, PUBLIC);
  await admin.ok("PUT", `/api/studios/${PUBLIC}/playback/delay`, { delayMs: 500 });
});
const endingMs = 9800;
type Capture = { anchorTime(ms: number): number | null; enableSinger(endingMs: number): void; stopRecording(): void;
  recording(): { chunks: { frame: number; pcm: Float32Array }[]; rate: number; gaps: number } };
type Hooks = { __loftPerformTest: Capture };
const zeroAt = (page: Page) => page.evaluate(() => (globalThis as unknown as Hooks).__loftPerformTest.anchorTime(0)!);

async function endingMix(page: Page, zero: number, expectedMs: number) {
  return page.evaluate(async ({ zero, expectedMs }) => {
    const path = "/e2e/live/perform-measurement.ts";
    const dsp = await import(path) as { analyseBeat: typeof analyseBeat };
    const hook = (globalThis as unknown as Hooks).__loftPerformTest;
    hook.stopRecording();
    const { chunks, rate, gaps } = hook.recording();
    const origin = chunks[0]!.frame, end = chunks.at(-1)!.frame + chunks.at(-1)!.pcm.length;
    const pcm = new Float32Array(end - origin);
    for (const chunk of chunks) pcm.set(chunk.pcm, chunk.frame - origin);
    const beat = dsp.analyseBeat(pcm, rate, Math.round((zero + expectedMs / 1000) * rate) - origin, 7000, 3200, 0.24, 0.3);
    const original = dsp.analyseBeat(pcm, rate, Math.round((zero + 9.8) * rate) - origin, 7000, 3200, 0.24, 0.3);
    return { ...beat, originalClickAmplitude: original.clickAmplitude, gaps, heardAtSongMs: (origin + beat.beepSample) / rate * 1000 - zero * 1000 };
  }, { zero, expectedMs });
}

for (const delayMs of [400, 1500]) for (const next of [false, true]) {
  test(`final vocal drains after server end and performer never replays: D=${delayMs}, ${next ? "next perform" : "IDLE"}`, async ({ browser, baseURL }, info) => {
    test.setTimeout(65_000);
    const admin = await ApiSession.admin(); await clearPublic(admin, PUBLIC);
    await admin.ok("PUT", `/api/studios/${PUBLIC}/playback/delay`, { delayMs });
    const a = await participant(browser, baseURL, "끝가수", `ending-a-${delayMs}-${next}`);
    const b = await participant(browser, baseURL, "끝청중", `ending-b-${delayMs}-${next}`);
    await enterPublic(a.page); await enterPublic(b.page);
    await a.page.evaluate((ms) => (globalThis as unknown as Hooks).__loftPerformTest.enableSinger(ms), endingMs);
    await startCapture(a.page); await startCapture(b.page);
    const upload = await uploadPerform(a.page, 10, true), first = await queuePerform(a.page, upload.id);
    const following = next ? await queuePerform(a.page, upload.id) : null;
    await playing(b.page, first.id);
    await expect.poll(() => stage(b.wire)?.itemId).toBe(first.id);
    const np = (await playbackOf(admin, PUBLIC)).nowPlaying!;
    expect(np.delayMs).toBe(delayMs);
    expect(np.item.durationMs - endingMs).toBeLessThan(delayMs);
    const [aZero, bZero] = await Promise.all([zeroAt(a.page), zeroAt(b.page)]);
    await expect.poll(async () => (await playbackOf(admin, PUBLIC)).nowPlaying?.item.id ?? null,
      { timeout: 20_000 }).toBe(following?.id ?? null);
    // Wait on rendered recording samples, through the outgoing audible deadline and possible replay window.
    await expect.poll(() => a.page.evaluate(({ zero, durationMs, delayMs }) => {
      const { chunks, rate } = (globalThis as unknown as Hooks).__loftPerformTest.recording();
      const last = chunks.at(-1);
      return !!last && (last.frame + last.pcm.length) / rate > zero + (durationMs + delayMs + 500) / 1000;
    }, { zero: aZero, durationMs: np.item.durationMs, delayMs }), { timeout: 10_000 }).toBe(true);
    const [listener, performerReplay] = await Promise.all([
      endingMix(b.page, bZero, endingMs), endingMix(a.page, aZero, endingMs + delayMs),
    ]);
    console.log("FIXA ending", JSON.stringify({ delayMs, next, listener, performerReplay }));
    await info.attach("ending-mix.json", { body: JSON.stringify({ delayMs, next, listener, performerReplay }, null, 2), contentType: "application/json" });
    expect(listener.gaps).toBe(0); expect(performerReplay.gaps).toBe(0);
    expect(listener.kind, "distinct final 3.2 kHz vocal and 7 kHz accompaniment both heard in the listener's final mix").toBe("ok");
    expect(Math.abs(listener.errorMs)).toBeLessThanOrEqual(30);
    expect(listener.heardAtSongMs - (np.item.durationMs - delayMs), "vocal onset is after the authoritative server-end instant on this output timeline").toBeGreaterThan(0);
    expect(performerReplay.originalClickAmplitude, "performer heard the original final accompaniment click").toBeGreaterThan(0.16);
    expect(performerReplay.clickAmplitude, "no replay of the final 7 kHz accompaniment after performer stage teardown").toBeLessThan(0.02);
  });
}
