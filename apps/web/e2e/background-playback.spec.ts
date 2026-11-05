/// <reference lib="dom" />
import { devices, expect, test } from "@playwright/test";

import { silentMp3 } from "./live/mp3";

const pixel = { ...devices["Pixel 7"] };
Reflect.deleteProperty(pixel, "defaultBrowserType");
test.use(pixel);

test("Android native mp3 advances while hidden and exposes local Media Session controls", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ status: 401, contentType: "application/json", body: "{}" }));
  await page.route("**/background.mp3", (route) => route.fulfill({ contentType: "audio/mpeg", body: silentMp3(60) }));
  await page.goto("/");
  await page.evaluate(async () => {
    const playerPath = "/src/features/playback-player/lib/audio-element-player.ts";
    const sessionPath = "/src/entities/playback/model/playback-session.ts";
    const mediaPath = "/src/features/playback-player/lib/media-session.ts";
    const contextPath = "/src/shared/lib/audio/context.ts";
    const { createAudioElementPlayer } = await import(playerPath);
    const { createPlaybackSession } = await import(sessionPath);
    const { bindPlaybackMediaSession } = await import(mediaPath);
    const { createSharedAudio } = await import(contextPath);
    const element = new Audio(); element.id = "background-audio"; document.body.append(element);
    const shared = createSharedAudio();
    const audio = createAudioElementPlayer({ audio: shared, createElement: () => element });
    const video = { load() {}, play() {}, seek() {}, positionMs: () => null, setVolume() {}, stop() {}, onEvent: () => () => {}, dispose() {}, mount() {} };
    const fetchMedia = async () => ({ audioUrl: "/background.mp3", coverUrl: null, expiresAt: Date.now() + 600_000 });
    const session = createPlaybackSession({ now: () => Date.now(), clockOffset: () => 0, requestPlayback() {}, fetchMedia, audio, video,
      unlock: { report() {}, clear() {} }, storage: null });
    bindPlaybackMediaSession(session, () => "테스트 작업실", fetchMedia);
    document.addEventListener("visibilitychange", () => session.visibilityChanged(document.visibilityState === "visible"));
    session.setChannel("studio:test");
    session.receive({ channelId: "studio:test", version: 1n, listenerDelayMs: 0, upcoming: [], nowPlaying: {
      startedAtServerMs: Date.now(), delayMs: 0, item: { itemId: "mp3", source: "UPLOAD", sourceRef: "upload", title: "Background song",
        durationMs: 60_000, thumbnailUrl: null, addedBy: { userId: "adder", name: "Adder" }, perform: false, lyrics: "NONE", hasCover: false },
    } });
    // A user gesture is supplied below; native autoplay can be blocked on Android.
    document.body.addEventListener("click", () => audio.play(), { once: true });
  });
  await page.locator("body").click({ position: { x: 4, y: 4 } });
  const position = () => page.locator("#background-audio").evaluate((el) => (el as HTMLAudioElement).currentTime);
  await expect.poll(position).toBeGreaterThan(0.1);
  await expect.poll(() => page.evaluate(() => navigator.mediaSession.metadata?.title)).toBe("Background song");
  expect(await page.evaluate(() => navigator.mediaSession.metadata?.album)).toBe("Loft · 테스트 작업실");
  const before = await position();
  await page.evaluate(() => {
    Object.defineProperty(document, "visibilityState", { configurable: true, value: "hidden" });
    document.dispatchEvent(new Event("visibilitychange"));
  });
  await expect.poll(position).toBeGreaterThan(before + 1);
  expect(await page.locator("#background-audio").evaluate((el) => (el as HTMLAudioElement).paused)).toBe(false);
  await page.evaluate(() => {
    Reflect.deleteProperty(document, "visibilityState");
    document.dispatchEvent(new Event("visibilitychange"));
  });
  await expect.poll(position).toBeGreaterThan(before + 1.2);
});

test("Android shared voice graph keeps rendering an audible stream while hidden", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ status: 401, contentType: "application/json", body: "{}" }));
  await page.goto("/");
  await page.evaluate(async () => {
    const contextPath = "/src/shared/lib/audio/context.ts";
    const voicePath = "/src/entities/voice/lib/web-audio-output.ts";
    const { createSharedAudio } = await import(contextPath);
    const { createWebAudioOutput } = await import(voicePath);
    const shared = createSharedAudio();
    const ctx = shared.context();
    const oscillator = ctx.createOscillator();
    const stream = ctx.createMediaStreamDestination();
    oscillator.connect(stream); oscillator.start();
    const voice = createWebAudioOutput({ analysers: true, sharedContext: () => ctx, destination: () => shared.master() });
    voice.attach("remote", stream.stream.getAudioTracks()[0]); voice.setGain("remote", 0.1);
    document.body.addEventListener("click", () => void voice.resume(), { once: true });
    // Observable graph output/clock, using the same adapter as LiveKit remote audio.
    Object.assign(window, { voiceProbe: () => ({ time: ctx.currentTime, state: ctx.state, rms: voice.rms("remote") }) });
  });
  await page.locator("body").click({ position: { x: 4, y: 4 } });
  const probe = () => page.evaluate(() => (window as unknown as { voiceProbe(): { time: number; state: string; rms: number } }).voiceProbe());
  await expect.poll(async () => (await probe()).rms).toBeGreaterThan(0.1);
  const before = (await probe()).time;
  await page.evaluate(() => {
    Object.defineProperty(document, "visibilityState", { configurable: true, value: "hidden" });
    document.dispatchEvent(new Event("visibilitychange"));
  });
  await expect.poll(async () => (await probe()).time).toBeGreaterThan(before + 1);
  expect((await probe()).state).toBe("running");
  expect((await probe()).rms).toBeGreaterThan(0.1);
});
