import { firefox, type Browser, type Page } from "@playwright/test";
import { expect, firefoxLaunchOptions, test, watchBrowser } from "./support/diagnostics";

import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };

import { ApiSession } from "./live-client";
import { clearPublic, closeOpened, onFailureServerPlayback, enterPublic, leaveStudio, playbackOf, playing, PUBLIC, sample } from "./playback-page";
import { participant as listener, decoded, enableSinger, locked, measure, outputLatencyReads, queuePerform, stage, startCapture, uploadPerform, voiceIds, sendWorldCommand, snapshotBarrier } from "./perform-page";
import { avatarOf, blurPage } from "./world-page";
import { FIRST_BOOT_MS, waitForMap } from "../support";

async function logReceiverFailure(page: Page) {
  const diagnostic = await page.evaluate(async () => {
    const g = globalThis as { __loftPerform?: { receiver?: () => object }; __loftVoice?: { status(): string; subscribedIds(): string[] }; __loftScriptProbe?: object; __LOFT_E2E__?: { events: object[] }; __loftScriptConnections?: RTCPeerConnection[] };
    const connections = await Promise.all((g.__loftScriptConnections ?? []).map(async pc => {
      try {
        const stats = await pc.getStats();
        const inbound: { bytes?: number; packets?: number }[] = [];
        stats.forEach((stat: { type: string; bytesReceived?: number; packetsReceived?: number }) => {
          if (stat.type === "inbound-rtp") inbound.push({ bytes: stat.bytesReceived, packets: stat.packetsReceived });
        });
        return { state: pc.connectionState, ice: pc.iceConnectionState, gathering: pc.iceGatheringState, signaling: pc.signalingState,
          local: pc.localDescription?.type, remote: pc.remoteDescription?.type, inbound,
          receivers: pc.getReceivers().map(r => ({ kind: r.track.kind, transform: !!(r as unknown as { transform?: unknown }).transform })) };
      } catch (error) { return { state: pc.connectionState, error: String(error) }; }
    }));
    return { connections, receiver: g.__loftPerform?.receiver?.(), status: g.__loftVoice?.status(), subscribed: g.__loftVoice?.subscribedIds(), script: g.__loftScriptProbe, events: g.__LOFT_E2E__?.events };
  });
  console.log("M13 receiver failure", JSON.stringify(diagnostic));
}

test.afterEach(closeOpened);
const scriptBrowsers: Browser[] = [];
test.afterEach(async () => { for (const browser of scriptBrowsers.splice(0)) await browser.close(); });

