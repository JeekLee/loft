/// <reference lib="dom" />
import { devices, expect, test } from "./hermetic-fixtures";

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
    const shared = createSharedAudio();
    const audio = createAudioElementPlayer({ audio: shared, createElement: () => { const el = new Audio(); document.body.append(el); return el; } });
    const video = { load() {}, play() {}, seek() {}, positionMs: () => null, setVolume() {}, stop() {}, onEvent: () => () => {}, dispose() {}, mount() {} };
    const fetchMedia = async () => ({ audioUrl: "/background.mp3", coverUrl: null, expiresAt: Date.now() + 600_000 });
    const session = createPlaybackSession({ now: () => Date.now(), clockOffset: () => 0, requestPlayback() {}, fetchMedia, audio, video,
      unlock: { report() {}, clear() {} }, storage: null });
    bindPlaybackMediaSession(session, () => "테스트 작업실", fetchMedia);
    document.addEventListener("visibilitychange", () => session.visibilityChanged(document.visibilityState === "visible"));
    session.setChannel("studio:test");
    session.receive({ channelId: "studio:test", version: 1n, listenerDelayMs: 0, upcoming: [], nowPlaying: {
      startedAtServerMs: Date.now(), delayMs: 0, item: { itemId: "mp3", source: "UPLOAD", sourceRef: "upload", title: "Background song",
        durationMs: 60_000, thumbnailUrl: null, addedBy: { userId: "adder", name: "Adder" }, perform: false, hasCover: false },
    } });
    // A user gesture is supplied below; native autoplay can be blocked on Android.
    document.body.addEventListener("click", () => audio.play(), { once: true });
  });
  await page.locator("body").click({ position: { x: 4, y: 4 } });
  const position = () => page.locator('audio[src*="background.mp3"]').evaluate((el) => (el as HTMLAudioElement).currentTime);
  await expect.poll(position).toBeGreaterThan(0.1);
  await expect.poll(() => page.evaluate(() => navigator.mediaSession.metadata?.title)).toBe("Background song");
  expect(await page.evaluate(() => navigator.mediaSession.metadata?.album)).toBe("Loft · 테스트 작업실");
  const before = await position();
  await page.evaluate(() => {
    Object.defineProperty(document, "visibilityState", { configurable: true, value: "hidden" });
    document.dispatchEvent(new Event("visibilitychange"));
  });
  await expect.poll(position).toBeGreaterThan(before + 1);
  expect(await page.locator('audio[src*="background.mp3"]').evaluate((el) => (el as HTMLAudioElement).paused)).toBe(false);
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

