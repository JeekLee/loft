/// <reference lib="dom" />
import { execFileSync } from "node:child_process";
import { createHmac, randomBytes } from "node:crypto";
import { createSocket } from "node:dgram";
import { mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { createServer } from "node:net";
import { tmpdir } from "node:os";
import { join } from "node:path";

import { expect, test } from "@playwright/test";

let directory: string, container: string, port: number;
const key = randomBytes(12).toString("hex"), secret = randomBytes(32).toString("hex");
const token = (identity: string) => {
  const part = (o: object) => Buffer.from(JSON.stringify(o)).toString("base64url");
  const body = `${part({ alg: "HS256", typ: "JWT" })}.${part({ iss: key, sub: identity, nbf: Math.floor(Date.now() / 1000) - 10,
    exp: Math.floor(Date.now() / 1000) + 300, video: { room: "alignment", roomJoin: true, canPublish: true, canSubscribe: true, canPublishSources: ["microphone"], canPublishData: false, canUpdateOwnMetadata: false } })}`;
  return `${body}.${createHmac("sha256", secret).update(body).digest("base64url")}`;
};
test.beforeAll(async () => {
  port = await new Promise<number>((resolve) => { const s = createServer(); s.listen(0, "127.0.0.1", () => { const a = s.address(); const p = typeof a === "object" && a ? a.port : 0; s.close(() => resolve(p)); }); });
  const udp = await new Promise<number>((resolve) => { const s = createSocket("udp4"); s.bind(0, "127.0.0.1", () => { const p = s.address().port; s.close(() => resolve(p)); }); });
  directory = mkdtempSync(join(tmpdir(), "loft-f7-")); container = `loft-f7-${process.pid}`;
  writeFileSync(join(directory, "livekit.yaml"), `port: ${port}\nbind_addresses: ["127.0.0.1"]\nrtc:\n  tcp_port: 0\n  udp_port: ${udp}\n  node_ip: 127.0.0.1\n  use_external_ip: false\n  enable_loopback_candidate: true\n  interfaces:\n    includes: [lo]\n`);
  execFileSync("docker", ["run", "-d", "--rm", "--name", container, "--network", "host", "-e", "LIVEKIT_KEYS", "-v", `${directory}/livekit.yaml:/etc/livekit.yaml:ro`,
    "livekit/livekit-server:v1.13.11", "--dev", "--config", "/etc/livekit.yaml"], { env: { ...process.env, LIVEKIT_KEYS: `${key}: ${secret}` }, stdio: "ignore" });
  await expect.poll(async () => { try { return (await fetch(`http://127.0.0.1:${port}`)).status; } catch { return 0; } }).toBe(200);
});
test.afterAll(() => {
  if (container) { try { execFileSync("docker", ["rm", "-f", container], { stdio: "ignore" }); } catch { /* Already stopped. */ } }
  if (directory) rmSync(directory, { recursive: true, force: true });
});

// Structural browser ports keep this Node TS project independent of the app's TS project.
type Sender = { ready: Promise<boolean>; stop(): Promise<void>; stats(): object };
type ReceiverStats = { decoded: number; lateChunks: number; [key: string]: number | boolean };
type Receiver = { ready: Promise<boolean>; stop(): void; stats(): ReceiverStats };
type Harness = {
  audio: { context(): AudioContext; master(): GainNode };
  ctx: AudioContext;
  hooks: object;
  room: { publications(): { sid: string }[]; setSubscribed(sid: string, value: boolean): void; disconnect(): void; setMicrophoneEnabled(enabled: boolean, deviceId: string | null): Promise<string>; publishPerformTrack(track: MediaStreamTrack): Promise<() => Promise<void>> };
  anchor: { ctxTimeAt(p: number): number };
  perform: { startPerformSender(options: object): Sender; startPerformReceiver(options: object): Receiver };
  neteq: GainNode;
  input?: GainNode;
  sender?: Sender;
  receiver?: Receiver;
  captured: { frame: number; pcm: Float32Array }[];
  reports: object[];
  localNames: string[];
  remoteNames: string[];
};
declare global { interface Window { performHarness: Harness } }

for (const latencyMs of [0, 120]) test(`real LiveKit: two-page final click/beep alignment with ${latencyMs} ms calibrated input`, async ({ browser }) => {
  // Chromium 156 requires a local-network grant for localhost -> the loopback SFU.
  const singer = await browser.newPage({ permissions: ["local-network-access"] });
  const listener = await browser.newPage({ permissions: ["local-network-access"] });
  const epoch = Date.now() + 6500;
  for (const [page, identity, delay] of [[singer, "singer", 0], [listener, "listener", 500]] as const) {
    const access = token(identity);
    // Exact least-privilege video grants of LiveKitTokenIssuer; never log the signed token.
    expect(JSON.parse(Buffer.from(access.split(".")[1]!, "base64url").toString()).video).toEqual({
      room: "alignment", roomJoin: true, canPublish: true, canSubscribe: true,
      canPublishSources: ["microphone"], canPublishData: false, canUpdateOwnMetadata: false,
    });
    await page.route("**/perform-test", (route) => route.fulfill({ contentType: "text/html", body: "<!doctype html><title>Perform audio measurement</title>" }));
    await page.goto("/perform-test");
    await page.evaluate(async ({ identity, delay, epoch, url, token }) => {
      const refreshPath = "/@react-refresh";
      const refresh = await import(refreshPath);
      refresh.default.injectIntoGlobalHook(window);
      Object.assign(window, { $RefreshReg$: () => {}, $RefreshSig$: () => (type: unknown) => type, __vite_plugin_react_preamble_installed__: true });
      const audioPath = "/src/shared/lib/audio/index.ts", hooksPath = "/src/entities/voice/model/encoded-audio.ts";
      const roomPath = "/src/entities/voice/api/livekit-room.ts", performPath = "/src/features/perform-voice/index.ts";
      const { sharedAudio, createSongAnchor, keepAudioClockAlive } = await import(audioPath);
      const { createEncodedAudioRegistry } = await import(hooksPath);
      const { createLiveKitRoom } = await import(roomPath);
      const perform = await import(performPath);
      const ctx = sharedAudio.context() as AudioContext; await sharedAudio.resume();
      keepAudioClockAlive(ctx); await new Promise((r) => setTimeout(r, 150));
      const anchor = createSongAnchor({ context: ctx, now: () => performance.timeOrigin + performance.now(), performanceNow: () => performance.now(), clockOffset: () => 0, startedAtServerMs: epoch, delayMs: delay });
      const hooks = createEncodedAudioRegistry();
      const localNames: string[] = [], remoteNames: string[] = [];
      const createScope = hooks.createScope;
      hooks.createScope = () => {
        const scope = createScope(), sender = scope.attachSender, receiver = scope.attachReceiver;
        scope.attachSender = (endpoint: unknown, name: string) => { localNames.push(name); sender(endpoint, name); };
        scope.attachReceiver = (endpoint: unknown, identity: string, name: string) => { remoteNames.push(name); receiver(endpoint, identity, name); };
        return scope;
      };
      const neteq = ctx.createGain(); neteq.connect(sharedAudio.master());
      const events = {
        publicationsChanged: () => { for (const p of room.publications()) room.setSubscribed(p.sid, true); },
        trackSubscribed: (_identity: string, _sid: string, track: MediaStreamTrack) => { ctx.createMediaStreamSource(new MediaStream([track])).connect(neteq); },
        trackUnsubscribed() {}, participantLeft() {}, micChanged() {}, activeSpeakers() {}, reconnecting() {}, reconnected() {}, disconnected() {},
      };
      const room = createLiveKitRoom(events, ctx, hooks);
      const allowed = [identity === "singer" ? "listener" : "singer"];
      room.setSubscriptionPermissions(allowed);
      await room.connect(url, token); room.setSubscriptionPermissions(allowed);
      window.performHarness = { audio: sharedAudio, ctx, hooks, room, anchor, perform, neteq, captured: [], reports: [], localNames, remoteNames };
    }, { identity, delay, epoch, url: `ws://127.0.0.1:${port}`, token: access });
  }
  await listener.evaluate(async () => {
    const h = window.performHarness;
    const source = `class Capture extends AudioWorkletProcessor {
      process(inputs) { const pcm=inputs[0]?.[0]; if(pcm) this.port.postMessage({frame:currentFrame,pcm:pcm.slice()}); return true; }
    } registerProcessor("f7-capture",Capture);`;
    const url = URL.createObjectURL(new Blob([source], { type: "text/javascript" }));
    await h.ctx.audioWorklet.addModule(url); URL.revokeObjectURL(url);
    const capture = new AudioWorkletNode(h.ctx, "f7-capture");
    h.audio.master().connect(capture); capture.connect(h.ctx.destination);
    capture.port.onmessage = (e) => h.captured.push(e.data);
    h.receiver = h.perform.startPerformReceiver({
      hooks: h.hooks, performerIdentity: "singer", itemId: "item", anchor: h.anchor, audio: h.audio,
      audibility: { current: () => true, subscribe: () => () => {} },
      sendReport: (r: object) => h.reports.push(r), setNetEqMuted: (muted: boolean) => { h.neteq.gain.value = muted ? 0 : 1; },
    });
    if (!await h.receiver.ready) throw new Error("receiver setup failed");
  });
  // A normal microphone is already published. Perform must replace it, then restore it.
  expect(await singer.evaluate(() => window.performHarness.room.setMicrophoneEnabled(true, null))).toBe("ok");
  await expect.poll(() => listener.evaluate(() => window.performHarness.room.publications().length)).toBe(1);
  const locked = await singer.evaluate(async ({ latencyMs }) => {
    const h = window.performHarness;
    h.input = h.ctx.createGain();
    const unusedStream = h.ctx.createMediaStreamDestination();
    h.sender = h.perform.startPerformSender({
      transport: { hooks: h.hooks, suspendMicrophone: () => ({
        ready: h.room.setMicrophoneEnabled(false, null).then((value) => { if (value !== "ok") throw new Error("mic suspension failed"); }),
        restore: async () => { if (await h.room.setMicrophoneEnabled(true, null) !== "ok") throw new Error("mic restoration failed"); },
      }), publishTrack: (t: MediaStreamTrack) => h.room.publishPerformTrack(t) },
      anchor0: h.anchor, calibratedLatencyMs: latencyMs, audio: h.audio,
      // Method-error test: inject at the captured-mic AudioContext boundary. Another synthetic
      // MediaStream loop would add its own uncalibrated 18 ms input-device delay (F10's scope).
      openMicrophone: async () => unusedStream.stream, createInput: () => h.input!,
    });
    return { ready: await h.sender.ready, stats: h.sender.stats() };
  }, { latencyMs });
  expect(locked.ready, JSON.stringify(locked.stats)).toBe(true);
  await expect.poll(() => listener.evaluate(() => ({
    count: window.performHarness.room.publications().length,
    namedPerform: window.performHarness.remoteNames.includes("perform"),
  }))).toEqual({ count: 1, namedPerform: true });
  for (const [page, frequency, offset] of [[singer, 2400, latencyMs], [listener, 600, 0]] as const) {
    await page.evaluate(async ({ frequency, offset }) => {
      const path = "/src/features/perform-voice/model/timing.ts"; const { markerTone } = await import(path);
      const h = window.performHarness;
      for (let beat = 0; beat < 6; beat++) {
        const tone: Float32Array<ArrayBuffer> = markerTone(frequency);
        const buffer = h.ctx.createBuffer(1, tone.length, 48000); buffer.copyToChannel(tone, 0);
        const source = h.ctx.createBufferSource(); source.buffer = buffer;
        source.connect(h.input ?? h.audio.master()); source.start(h.anchor.ctxTimeAt(500 + beat * 500 + offset));
      }
    }, { frequency, offset });
  }
  await expect.poll(() => listener.evaluate(() => {
    const h = window.performHarness; return h.ctx.currentTime - h.anchor.ctxTimeAt(4000);
  }), { timeout: 15000 }).toBeGreaterThan(0);
  const result = await listener.evaluate(async () => {
    const path = "/src/features/perform-voice/model/timing.ts"; const { findMarker } = await import(path);
    const h = window.performHarness;
    const errors: number[] = [], end = h.captured.at(-1)!.frame + 128, pcm = new Float32Array(end);
    for (const chunk of h.captured) pcm.set(chunk.pcm, chunk.frame);
    for (let beat = 0; beat < 6; beat++) {
      const expected = Math.round(h.anchor.ctxTimeAt(500 + beat * 500) * 48000);
      const section = pcm.subarray(expected - 1920, expected + 3360);
      const click = findMarker(section, 600), beep = findMarker(section, 2400);
      if (!click || !beep) throw new Error(`missing final-mix tone ${beat}: ${JSON.stringify(h.receiver!.stats())}`);
      errors.push((beep.offset - click.offset) / 48);
    }
    const stats = h.receiver!.stats(); h.receiver!.stop();
    return { errors, stats, reports: h.reports };
  });
  await singer.evaluate(async () => { const h = window.performHarness; await h.sender!.stop();
    if (h.localNames.filter((name) => name === "perform").length !== 1 || h.localNames.filter((name) => name !== "perform").length !== 2)
      throw new Error("ordinary microphone was not replaced/restored exactly once"); });
  await expect.poll(() => listener.evaluate(() => window.performHarness.room.publications().length)).toBe(1);
  await singer.evaluate(() => window.performHarness.room.disconnect());
  await listener.evaluate(() => window.performHarness.room.disconnect());
  const absolute = result.errors.map(Math.abs).sort((a, b) => a - b);
  const p95 = absolute[Math.ceil(absolute.length * 0.95) - 1]!;
  console.log(JSON.stringify({ latencyMs, errorsMs: result.errors, p95Ms: p95, receiver: result.stats }));
  expect(result.stats.decoded).toBeGreaterThan(100); expect(result.reports.length).toBeGreaterThan(0);
  expect(p95).toBeLessThanOrEqual(5);
  await singer.close(); await listener.close();
});

test("production-shaped grants reject unknown source; probe same-source microphone publications", async ({ browser }) => {
  const page = await browser.newPage({ permissions: ["local-network-access"] });
  await page.route("**/grant-probe", (route) => route.fulfill({ contentType: "text/html", body: "<!doctype html><title>Grant probe</title>" }));
  await page.goto("/grant-probe");
  const result = await page.evaluate(async ({ url, token }) => {
    // This probe intentionally uses the native SDK to check whether duplicate sources are allowed.
    // Application publication still goes through the entity adapter and always replaces the old mic.
    const sdkPath = "/node_modules/.vite/deps/livekit-client.js";
    const { Room, Track } = await import(sdkPath);
    const ctx = new AudioContext({ sampleRate: 48000 }); await ctx.resume();
    const room = new Room({ webAudioMix: { audioContext: ctx }, adaptiveStream: false, dynacast: false });
    room.localParticipant.setTrackSubscriptionPermissions(false, []);
    const tracks: MediaStreamTrack[] = [];
    const makeTrack = () => {
      const destination = ctx.createMediaStreamDestination(); const track = destination.stream.getAudioTracks()[0]!;
      tracks.push(track); return track;
    };
    try {
      await room.connect(url, token, { autoSubscribe: false });
      let unknownDenied = false;
      try { await room.localParticipant.publishTrack(makeTrack(), { name: "unknown-probe", source: Track.Source.Unknown }); }
      catch { unknownDenied = true; }
      await room.localParticipant.publishTrack(makeTrack(), { name: "mic-a", source: Track.Source.Microphone });
      let secondAccepted = true;
      try { await room.localParticipant.publishTrack(makeTrack(), { name: "mic-b", source: Track.Source.Microphone }); }
      catch { secondAccepted = false; }
      const publications = [...room.localParticipant.trackPublications.values()] as { trackName: string; source: string }[];
      return { unknownDenied, secondAccepted, names: publications.map((p) => p.trackName), sources: publications.map((p) => p.source) };
    } finally {
      await room.disconnect(); tracks.forEach((track) => track.stop()); await ctx.close();
    }
  }, { url: `ws://127.0.0.1:${port}`, token: token("grant-probe") });
  expect(result.unknownDenied).toBe(true);
  expect(result.sources).toEqual(result.secondAccepted ? ["microphone", "microphone"] : ["microphone"]);
  expect(result.names).toEqual(result.secondAccepted ? ["mic-a", "mic-b"] : ["mic-a"]);
  console.log("LiveKit restricted-grant source probe", JSON.stringify(result));
  await page.close();
});