for (const scriptReceiver of [false, true]) for (const lateJoiner of [false, true]) test(`perform ${scriptReceiver ? "script-transform" : "encoded-streams"} ${lateJoiner ? "three browsers with late join" : "two browsers"}: actual MP3 and final voice mix, booth and return`, async ({ browser, baseURL }, info) => {
  test.setTimeout(120_000);
  const useFirefox = scriptReceiver && process.env.LOFT_PERFORM_STANDARD_ENGINE !== "chromium";
  const launch = useFirefox ? firefoxLaunchOptions() : undefined;
  const standardBrowser = launch ? await firefox.launch({ ...launch, firefoxUserPrefs: { ...launch.firefoxUserPrefs,
    "media.navigator.streams.fake": true, "media.navigator.permission.disabled": true, "media.autoplay.default": 0,
    "media.peerconnection.ice.loopback": true,
    "media.peerconnection.ice.obfuscate_host_addresses": false,
    "media.peerconnection.ice.default_address_only": false, "media.peerconnection.ice.no_host": false,
  } }) : browser;
  if (useFirefox) { scriptBrowsers.push(standardBrowser); watchBrowser(standardBrowser); }
  const admin = await ApiSession.admin(); await clearPublic(admin, PUBLIC); onFailureServerPlayback(admin, PUBLIC);
  const a = await listener(browser, baseURL, "공연자", "perform-a");
  const b = await listener(standardBrowser, baseURL, "청중비", "perform-b", scriptReceiver);
  const aWire = a.wire, bWire = b.wire;
  await enterPublic(a.page); await enterPublic(b.page);
  if (scriptReceiver) await expect.poll(() => b.page.evaluate(() =>
    (globalThis as { __loftVoice?: { status(): string } }).__loftVoice?.status()),
    { timeout: 25_000, message: "standard listener completes its real voice connection before the song starts" }).toBe("connected").catch(async (error: unknown) => { await logReceiverFailure(b.page); throw error; });
  await enableSinger(a.page); await startCapture(b.page);
  // Cold page/map boot is readiness, not part of the 24 s playout measurement.
  // Budget rationale: ../support/world.ts FIRST_BOOT_MS (four-core full suite, n=55, max 9.4 s).
  // FX5-evidence/late-join-trace-phases.json: four-core full ×20, six cold late-join failures,
  // context creation → studio entry max 17.074 s; bootstrap must precede the finite song window.
  // Keep C's real voice-token request gated so its SFU join still happens mid-song.
  const c = lateJoiner ? await listener(standardBrowser, baseURL, "청중씨", "perform-c", scriptReceiver, { deferVoiceJoin: true }) : undefined;
  if (c) {
    await waitForMap(c.page, "hall-1f", { self: c.id, timeout: FIRST_BOOT_MS });
    await c.voiceJoinRequested;
  }

  const origin = await avatarOf(a.page, a.id);
  const upload = await uploadPerform(a.page, 24), item = await queuePerform(a.page, upload.id);
  await expect.poll(() => stage(bWire)?.performerUserId).toBe(a.id);
  await expect.poll(() => aWire.some((m) => m.body.case === "stageMove")).toBe(true);
  const moved = aWire.findLast((m) => m.body.case === "stageMove");
  if (moved?.body.case !== "stageMove") throw new Error("No authoritative booth move");
  const booth = { x: moved.body.value.x, y: moved.body.value.y };
  await expect.poll(() => avatarOf(a.page, a.id)).toMatchObject(booth);
  expect(booth).not.toEqual({ x: origin!.x, y: origin!.y });
  await expect.poll(() => locked(a.page), { timeout: 12_000 }).toBe(true);
  await blurPage(a.page); await a.page.keyboard.down("ArrowLeft");
  await playing(b.page, item.id);
  await expect.poll(() => decoded(b.page)).toBeGreaterThan(50).catch(async (error: unknown) => {
    await logReceiverFailure(b.page);
    throw error;
  });
  await a.page.keyboard.up("ArrowLeft");
  await expect.poll(() => avatarOf(a.page, a.id)).toMatchObject(booth);
  if (c) {
    expect(await c.page.evaluate(() => (globalThis as { __loftVoice?: { status(): string } }).__loftVoice?.status()),
      "the prepared late listener has not joined the SFU before the initial listener received PCM").toBe("connecting");
    c.releaseVoiceJoin();
    await enterPublic(c.page); await startCapture(c.page);
    await playing(c.page, item.id); await expect.poll(() => decoded(c.page)).toBeGreaterThan(25);
  }
  // Wait on the actual timeline, leaving the stage/anchor alive for measurement.
  const first = Math.max(4, Math.ceil(((await sample(c?.page ?? b.page)).pos ?? 0) / 500) + 2);
  const last = Math.min(first + 12, 42);
  expect(last - first).toBeGreaterThanOrEqual(6);
  await expect.poll(async () => (await sample(b.page)).pos, { timeout: 20_000 }).toBeGreaterThan(500 + last * 500 + 200);
  const measurements = [{ listener: "B", ...await measure(b.page, first, last) }];
  if (c) measurements.push({ listener: "C late join", ...await measure(c.page, first, last) });
  console.log("M13 alignment", `${scriptReceiver ? "script-transform" : "encoded-streams"}/${standardBrowser.browserType().name()}`,
    JSON.stringify(measurements.map(({ listener, p95, dropoutPct, n, gaps }) => ({ listener, p95, dropoutPct, n, gaps }))));
  await info.attach("alignment.json", { body: JSON.stringify(measurements, null, 2), contentType: "application/json" });
  if (useFirefox) for (const page of [b.page, ...(c ? [c.page] : [])]) {
    expect(await outputLatencyReads(page), "KI-066: a Firefox page never reads the output latency").toBe(0);
  }
  await expect.poll(async () => (await playbackOf(admin, PUBLIC)).nowPlaying, { timeout: 30_000 }).toBeNull();
  await expect.poll(() => avatarOf(a.page, a.id)).toMatchObject({ x: origin!.x, y: origin!.y });
});