test("Android hidden boundary keeps native output alive and starts the new item without a lead timer", async ({ page }) => {
  await page.route("**/api/me", route => route.fulfill({ status: 401, contentType: "application/json", body: "{}" }));
  await page.route("**/transition.mp3", route => route.fulfill({ contentType: "audio/mpeg", body: silentMp3(3) }));
  await page.goto("/");
  await page.evaluate(async () => {
    const playerPath = "/src/features/playback-player/lib/audio-element-player.ts";
    const sessionPath = "/src/entities/playback/model/playback-session.ts";
    const contextPath = "/src/shared/lib/audio/context.ts";
    const { createAudioElementPlayer } = await import(playerPath);
    const { createPlaybackSession } = await import(sessionPath);
    const { createSharedAudio } = await import(contextPath);
    const elements: HTMLAudioElement[] = [];
    const audio = createAudioElementPlayer({ audio: createSharedAudio(), createElement: () => {
      const el = new Audio(); elements.push(el); document.body.append(el); return el;
    } });
    const session = createPlaybackSession({ now: () => Date.now(), clockOffset: () => 0, requestPlayback() {}, audio,
      fetchMedia: async () => ({ audioUrl: "/transition.mp3", expiresAt: Date.now() + 600000 }),
      unlock: { report() {}, clear() {} }, storage: null });
    document.addEventListener("visibilitychange", () => session.visibilityChanged(document.visibilityState === "visible"));
    const start = Date.now();
    const state = (id: string, started: number, version: bigint) => ({ channelId: "studio:test", version, listenerDelayMs: 500, upcoming: [],
      nowPlaying: { startedAtServerMs: started, delayMs: 500, item: { itemId: id, source: "UPLOAD", sourceRef: id,
        title: id, durationMs: 3000, perform: false, hasCover: false, thumbnailUrl: null, addedBy: { userId: "me", name: "me" } } } });
    session.setChannel("studio:test"); session.receive(state("first", start, 1n));
    document.body.addEventListener("click", () => {
      // Explicitly unlock both normal output and the lead/fetch loop using the same user gesture.
      audio.keepAlive(true); audio.play();
    }, { once: true });
    const gaps: number[] = [];
    let observing = false;
    // F27: measure in the page, not at the Node poll. F8: subscribe before the trigger, so observing playing
    // cannot race the next 10ms gap sample and leave secondPlayingAt null.
    let secondPlayingAt: number | null = null, hidden = false, triggerError: string | null = null;
    const offPlaying = session.store.subscribe((state: { player: string }, previous: { player: string }) => {
      if (secondPlayingAt === null && session.debugView().itemId() === "second" && state.player === "playing" && previous.player !== "playing") secondPlayingAt = Date.now();
    });
    const observer = setInterval(() => {
      if (observing && elements.every(el => el.paused || el.ended)) gaps.push(Date.now());
    }, 10);
    Object.assign(window, { transitionProbe: () => ({ id: session.debugView().itemId(), status: session.store.getState().player,
      hidden, triggerError, secondPlayingAt, gaps: gaps.length, time: Date.now(), expectedStart: start + 5000, playing: elements.filter(el => !el.paused && !el.ended).length,
      endedItems: elements.filter(el => el.src.includes("transition.mp3") && el.ended).length,
      loopPlaying: elements.some(el => el.src.startsWith("blob:") && !el.paused && !el.ended),
      items: elements.filter(el => el.src.includes("transition.mp3")).length }),
      hideAndQueue: async () => {
        await new Promise(resolve => setTimeout(resolve, Math.max(0, start + 3000 - Date.now())));
        observing = true;
        Object.defineProperty(document, "visibilityState", { configurable: true, value: "hidden" });
        document.dispatchEvent(new Event("visibilitychange"));
        // Arrives at the server end; preserve D's outgoing tail, then start the future next item at zero.
        session.receive(state("second", start + 4500, 2n));
      }, disposeTransition: () => { clearInterval(observer); offPlaying(); session.dispose(); } });
    // The scenario clock runs in the page: once the first item plays (the precondition the Node side used to poll for
    // before calling hideAndQueue), hide at the server boundary. A Node-driven call arrived late whenever poll round
    // trips under CPU pressure outlasted the boundary, shifting the whole scenario (F27).
    document.body.addEventListener("click", () => void (async () => {
      while (session.store.getState().player !== "playing") await new Promise(resolve => setTimeout(resolve, 10));
      await (window as unknown as { hideAndQueue(): Promise<void> }).hideAndQueue();
      hidden = true;
      // A rejected trigger would otherwise vanish and fail only as `hidden` false at the poll timeout (review-A4 M3).
    })().catch((error: unknown) => { triggerError = String(error); }), { once: true });
  });
  await page.locator("body").click({ position: { x: 4, y: 4 } });
  const probe = () => page.evaluate(() => (window as unknown as { transitionProbe(): { id: string; status: string; hidden: boolean; triggerError: string | null; secondPlayingAt: number | null; gaps: number; time: number; expectedStart: number; playing: number; items: number; endedItems: number; loopPlaying: boolean } }).transitionProbe());
  await expect.poll(async () => (await probe()).status).toBe("playing");
  // At the server boundary the listener is still playing its last 500ms.
  // A rejected in-page trigger fails at once (a throw inside the poll callback is not retried).
  await expect.poll(async () => { const p = await probe(); expect(p.triggerError, "in-page trigger").toBeNull(); return p.hidden; }, { message: "hidden at the server boundary" }).toBe(true);
  await expect.poll(async () => (await probe()).id).toBe("second");
  await expect.poll(async () => (await probe()).status).toBe("playing");
  const result = await probe();
  expect(result.secondPlayingAt).not.toBeNull();
  expect(result.secondPlayingAt!).toBeLessThan(result.expectedStart);
  expect(result.items).toBe(2);
  expect(result.playing).toBeGreaterThan(0);
  expect(result.gaps).toBe(0);
  // The hidden source ends early too: keep the channel alive while no next state arrives.
  // Local budget (unchanged): real media time — the 3 s second item starts at expectedStart (start + 5 s) and ends about
  // 3 s later, i.e. up to ~5 s after this poll starts near the boundary, plus playback slack.
  await expect.poll(async () => (await probe()).endedItems, { timeout: 10000 }).toBe(2);
  const completed = await probe();
  expect(completed.loopPlaying).toBe(true);
  expect(completed.gaps).toBe(0);
  await page.evaluate(() => (window as unknown as { disposeTransition(): void }).disposeTransition());
});

