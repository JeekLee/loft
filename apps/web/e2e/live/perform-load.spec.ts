import { expect, test } from "@playwright/test";

import { percentile, tickMetric } from "../load/harness";

import { ApiSession, BotSocket } from "./live-client";
import { silentMp3 } from "./mp3";
import { clientEvents, closeOpened, playing, sample } from "./playback-page";
import { assertMeasurement, decoded, enableSinger, locked, measure, participant, queuePerform, startCapture, uploadPerform } from "./perform-page";
import { clickDoor, mapView, rideTo } from "./world-page";

// R26: a fifth studio holds the two real browsers; M5's 4×8 bots + hall10 stay intact.
// Opt-in because this adds three minutes to a run: LOFT_PERFORM_LOAD=true VITE_FEATURE_PERFORM=true
// corepack pnpm e2e:live perform-load.spec.ts
// Large three-minute media traces corrupt on context close in Chromium/Playwright; JSON evidence is retained.
test.use({ trace: "off" });
const enabled = process.env.LOFT_PERFORM_LOAD === "true";
const seconds = 180;

test("load metrics profile exposes real loopback Tick measurements", async () => {
  test.skip(!enabled, "metrics exposure is opt-in for the load run only");
  const metrics = await tickMetric(`http://127.0.0.1:${process.env.LOFT_E2E_SERVER_PORT}`);
  expect(metrics.totals.count).toBeGreaterThan(0);
  expect(Number.isFinite(metrics.windowP99Ms)).toBe(true);
});