test("talkback holds alone permit audience → performer subscription and disabled holds are ignored", async ({ browser, baseURL }) => {
  test.setTimeout(90_000);
  const admin = await ApiSession.admin(); await clearPublic(admin, PUBLIC);
  const a = await listener(browser, baseURL, "가수", "talkback-a"), b = await listener(browser, baseURL, "토크백", "talkback-b");
  const wires = a.wire;
  await enterPublic(a.page); await enterPublic(b.page);
  const upload = await uploadPerform(a.page, 35), item = await queuePerform(a.page, upload.id);
  await expect.poll(() => stage(wires)?.performerUserId).toBe(a.id);
  await expect.poll(() => voiceIds(a.page, "subscribedIds")).not.toContain(b.id);
  await blurPage(b.page); await b.page.keyboard.down("t");
  await expect.poll(() => stage(wires)?.talkbackUserIds).toContain(b.id);
  await expect.poll(() => voiceIds(a.page, "subscribedIds")).toContain(b.id);
  await expect.poll(() => voiceIds(b.page, "allowedIds")).toContain(a.id);
  await expect.poll(() => a.page.evaluate((id) => (globalThis as { __loftVoice?: { rms(id: string): number | null } }).__loftVoice?.rms(id) ?? 0, b.id),
    { message: "actual SFU talkback audio reaches performer", timeout: 12_000 }).toBeGreaterThan(0.05);
  await expect.poll(() => a.page.evaluate((id) => (globalThis as { __loftVoice?: { publicationStatus(id: string): { subscription: string } | null } }).__loftVoice?.publicationStatus(id)?.subscription ?? null, b.id)).toBe("subscribed");
  await b.page.keyboard.up("t");
  await expect.poll(() => stage(wires)?.talkbackUserIds).not.toContain(b.id);
  await expect.poll(() => voiceIds(a.page, "subscribedIds")).not.toContain(b.id);
  await expect.poll(() => a.page.evaluate((id) => (globalThis as { __loftVoice?: { rms(id: string): number | null } }).__loftVoice?.rms(id) ?? 0, b.id)).toBeLessThan(0.005);
  await a.page.getByRole("switch", { name: ko.perform.talkback.receive }).click();
  await expect.poll(() => stage(wires)?.talkbackEnabled).toBe(false);
  await blurPage(b.page); await b.page.keyboard.down("t");
  await expect(b.page.getByRole("button", { name: ko.perform.talkback.button })).toBeDisabled();
  await b.page.keyboard.up("t");
  const sentFrom = b.sent.length, wireFrom = [a.wire.length, b.wire.length];
  await sendWorldCommand(b.page, { case: "talkbackHold", value: { holding: true } });
  // B's request is ordered after its forced hold. Only after B receives its actor/tick replies
  // do we request A's baseline, so both recipients have drained any hold/hearing effects.
  const listenerState = await snapshotBarrier(b);
  const performerState = await snapshotBarrier(a);
  expect(b.sent.slice(sentFrom).some((message) => message.body.case === "talkbackHold" && message.body.value.holding),
    "the disabled hold was actually sent over the real socket").toBe(true);
  for (const [index, peer] of [a, b].entries()) {
    expect(peer.wire.slice(wireFrom[index]).filter((message) => message.body.case === "performState" && message.body.value.talkbackUserIds.includes(b.id)),
      "authoritative server rejected the disabled hold (no transient acceptance before either barrier)").toEqual([]);
  }
  for (const state of [listenerState.stage, performerState.stage]) {
    expect(state.itemId, "same active song, not an empty-stage negative").toBe(item.id);
    expect(state.performerUserId).toBe(a.id);
    expect(state.performerConnected).toBe(true);
    expect(state.talkbackEnabled).toBe(false);
    expect(state.talkbackUserIds, "authoritative server rejected the disabled hold").not.toContain(b.id);
  }
  expect(performerState.audible.audibleParticipantIds).not.toContain(b.id);
  expect(listenerState.audible.allowedListenerIds).not.toContain(a.id);
  expect(performerState.audible.allowedListenerIds).toContain(b.id);
  expect(listenerState.audible.audibleParticipantIds).toContain(a.id);
  expect(await voiceIds(a.page, "subscribedIds")).not.toContain(b.id);
  expect(await voiceIds(b.page, "allowedIds")).not.toContain(a.id);
  expect(await voiceIds(b.page, "subscribedIds")).toContain(a.id);
  await expect.poll(() => a.page.evaluate((id) => (globalThis as { __loftVoice?: { publicationStatus(id: string): { subscription: string } | null } }).__loftVoice?.publicationStatus(id)?.subscription ?? null, b.id),
    { message: "actual SFU receiver remains unsubscribed after the rejected disabled hold" }).not.toBe("subscribed");
});

test("absent performer plays normally; disconnect mid-song leaves the accompaniment timeline intact", async ({ browser, baseURL }) => {
  test.setTimeout(90_000);
  const admin = await ApiSession.admin(); await clearPublic(admin, PUBLIC);
  const a = await listener(browser, baseURL, "떠난가수", "absent-a"), b = await listener(browser, baseURL, "남은청중", "absent-b");
  const frames = b.wire;
  await enterPublic(a.page); await enterPublic(b.page);
  const upload = await uploadPerform(a.page, 15);
  const lead = await queuePerform(a.page, upload.id, false), absent = await queuePerform(a.page, upload.id);
  await leaveStudio(a.page);
  await playing(b.page, absent.id, 30_000);
  expect(stage(frames)?.itemId ?? "").toBe("");
  expect((await sample(b.page)).item).not.toBe(lead.id);
  await enterPublic(a.page);
  await enableSinger(a.page);
  const active = await queuePerform(a.page, upload.id);
  await playing(b.page, active.id, 30_000);
  await expect.poll(() => stage(frames)?.performerUserId).toBe(a.id);
  const before = await playbackOf(admin, PUBLIC), position = await sample(b.page);
  await a.page.context().close();
  await expect.poll(() => stage(frames)?.performerConnected).toBe(false);
  await expect.poll(() => voiceIds(b.page, "subscribedIds")).not.toContain(a.id);
  await expect.poll(async () => (await sample(b.page)).pos).toBeGreaterThan(position.pos! + 1500);
  const after = await playbackOf(admin, PUBLIC);
  expect(after.nowPlaying?.item.id).toBe(active.id);
  expect(after.nowPlaying?.startedAtServerMs).toBe(before.nowPlaying?.startedAtServerMs);
});