test("Android normal to perform keeps native continuity through delayed bytes and the precise lead", async ({ page }) => {
  await page.route("**/api/me", route => route.fulfill({ status: 401, contentType: "application/json", body: "{}" }));
  await page.route("**/transition.mp3", route => route.fulfill({ contentType: "audio/mpeg", body: silentMp3(3) }));
  await page.goto("/");
  await page.evaluate(async () => {
    const playerPath = "/src/features/playback-player/lib/audio-element-player.ts";
    const sessionPath = "/src/entities/playback/model/playback-session.ts";
    const contextPath = "/src/shared/lib/audio/context.ts";
    const { createAudioElementPlayer } = await import(playerPath);
    const { createPlaybackSession } = await import(sessionPath);
    const { createSharedAudio } = await import(contextPath);
    const elements: HTMLAudioElement[] = [];
    const shared = createSharedAudio();
    const audio = createAudioElementPlayer({ audio: shared, createElement: () => {
      const el = new Audio(); elements.push(el); document.body.append(el); return el;
    } });
    const precisePath = "/src/features/playback-player/lib/precise-mp3-player.ts";
    const { createPreciseMp3Player } = await import(precisePath);
    const preciseAudio = createPreciseMp3Player({ audio: shared, fallback: createAudioElementPlayer({ audio: shared }),
      now: () => Date.now(), performanceNow: () => performance.now(), clockOffset: () => 0,
      fetchBytes: async () => {
        await new Promise(resolve => setTimeout(resolve, 600));
        return (await fetch("/transition.mp3")).arrayBuffer();
      } });
    // Observe the native scheduling boundary, including start(0) ("now") and starts with a PCM offset.
    // isAudible() describes render readiness: currentTime runs ahead of the hardware output timestamp. Comparing
    // Date.now() at that notification to the server's output deadline incorrectly reports an early lead (F7).
    // Keep both the actual source start and the authoritative SongAnchor deadline on the AudioContext clock.
    const ctx = shared.context();
    const leadStarts: { actualStart: number; expectedStart: number | null; offset: number }[] = [];
    const createBufferSource = ctx.createBufferSource;
    ctx.createBufferSource = () => {
      const source = createBufferSource.call(ctx);
      const startSource = source.start.bind(source);
      source.start = (...args: Parameters<AudioBufferSourceNode["start"]>) => {
        leadStarts.push({ actualStart: Math.max(ctx.currentTime, args[0] ?? 0),
          expectedStart: preciseAudio.anchor()?.ctxTimeAt(0) ?? null, offset: args[1] ?? 0 });
        startSource(...args);
      };
      return source;
    };
    const session = createPlaybackSession({ now: () => Date.now(), clockOffset: () => 0, requestPlayback() {}, audio, preciseAudio,
      fetchMedia: async () => ({ audioUrl: "/transition.mp3", expiresAt: Date.now() + 600000 }),
      unlock: { report() {}, clear() {} }, storage: null });
    document.addEventListener("visibilitychange", () => session.visibilityChanged(document.visibilityState === "visible"));
    const start = Date.now();
    const state = (id: string, started: number, version: bigint) => ({ channelId: "studio:test", version, listenerDelayMs: 500, upcoming: [],
      nowPlaying: { startedAtServerMs: started, delayMs: 500, item: { itemId: id, source: "UPLOAD", sourceRef: id,
        title: id, durationMs: 3000, perform: id === "second", hasCover: false, thumbnailUrl: null, addedBy: { userId: "me", name: "me" } } } });
    session.setChannel("studio:test"); session.receive(state("first", start, 1n));
    document.body.addEventListener("click", () => {
      // Explicitly unlock both normal output and the lead/fetch loop using the same user gesture.
      audio.keepAlive(true); audio.play(); void shared.resume();
    }, { once: true });
    const gaps: number[] = [];
    let observing = false;
    // F27/F8: record state transitions synchronously in the page; only gap observation needs the 10ms sampler.
    let secondPlayingAt: number | null = null, loopAtSecondPlaying: boolean | null = null, audibleAt: number | null = null,
      expectedAudibleStart: number | null = null, hidden = false, triggerError: string | null = null;
    const offPlaying = session.store.subscribe((state: { player: string }, previous: { player: string }) => {
      if (secondPlayingAt === null && session.debugView().itemId() === "second" && state.player === "playing" && previous.player !== "playing") {
        secondPlayingAt = Date.now();
        loopAtSecondPlaying = elements.some(el => el.src.startsWith("blob:") && !el.paused && !el.ended);
      }
    });
    const offAudible = preciseAudio.onAudibilityChange((audible: boolean) => {
      if (audibleAt === null && observing && audible) {
        audibleAt = ctx.currentTime;
        expectedAudibleStart = preciseAudio.anchor()?.ctxTimeAt(0) ?? null;
      }
    });
    const observer = setInterval(() => {
      if (observing && elements.every(el => el.paused || el.ended) && !preciseAudio.isAudible()) gaps.push(Date.now());
    }, 10);
    Object.assign(window, { transitionProbe: () => ({ id: session.debugView().itemId(), status: session.store.getState().player,
      aligned: preciseAudio.alignmentAvailable(), audible: preciseAudio.isAudible(), hidden, triggerError, secondPlayingAt, loopAtSecondPlaying, audibleAt, expectedAudibleStart, leadStarts, gaps: gaps.length, time: Date.now(), expectedStart: start + 5000, playing: elements.filter(el => !el.paused && !el.ended).length,
      endedItems: elements.filter(el => el.src.includes("transition.mp3") && el.ended).length,
      loopPlaying: elements.some(el => el.src.startsWith("blob:") && !el.paused && !el.ended),
      items: elements.filter(el => el.src.includes("transition.mp3")).length }),
      hideAndQueue: async () => {
        await new Promise(resolve => setTimeout(resolve, Math.max(0, start + 3000 - Date.now())));
        observing = true;
        Object.defineProperty(document, "visibilityState", { configurable: true, value: "hidden" });
        document.dispatchEvent(new Event("visibilitychange"));
        // Arrives at the server end; preserve D's outgoing tail, then start the future next item at zero.
        session.receive(state("second", start + 4500, 2n));
      }, disposeTransition: () => { clearInterval(observer); offPlaying(); offAudible(); session.dispose(); ctx.createBufferSource = createBufferSource; } });
    // The scenario clock runs in the page: once the first item plays (the precondition the Node side used to poll for
    // before calling hideAndQueue), hide at the server boundary. A Node-driven call arrived late whenever poll round
    // trips under CPU pressure outlasted the boundary, shifting the whole scenario (F27).
    document.body.addEventListener("click", () => void (async () => {
      while (session.store.getState().player !== "playing") await new Promise(resolve => setTimeout(resolve, 10));
      await (window as unknown as { hideAndQueue(): Promise<void> }).hideAndQueue();
      hidden = true;
      // A rejected trigger would otherwise vanish and fail only as `hidden` false at the poll timeout (review-A4 M3).
    })().catch((error: unknown) => { triggerError = String(error); }), { once: true });
  });
  await page.locator("body").click({ position: { x: 4, y: 4 } });
  const probe = () => page.evaluate(() => (window as unknown as { transitionProbe(): { id: string; status: string; hidden: boolean; triggerError: string | null; secondPlayingAt: number | null; loopAtSecondPlaying: boolean | null; audibleAt: number | null; expectedAudibleStart: number | null; leadStarts: { actualStart: number; expectedStart: number | null; offset: number }[]; gaps: number; time: number; expectedStart: number; playing: number; items: number; endedItems: number; loopPlaying: boolean; audible: boolean; aligned: boolean } }).transitionProbe());
  await expect.poll(async () => (await probe()).status).toBe("playing");
  // At the server boundary the listener is still playing its last 500ms.
  // A rejected in-page trigger fails at once (a throw inside the poll callback is not retried).
  await expect.poll(async () => { const p = await probe(); expect(p.triggerError, "in-page trigger").toBeNull(); return p.hidden; }, { message: "hidden at the server boundary" }).toBe(true);
  await expect.poll(async () => (await probe()).id).toBe("second");
  await expect.poll(async () => (await probe()).status).toBe("playing");
  const result = await probe();
  expect(result.secondPlayingAt).not.toBeNull();
  expect(result.secondPlayingAt!).toBeLessThan(result.expectedStart);
  // Read at that same instant: once the precise lead takes over at expectedStart the loop rightly stops.
  expect(result.loopAtSecondPlaying).toBe(true);
  expect(result.gaps).toBe(0);
  // A bad start(0) could finish all PCM before isAudible ever becomes true. Inspect native starts while waiting,
  // so that failure is reported as an early schedule rather than merely an audibility timeout.
  await expect.poll(async () => {
    const p = await probe();
    for (const source of p.leadStarts) {
      expect(source.expectedStart).not.toBeNull();
      expect(source.actualStart, `precise source start (offset ${source.offset})`).toBeGreaterThanOrEqual(source.expectedStart!);
    }
    return p.audible;
  }).toBe(true);
  const audible = await probe();
  expect(audible.audibleAt).not.toBeNull();
  expect(audible.expectedAudibleStart).not.toBeNull();
  expect(audible.audibleAt!).toBeGreaterThanOrEqual(audible.expectedAudibleStart!);
  expect(audible.leadStarts.length).toBeGreaterThan(0);
  expect(audible.aligned).toBe(true);
  expect(audible.loopPlaying).toBe(false);
  expect(audible.gaps).toBe(0);
  await page.evaluate(() => (window as unknown as { disposeTransition(): void }).disposeTransition());
});
