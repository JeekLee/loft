/// <reference lib="dom" />
import { ClientMessageSchema, create, Facing, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { expect, test } from "./hermetic-fixtures";
import { silentMp3 } from "./live/mp3";
import { answerPing } from "./pong";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };

for (const resume of ["visibilitychange", "pageshow"] as const) {
  test(`background return through ${resume} clears away and requests playback without rejoining`, async ({ page }) => {
    await page.route("**/api/me", route => route.fulfill({ json: { id: "me", email: "ios@example.com", role: "USER",
      nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatar.default, onboarding: "COMPLETE" } }));
    await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
    await page.route("**/api/voice/token", route => route.fulfill({ status: 403, json: {} }));
    const wire: string[] = [];
    await page.routeWebSocket(/\/ws$/, ws => {
      ws.onMessage(data => {
        if (typeof data === "string" || answerPing(ws, data)) return;
        const { body } = fromBinary(ClientMessageSchema, new Uint8Array(data));
        wire.push(body.case === "setAway" ? `away:${body.value.away}` : body.case ?? "unknown");
        if (body.case === "joinWorld" || body.case === "requestSnapshot") ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, {
          scope: { worldId: "loft", floorId: "1" }, body: { case: "snapshot", value: { seq: 1n, selfUserId: "me",
            floor: { floorId: "1", number: 1, mapId: "hall-1f" }, presences: [{ userId: "me", displayName: "루나", tag: "1234",
              appearance: avatar.default, x: 176, y: 144, facing: Facing.DOWN, away: false }] } },
        }))));
      });
    });
    await page.goto("/");
    await expect.poll(() => wire.filter(c => c === "requestPlayback").length).toBeGreaterThan(0);
    await page.evaluate(() => {
      Object.defineProperty(document, "visibilityState", { configurable: true, value: "hidden" });
      document.dispatchEvent(new Event("visibilitychange"));
    });
    await expect.poll(() => wire.at(-1)).toBe("away:true");
    // A bfcache pageshow while still hidden must not clear away.
    await page.evaluate(() => window.dispatchEvent(new PageTransitionEvent("pageshow", { persisted: true })));
    expect(wire.at(-1)).toBe("away:true");
    const playbackBefore = wire.filter(c => c === "requestPlayback").length;
    const snapshotsBefore = wire.filter(c => c === "requestSnapshot").length;
    const joinsBefore = wire.filter(c => c === "joinWorld").length;
    await page.evaluate(resume => {
      Object.defineProperty(document, "visibilityState", { configurable: true, value: "visible" });
      if (resume === "pageshow") window.dispatchEvent(new PageTransitionEvent("pageshow", { persisted: true }));
      else document.dispatchEvent(new Event("visibilitychange"));
    }, resume);
    await expect.poll(() => wire.filter(c => c === "requestPlayback").length).toBeGreaterThan(playbackBefore);
    await expect.poll(() => wire.filter(c => c === "requestSnapshot").length).toBeGreaterThan(snapshotsBefore);
    await expect.poll(() => wire.at(-1)).toBe("away:false");
    expect(wire.filter(c => c === "joinWorld")).toHaveLength(joinsBefore);
  });
}

test("native music and the remote voice graph coexist across attach, hidden return, and detach", async ({ page }, info) => {
  await page.route("**/api/me", route => route.fulfill({ status: 401 }));
  await page.route(/\/coexist\.mp3(?:\?.*)?$/, route => route.fulfill({ contentType: "audio/mpeg", body: silentMp3(30) }));
  await page.goto("/");
  await page.evaluate(async () => {
    const audioPath = "/src/features/playback-player/lib/audio-element-player.ts";
    const contextPath = "/src/shared/lib/audio/context.ts";
    const voicePath = "/src/entities/voice/lib/web-audio-output.ts";
    const { createAudioElementPlayer } = await import(audioPath);
    const { createSharedAudio } = await import(contextPath);
    const { createWebAudioOutput } = await import(voicePath);
    const shared = createSharedAudio();
    const ctx = shared.context();
    const oscillator = ctx.createOscillator(); const stream = ctx.createMediaStreamDestination();
    oscillator.connect(stream); oscillator.start();
    const voice = createWebAudioOutput({ analysers: true, sharedContext: () => ctx, destination: () => shared.master() });
    const elements: HTMLAudioElement[] = [];
    const music = createAudioElementPlayer({ audio: shared, createElement: () => { const el = new Audio(); elements.push(el); return el; } });
    music.load("/coexist.mp3", 0);
    document.body.addEventListener("click", () => { music.play(); void shared.resume(); }, { once: true });
    const attach = () => { voice.attach("remote", stream.stream.getAudioTracks()[0]); voice.setGain("remote", .1); };
    Object.assign(window, { coexist: { attach, detach: () => voice.detach("remote"),
      changeMusic: () => { music.load("/coexist.mp3?next", 0); music.play(); },
      probe: () => ({ music: music.positionMs(), paused: elements.filter(el => el.src.includes("coexist.mp3")).at(-1)?.paused,
        rms: voice.rms("remote"), context: ctx.state, audioSession: (navigator as Navigator & { audioSession?: { type: string } }).audioSession?.type ?? null }),
      dispose: () => { voice.dispose(); music.dispose(); oscillator.stop(); stream.stream.getTracks().forEach((track: MediaStreamTrack) => track.stop()); } } });
  });
  type Probe = { music: number | null; paused: boolean; rms: number | null; context: string; audioSession: string | null };
  type Harness = { coexist: { attach(): void; detach(): void; changeMusic(): void; probe(): Probe; dispose(): void } };
  const probe = () => page.evaluate(() => (window as unknown as Harness).coexist.probe());
  await page.locator("body").click({ position: { x: 4, y: 4 } });
  await expect.poll(async () => (await probe()).music).toBeGreaterThan(100);
  await page.evaluate(() => (window as unknown as Harness).coexist.attach());
  await expect.poll(async () => (await probe()).rms).toBeGreaterThan(.1);
  const before = (await probe()).music!;
  await page.evaluate(() => {
    Object.defineProperty(document, "visibilityState", { configurable: true, value: "hidden" });
    document.dispatchEvent(new Event("visibilitychange"));
  });
  await expect.poll(async () => (await probe()).music).toBeGreaterThan(before + 500);
  await page.evaluate(() => (window as unknown as Harness).coexist.changeMusic());
  await expect.poll(async () => (await probe()).music).toBeGreaterThan(100);
  expect((await probe()).rms).toBeGreaterThan(.1);
  await page.evaluate(() => {
    Object.defineProperty(document, "visibilityState", { configurable: true, value: "visible" });
    window.dispatchEvent(new PageTransitionEvent("pageshow", { persisted: true }));
    (window as unknown as Harness).coexist.detach();
  });
  const after = (await probe()).music!;
  await expect.poll(async () => (await probe()).music).toBeGreaterThan(after + 200);
  expect((await probe()).paused).toBe(false);
  await info.attach("audio-session-evidence", { body: JSON.stringify(await probe()), contentType: "application/json" });
  await page.evaluate(() => (window as unknown as Harness).coexist.dispose());
});