test("late PCM is discarded by the real ring and raises D only on the next song boundary", async ({ browser, baseURL }) => {
  test.setTimeout(70_000);
  const admin = await ApiSession.admin(); await clearPublic(admin, PUBLIC);
  const a = await listener(browser, baseURL, "지연가수", "delay-a"), b = await listener(browser, baseURL, "지연청중", "delay-b");
  await enterPublic(a.page); await enterPublic(b.page); await enableSinger(a.page);
  const upload = await uploadPerform(a.page, 14), first = await queuePerform(a.page, upload.id);
  const next = await queuePerform(a.page, upload.id);
  await playing(b.page, first.id);
  await expect.poll(() => b.page.evaluate(() => typeof (globalThis as { __loftRingTest?: { injectLate?: () => void } }).__loftRingTest?.injectLate)).toBe("function");
  const before = (await playbackOf(admin, PUBLIC)).nowPlaying!;
  await b.page.evaluate(() => {
    const hook = (globalThis as { __loftRingTest?: { injectLate?: () => void } }).__loftRingTest;
    if (!hook?.injectLate) throw new Error("Dev real-ring late injection missing");
    hook.injectLate();
  });
  await expect.poll(() => b.sent.some((m) => m.body.case === "performMarginReport" && m.body.value.itemId === first.id && m.body.value.lateChunks > 0),
    { timeout: 10_000, message: "actual worklet stats travel over the real socket" }).toBe(true);
  const during = (await playbackOf(admin, PUBLIC)).nowPlaying!;
  expect(during.item.id).toBe(first.id);
  expect(during.delayMs).toBe(before.delayMs);
  expect(during.startedAtServerMs).toBe(before.startedAtServerMs);
  await playing(b.page, next.id, 25_000);
  const after = await playbackOf(admin, PUBLIC);
  expect(after.nowPlaying?.delayMs).toBeGreaterThan(before.delayMs);
  expect(after.nowPlaying?.delayMs).toBeLessThanOrEqual(1500);
  const report = b.sent.find((m) => m.body.case === "performMarginReport" && m.body.value.itemId === first.id && m.body.value.lateChunks > 0);
  console.log("M6 delay", JSON.stringify({ beforeMs: before.delayMs, duringMs: during.delayMs, afterMs: after.nowPlaying?.delayMs,
    margin: report?.body.case === "performMarginReport" ? report.body.value : null }));
});


test("authoritative booth move locks walking and natural end restores the exact saved spot", async ({ browser, baseURL }) => {
  test.setTimeout(50_000);
  const admin = await ApiSession.admin(); await clearPublic(admin, PUBLIC);
  const a = await listener(browser, baseURL, "부스가수", "booth-a"), b = await listener(browser, baseURL, "부스청중", "booth-b");
  await enterPublic(a.page); await enterPublic(b.page);
  const origin = await avatarOf(a.page, a.id), upload = await uploadPerform(a.page, 9);
  const item = await queuePerform(a.page, upload.id);
  await expect.poll(() => a.wire.some((m) => m.body.case === "stageMove")).toBe(true);
  const moved = a.wire.findLast((m) => m.body.case === "stageMove");
  if (moved?.body.case !== "stageMove") throw new Error("No booth move");
  const booth = { x: moved.body.value.x, y: moved.body.value.y };
  await expect.poll(() => avatarOf(a.page, a.id)).toMatchObject(booth);
  await blurPage(a.page); await a.page.keyboard.down("ArrowLeft");
  await playing(b.page, item.id);
  await expect.poll(async () => (await sample(b.page)).pos).toBeGreaterThan(2000);
  await a.page.keyboard.up("ArrowLeft");
  await expect.poll(() => avatarOf(a.page, a.id)).toMatchObject(booth);
  await expect.poll(async () => (await playbackOf(admin, PUBLIC)).nowPlaying, { timeout: 20_000 }).toBeNull();
  await expect.poll(() => avatarOf(a.page, a.id)).toMatchObject({ x: origin!.x, y: origin!.y });
});