test("perform under M5 playback load: 42 bots + two actual browsers for three minutes", async ({ browser, baseURL }, info) => {
  test.skip(!enabled, "explicit three-minute load run only");
  test.setTimeout(480_000);
  const admin = await ApiSession.admin(), bots: BotSocket[] = [];
  let pinger: ReturnType<typeof setInterval> | undefined;
  const errors: string[] = [], outOfScope: string[] = [], receipts = new Map<string, { item: string; start: number; duration: number; at: number }[]>();
  let measuring = false;
  const queued: { session: ApiSession; studio: string; uploadId: string }[] = [];
  try {
    pinger = setInterval(() => { for (const bot of bots) if (!bot.closed) bot.send({ case: "ping", value: { clientSentAtMs: BigInt(Date.now()) } }); }, 5000);
    const allocations: { studioId: string; floor: number; slot: number }[] = [];
    for (let i = 0; i < 3; i++) {
      const owner = await ApiSession.onboarded(`부하주인${i}`, "perform-load-owner");
      const application = await owner.ok<{ id: string }>("POST", "/api/studio-applications", { name: `F10 부하 ${i}`, intro: "" });
      allocations.push(await admin.ok("POST", `/api/admin/studio-applications/${application.id}/approve`));
    }
    const studioIds = ["public-1", "public-2", ...allocations.slice(0, 2).map((a) => a.studioId)];
    const short = silentMp3(15);
    const hallUpload = await admin.uploadMp3(short, "hall.mp3", "F10 홀");
    await admin.ok("POST", "/api/admin/hall-playlist", { uploadId: hallUpload.id });
    for (let i = 0; i < 42; i++) {
      const session = await ApiSession.onboarded(`부하봇${i}`, "perform-load");
      const studio = studioIds[Math.floor(i / 8)] ?? null, channel = studio ? `studio:${studio}` : "hall";
      const mine: { item: string; start: number; duration: number; at: number }[] = [];
      receipts.set(String(i), mine);
      const bot = await BotSocket.join(session, (message, at) => {
        if (!measuring) return;
        const body = message.body;
        if (body.case === "error") errors.push(body.value.code);
        if (body.case === "performState" && body.value.studioId !== studio) outOfScope.push(`bot${i}:perform:${body.value.studioId}`);
        if (body.case !== "playbackState") return;
        const scope = studio ? message.scope?.studioId === studio : message.scope?.floorId === "1" && !message.scope.studioId;
        if (body.value.channelId !== channel || !scope) outOfScope.push(`bot${i}:playback:${body.value.channelId}`);
        const np = body.value.nowPlaying;
        if (np?.item && (mine.at(-1)?.item !== np.item.itemId || mine.at(-1)?.start !== Number(np.startedAtServerMs)))
          mine.push({ item: np.item.itemId, start: Number(np.startedAtServerMs), duration: np.item.durationMs, at });
      });
      bots.push(bot);
      if (studio) {
        if (i < 16) await bot.walkTo(112, 144);
        else {
          await bot.walkTo(80, 144); await bot.walkTo(80, 112);
          const from = bot.frames.length; bot.send({ case: "useElevator", value: { floorId: "2" } });
          const changed = await bot.next((m) => m.body.case === "floorChanged", from);
          if (changed.body.case === "floorChanged") {
            const self = changed.body.value.snapshot?.presences.find((p) => p.userId === bot.userId);
            if (self) bot.position = { x: self.x, y: self.y };
          }
          const allocation = allocations[Math.floor(i / 8) - 2]!;
          const x = [0, 144, 240, 336, 432][allocation.slot]!;
          await bot.walkTo(x, 144); await bot.walkTo(x, 112);
        }
        expect((await bot.enter(studio)).body.case).toBe("studioEntered");
        const upload = await session.uploadMp3(short, "short.mp3", `F10 곡 ${i}`);
        queued.push({ session, studio, uploadId: upload.id });
      }
    }
    const a = await participant(browser, baseURL, "부하가수", "perform-load-a"), b = await participant(browser, baseURL, "부하청중", "perform-load-b");
    a.page.on("pageerror", (e) => errors.push(e.message)); b.page.on("pageerror", (e) => errors.push(e.message));
    const dedicated = allocations[2]!;
    for (const { page } of [a, b]) {
      await rideTo(page, dedicated.floor); await clickDoor(page, { slot: dedicated.slot });
      await expect.poll(async () => (await mapView(page))?.mapId).toBe("studio");
    }
    await enableSinger(a.page); await startCapture(b.page);
    const upload = await uploadPerform(a.page, seconds + 15);
    const item = await queuePerform(a.page, upload.id, true, dedicated.studioId);
    await expect.poll(() => locked(a.page), { timeout: 12_000 }).toBe(true);
    await playing(b.page, item.id); await expect.poll(() => decoded(b.page)).toBeGreaterThan(25);
    const backend = `http://127.0.0.1:${process.env.LOFT_E2E_SERVER_PORT}`;
    const before = (await tickMetric(backend)).totals;
    expect(Number.isFinite(before.count), "load profile exposes real Tick metrics before measurement").toBe(true);
    const browserStarts = [a.wire.length, b.wire.length], measurementStarted = Date.now();
    measuring = true;
    console.log("M6 load phase", JSON.stringify({ people: 44, seconds, startedAt: measurementStarted }));
    for (const bot of bots) bot.send({ case: "requestPlayback", value: {} });
    for (let round = 0; round < 2; round++) for (const { session, studio, uploadId } of queued)
      await session.ok("POST", `/api/studios/${studio}/queue`, { source: "UPLOAD", uploadId });
    await expect.poll(() => Date.now() - measurementStarted, { timeout: (seconds + 5) * 1000, intervals: [1000] }).toBeGreaterThanOrEqual(seconds * 1000);
    expect((await sample(b.page)).item, "perform accompaniment survives the full three minutes").toBe(item.id);
    for (const [i, participant] of [a, b].entries()) for (const message of participant.wire.slice(browserStarts[i])) {
      if (message.body.case === "error") errors.push(message.body.value.code);
      if (message.body.case === "performState" && message.body.value.studioId !== dedicated.studioId) outOfScope.push(`browser${i}:perform`);
      if (message.body.case === "playbackState" && (message.body.value.channelId !== `studio:${dedicated.studioId}` || message.scope?.studioId !== dedicated.studioId)) outOfScope.push(`browser${i}:playback`);
    }
    const measuredMs = Date.now() - measurementStarted;
    measuring = false;
    const serverTick = await tickMetric(backend, before), alignment = await measure(b.page, 8, seconds * 2 - 2, false);
    const lateness: number[] = [];
    for (const mine of receipts.values()) for (let i = 1; i < mine.length; i++) {
      const previous = mine[i - 1]!, current = mine[i]!;
      lateness.push(current.at - previous.start - previous.duration);
    }
    lateness.sort((a, b) => a - b);
    for (const [i, participant] of [a, b].entries()) for (const name of ["perform_receiver_failed", "perform_sender_failed", "perform_audio_failed", "voice_encoded_hook_failed", "voice_encoded_stream_failed"]) {
      errors.push(...(await clientEvents(participant.page, name)).map(() => `browser${i}:${name}`));
    }
    const report = { seconds, measuredMs, bots: 42, browsers: 2, studios: 5, outOfScope, errors,
      unexpectedCloses: bots.filter((bot) => bot.closed).length, advances: lateness.length,
      advanceLatenessMs: { p99: percentile(lateness, 0.99), max: lateness.at(-1) }, serverTick, alignment };
    console.log("M6 load", JSON.stringify(report));
    await info.attach("perform-load.json", { body: JSON.stringify(report, null, 2), contentType: "application/json" });
    expect(report.outOfScope).toEqual([]); expect(report.errors).toEqual([]); expect(report.unexpectedCloses).toBe(0);
    expect(report.advances).toBeGreaterThan(100);
    expect(report.advanceLatenessMs.p99).toBeLessThan(50);
    expect(report.serverTick.windowP99Ms).toBeLessThan(20);
    assertMeasurement(alignment);
  } finally {
    if (pinger) clearInterval(pinger);
    for (const bot of bots) bot.close();
    await closeOpened();
  }
});
