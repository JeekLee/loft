// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from "vitest";
import { createPlaybackSession, type PlayerEvent } from "@/entities/playback";
import { createSoundCloudPlayer } from "./soundcloud-player";
import type { SCNamespace, SCSound } from "./soundcloud-api";

function fake() {
  const callbacks = new Map<string, (data?: { currentPosition: number }) => void>();
  const sound: SCSound = { duration: 120000, full_duration: 120000 };
  const widget = { bind: vi.fn((event: string, cb: (data?: { currentPosition: number }) => void) => callbacks.set(event, cb)), unbind: vi.fn(),
    load: vi.fn<(url: string, options: Record<string, unknown>) => void>(), play: vi.fn(() => callbacks.get("PLAY")?.()), pause: vi.fn(() => callbacks.get("PAUSE")?.()),
    seekTo: vi.fn((ms: number) => callbacks.get("SEEK")?.({ currentPosition: ms })), setVolume: vi.fn(),
    getCurrentSound: vi.fn((cb: (s: SCSound) => void) => cb(sound)), getDuration: vi.fn((cb: (n: number) => void) => cb(120000)),
    getPosition: vi.fn((cb: (n: number) => void) => cb(0)) };
  const Widget = Object.assign(vi.fn(() => widget), { Events: Object.fromEntries(["READY", "PLAY", "PAUSE", "SEEK", "FINISH", "ERROR", "PLAY_PROGRESS"].map((x) => [x, x])) });
  return { widget, sound, emit: (event: string, currentPosition?: number) => callbacks.get(event)?.(currentPosition === undefined ? undefined : { currentPosition }), api: { Widget } as unknown as SCNamespace };
}
async function setup() {
  vi.useFakeTimers();
  const f = fake();
  const player = createSoundCloudPlayer({ loadApi: async () => f.api, now: () => Date.now() });
  const events: PlayerEvent[] = [];
  player.onEvent((e) => events.push(e));
  player.mount(document.createElement("div"));
  player.load("123", 12000);
  player.play();
  await vi.advanceTimersByTimeAsync(0);
  f.emit("READY");
  return { ...f, player, events };
}
afterEach(() => { vi.useRealTimers(); vi.restoreAllMocks(); });
describe("SoundCloud listener player", () => {
  it("surfaces a failed API load as transient", async () => {
    const player = createSoundCloudPlayer({ loadApi: async () => { throw new Error("offline"); } });
    const event = vi.fn(); player.onEvent(event);
    player.mount(document.createElement("div")); player.load("123", 0); player.play();
    await Promise.resolve(); await Promise.resolve();
    expect(event).toHaveBeenCalledWith("transient");
    player.dispose();
  });
  it("ignores stale async position callbacks after disposal", async () => {
    const f = await setup();
    let reply: ((ms: number) => void) | null = null;
    f.widget.getPosition.mockImplementation(cb => { reply = cb; });
    await vi.advanceTimersByTimeAsync(3000);
    f.widget.seekTo.mockClear(); f.player.dispose();
    (reply as unknown as (ms: number) => void)(0);
    expect(f.widget.seekTo).not.toHaveBeenCalled();
  });
  it("can dispose after React already detached the frame", async () => {
    const f = await setup();
    f.widget.unbind.mockImplementation(() => { throw new Error("detached postMessage"); });
    f.widget.pause.mockImplementation(() => { throw new Error("detached postMessage"); });
    expect(() => f.player.dispose()).not.toThrow();
  });
  it("ignores PAUSE echoed by its own seek without a session feedback loop", async () => {
    const f = await setup();
    f.widget.seekTo.mockClear();
    f.widget.seekTo.mockImplementation((ms) => { f.emit("SEEK", ms); f.emit("PAUSE"); });
    f.player.onEvent(event => { if (event === "interrupted") { f.player.seek(15000); f.player.play(); } });
    expect(() => f.player.seek(13000)).not.toThrow();
    expect(f.widget.seekTo).toHaveBeenCalledTimes(1);
    f.player.dispose();
  });
  it.each([false, true])("reverts an external pause after one second, hidden=%s", async (hidden) => {
    const f = await setup();
    if (hidden) vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
    f.player.onEvent(event => { if (event === "interrupted") { f.player.seek(13000); f.player.play(); } });
    await vi.advanceTimersByTimeAsync(1000);
    f.emit("PAUSE");
    expect(f.widget.seekTo).toHaveBeenCalledTimes(2);
    expect(f.widget.play).toHaveBeenCalledTimes(2);
    if (hidden) {
      await vi.advanceTimersByTimeAsync(10000);
      expect(f.widget.seekTo).toHaveBeenCalledTimes(2);
    }
    f.player.dispose();
  });
  it("reverts an external seek one second after a drift correction", async () => {
    const f = await setup();
    await vi.advanceTimersByTimeAsync(3000);
    f.player.onEvent(event => { if (event === "interrupted") { f.player.seek(16000); f.player.play(); } });
    await vi.advanceTimersByTimeAsync(1000);
    f.emit("SEEK", 80000);
    expect(f.widget.seekTo).toHaveBeenCalledTimes(3);
    expect(f.widget.play).toHaveBeenCalledTimes(3);
    f.player.dispose();
  });
  it("consumes delayed matching seek/progress echoes without recursive calls", async () => {
    const f = await setup();
    f.widget.seekTo.mockImplementation(ms => { setTimeout(() => { f.emit("SEEK", ms); f.emit("PLAY_PROGRESS", ms); }, 100); });
    f.widget.play.mockImplementation(() => { setTimeout(() => f.emit("PLAY"), 100); });
    f.player.onEvent(event => { if (event === "interrupted") { f.player.seek(13000); f.player.play(); } });
    f.player.seek(13000); f.player.play();
    await vi.advanceTimersByTimeAsync(200);
    expect(f.widget.seekTo).toHaveBeenCalledTimes(2);
    expect(f.widget.play).toHaveBeenCalledTimes(2);
    expect(f.events).not.toContain("interrupted");
    // A consumed expectation cannot swallow a second seek, even at the same position.
    f.emit("SEEK", 13000);
    expect(f.widget.seekTo).toHaveBeenCalledTimes(3);
    f.player.dispose();
  });
  it("reverts a pause immediately after our play is acknowledged", async () => {
    const f = await setup();
    f.emit("PAUSE");
    expect(f.events).toContain("interrupted");
    f.player.dispose();
  });
  it.each(["progress-first", "seek-first"])("settles both own acknowledgements with the real session: %s", async (order) => {
    vi.useFakeTimers();
    const f = fake();
    const player = createSoundCloudPlayer({ loadApi: async () => f.api, now: () => Date.now() });
    const events: PlayerEvent[] = [];
    player.onEvent(e => events.push(e));
    f.widget.play.mockImplementation(() => { setTimeout(() => f.emit("PLAY"), 10); });
    let actual = 20000, measuredAt = Date.now();
    f.widget.getPosition.mockImplementation(cb => { setTimeout(() => cb(actual + Date.now() - measuredAt), 5); });
    f.widget.seekTo.mockImplementation(ms => {
      actual = ms; measuredAt = Date.now();
      setTimeout(() => {
        const replies = order === "progress-first" ? ["PLAY_PROGRESS", "SEEK"] : ["SEEK", "PLAY_PROGRESS"];
        for (const event of replies) f.emit(event, ms);
        f.emit("PAUSE"); f.emit("PLAY");
      }, 10);
    });
    const audio = { load() {}, play() {}, seek() {}, positionMs: () => null, setVolume() {}, stop() {},
      onEvent: () => () => {}, dispose() {}, analyser: () => null };
    const requestPlayback = vi.fn();
    const session = createPlaybackSession({ now: () => Date.now(), clockOffset: () => 0, requestPlayback,
      fetchMedia: vi.fn(), soundcloud: player, audio, unlock: { report() {}, clear() {} }, storage: null });
    session.mountSoundCloud(document.createElement("div"));
    session.setChannel("hall");
    session.receive({ channelId: "hall", version: 1n, upcoming: [], listenerDelayMs: 0, nowPlaying: {
      item: { itemId: "sc", source: "SOUNDCLOUD", sourceRef: "381831614", title: "test", durationMs: 120000,
        thumbnailUrl: null, addedBy: { userId: "me", name: "me" }, perform: false, hasCover: false },
      startedAtServerMs: Date.now() - 20000, delayMs: 0,
    } });
    try {
      await vi.advanceTimersByTimeAsync(0); f.emit("READY");
      await vi.advanceTimersByTimeAsync(10000);
      expect(f.widget.seekTo).toHaveBeenCalledTimes(1);
      expect(f.widget.play).toHaveBeenCalledTimes(1);
      expect(events).not.toContain("interrupted");
      expect(session.store.getState().player).toBe("playing");
      // Unrelated actions still recover immediately, including inside the echo expiry.
      f.emit("PAUSE");
      expect(f.widget.seekTo).toHaveBeenCalledTimes(2);
      await vi.advanceTimersByTimeAsync(20);
      f.emit("SEEK", 80000);
      expect(f.widget.seekTo).toHaveBeenCalledTimes(3);
      await vi.advanceTimersByTimeAsync(20);
      const visibility = vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
      session.visibilityChanged(false);
      await vi.advanceTimersByTimeAsync(10000);
      expect(f.widget.seekTo).toHaveBeenCalledTimes(3);
      f.emit("PAUSE");
      expect(f.widget.seekTo).toHaveBeenCalledTimes(4);
      await vi.advanceTimersByTimeAsync(20);
      actual -= 4000;
      visibility.mockReturnValue("visible"); session.visibilityChanged(true);
      expect(f.widget.play).toHaveBeenCalledTimes(4);
      await vi.advanceTimersByTimeAsync(5);
      expect(f.widget.seekTo).toHaveBeenCalledTimes(5);
      await vi.advanceTimersByTimeAsync(2000);
      expect(f.widget.seekTo).toHaveBeenCalledTimes(5);
      expect(f.widget.play).toHaveBeenCalledTimes(5);
      expect(events.filter(e => e === "interrupted")).toHaveLength(3);
      expect(requestPlayback).toHaveBeenCalledTimes(2);
      session.visibilityChanged(true);
      await vi.advanceTimersByTimeAsync(20);
      expect(f.widget.seekTo).toHaveBeenCalledTimes(5);
      expect(f.widget.play).toHaveBeenCalledTimes(5);
    } finally { session.dispose(); }
  });
  it("does not consume a seek echo at a different position", async () => {
    const f = await setup();
    f.widget.seekTo.mockImplementation(() => {});
    f.player.seek(13000);
    f.emit("SEEK", 80000);
    expect(f.events).toContain("interrupted");
    f.player.dispose();
  });
  it("expires unacknowledged seek expectations quickly", async () => {
    const f = await setup();
    f.widget.seekTo.mockImplementation(() => {});
    f.player.seek(13000);
    await vi.advanceTimersByTimeAsync(501);
    f.emit("SEEK", 13000);
    expect(f.events).toContain("interrupted");
    f.player.dispose();
  });
  it("seeks then plays the timeline and scales volume", async () => {
    const f = await setup();
    expect(f.widget.seekTo).toHaveBeenCalledWith(12000);
    expect(f.events).toContain("playing");
    f.player.setVolume(0.3); expect(f.widget.setVolume).toHaveBeenLastCalledWith(30);
    f.player.dispose();
  });
  it.each(["PAUSE", "SEEK", "FINISH"])("locks external %s without looping on echoed commands", async (event) => {
    const f = await setup();
    const at = Date.now();
    f.widget.getPosition.mockImplementation((cb) => cb(12000 + Date.now() - at));
    await vi.advanceTimersByTimeAsync(4000);
    f.widget.seekTo.mockClear();
    f.emit(event);
    expect(f.events).toContain("interrupted");
    f.player.seek(16000); f.player.play();
    expect(f.widget.seekTo).toHaveBeenCalledTimes(1);
    f.player.stop();
    expect(f.events.filter((e) => e === "interrupted")).toHaveLength(1);
    f.player.dispose();
  });
  it("stays silent after errors until another load", async () => {
    const f = await setup(); f.emit("ERROR");
    expect(f.events).toContain("unplayable");
    f.widget.play.mockClear(); f.player.play(); f.emit("PAUSE");
    expect(f.widget.play).not.toHaveBeenCalled(); expect(f.widget.pause).toHaveBeenCalled();
    f.player.dispose();
  });
  it.each([25, 1000])("allows full-track encoding differences of %s ms (R22)", async (difference) => {
    const f = await setup();
    f.sound.full_duration = 120000 + difference;
    f.emit("READY");
    expect(f.events).not.toContain("snippet");
    f.player.dispose();
  });
  it.each(["policy", "length"])("silences snippets detected by %s", async (kind) => {
    const f = await setup();
    if (kind === "policy") f.sound.policy = "SNIP"; else f.sound.full_duration = 240000;
    f.emit("READY");
    expect(f.events).toContain("snippet");
    f.widget.play.mockClear(); f.player.play(); expect(f.widget.play).not.toHaveBeenCalled();
    f.player.dispose();
  });
  it("re-measures immediately on return even during the quiet period", async () => {
    const f = await setup();
    f.widget.getPosition.mockClear(); f.widget.seekTo.mockClear();
    f.player.resync?.(13000);
    expect(f.widget.getPosition).toHaveBeenCalledTimes(1);
    expect(f.widget.seekTo).toHaveBeenCalledWith(13000);
    f.player.dispose();
  });
  it("checks each second, waits three seconds after seeking, and stops seeking hidden tabs", async () => {
    const f = await setup();
    f.widget.seekTo.mockClear();
    await vi.advanceTimersByTimeAsync(2000); expect(f.widget.seekTo).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(1000); expect(f.widget.seekTo).toHaveBeenCalledTimes(1);
    vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
    await vi.advanceTimersByTimeAsync(10000); expect(f.widget.seekTo).toHaveBeenCalledTimes(1);
    f.player.dispose();
  });
});

it("reuses the iframe across loads and rejects stale load callbacks", async () => {
  const f = await setup();
  expect(f.api.Widget).toHaveBeenCalledTimes(1);
  f.player.load("456", 0); f.player.play();
  expect(f.widget.load).toHaveBeenCalledWith("https://api.soundcloud.com/tracks/456", expect.objectContaining({ auto_play: false, callback: expect.any(Function) }));
  const first = f.widget.load.mock.calls[0]![1] as { callback(): void };
  f.player.load("789", 100); f.player.play();
  const second = f.widget.load.mock.calls[1]![1] as { callback(): void };
  f.widget.seekTo.mockClear(); first.callback();
  expect(f.widget.seekTo).not.toHaveBeenCalled();
  second.callback(); expect(f.widget.seekTo).toHaveBeenCalledWith(100);
  expect(f.api.Widget).toHaveBeenCalledTimes(1);
  f.emit("PAUSE"); expect(f.events).toContain("interrupted");
  f.player.dispose();
});

it("reports wanted natural FINISH and ignores it after stop", async () => {
  const f = await setup(); f.emit("FINISH"); expect(f.events).toContain("ended");
  f.player.stop(); const count = f.events.filter(e => e === "ended").length;
  f.emit("FINISH"); expect(f.events.filter(e => e === "ended")).toHaveLength(count); f.player.dispose();
});

it("pauses an early hidden SoundCloud source on visible return and resumes on the refined timeline", async () => {
  const f = await setup();
  const visibility = vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
  let offset = 0;
  const audio = { load() {}, play() {}, seek() {}, positionMs: () => null, setVolume() {}, stop() {},
    onEvent: () => () => {}, dispose() {}, analyser: () => null, keepAlive: vi.fn() };
  const session = createPlaybackSession({ now: () => Date.now(), clockOffset: () => offset, requestPlayback() {},
    fetchMedia: vi.fn(), soundcloud: f.player, audio, storage: null, unlock: { report() {}, clear() {} } });
  session.setChannel("hall");
  session.receive({ channelId: "hall", version: 1n, upcoming: [], listenerDelayMs: 0, nowPlaying: {
    startedAtServerMs: Date.now() + 1500, delayMs: 0,
    item: { itemId: "early", source: "SOUNDCLOUD", sourceRef: "456", title: "test", durationMs: 1000,
      thumbnailUrl: null, addedBy: { userId: "me", name: "me" }, perform: false, hasCover: false },
  } });
  (f.widget.load.mock.calls[0]![1] as { callback(): void }).callback();
  await vi.advanceTimersByTimeAsync(100);
  visibility.mockReturnValue("visible"); session.visibilityChanged(true);
  expect(f.widget.pause).toHaveBeenCalled(); expect(f.widget.seekTo).toHaveBeenLastCalledWith(0);
  expect(session.store.getState().player).toBe("waiting");
  expect(audio.keepAlive).toHaveBeenLastCalledWith(true);
  const plays = f.widget.play.mock.calls.length;
  offset = -200; session.clockOffsetChanged();
  await vi.advanceTimersByTimeAsync(1599); expect(f.widget.play).toHaveBeenCalledTimes(plays);
  await vi.advanceTimersByTimeAsync(1); expect(f.widget.play).toHaveBeenCalledTimes(plays + 1);
  expect(session.store.getState().player).toBe("playing");
  session.dispose(); visibility.mockRestore();
});

it("pauses READY and PLAY budgets while hidden and reports a retryable READY timeout", async () => {
  vi.useFakeTimers();
  const visibility = vi.spyOn(document, "visibilityState", "get").mockReturnValue("visible");
  const f = fake(); const player = createSoundCloudPlayer({ loadApi: async () => f.api });
  const events: PlayerEvent[] = []; player.onEvent(e => events.push(e));
  player.mount(document.createElement("div")); player.load("123", 0); player.play();
  await vi.advanceTimersByTimeAsync(5000);
  visibility.mockReturnValue("hidden"); document.dispatchEvent(new Event("visibilitychange"));
  for (let tick = 0; tick < 60; tick++) await vi.advanceTimersByTimeAsync(1000); expect(events).toEqual([]);
  visibility.mockReturnValue("visible"); document.dispatchEvent(new Event("visibilitychange"));
  await vi.advanceTimersByTimeAsync(9999); expect(events).toEqual([]);
  await vi.advanceTimersByTimeAsync(1); expect(events).toEqual(["transient"]);
  f.emit("READY"); expect(events).toContain("playing");
  player.load("456", 0); player.play();
  f.widget.play.mockImplementation(() => {});
  f.widget.getPosition.mockImplementation(() => {});
  const callback = f.widget.load.mock.calls.at(-1)![1].callback as () => void; callback();
  await vi.advanceTimersByTimeAsync(500);
  visibility.mockReturnValue("hidden"); document.dispatchEvent(new Event("visibilitychange"));
  for (let tick = 0; tick < 60; tick++) await vi.advanceTimersByTimeAsync(1000); expect(events).not.toContain("blocked");
  visibility.mockReturnValue("visible"); document.dispatchEvent(new Event("visibilitychange"));
  await vi.advanceTimersByTimeAsync(999); expect(events).not.toContain("blocked");
  await vi.advanceTimersByTimeAsync(1); expect(events.at(-1)).toBe("blocked"); player.dispose();
});

it("keeps a full-size hidden engine out of pointer, accessibility and tab navigation", async () => {
  const f = fake();
  const player = createSoundCloudPlayer({ loadApi: async () => f.api });
  const container = document.createElement("div"); document.body.append(container);
  player.mount(container); player.load("123", 0); player.play();
  await Promise.resolve(); await Promise.resolve(); f.emit("READY");
  const frame = container.querySelector("iframe")!;
  expect(frame.getAttribute("aria-hidden")).toBe("true");
  expect(frame.tabIndex).toBe(-1);
  expect(frame.style.pointerEvents).toBe("none");
  expect(frame.style.opacity).toBe("0");
  expect(frame.style.display).not.toBe("none");
  expect(frame.style.visibility).not.toBe("hidden");
  expect(frame.width).toBe("320"); expect(frame.height).toBe("166");
  expect(f.widget.play).toHaveBeenCalled();
  player.dispose(); container.remove();
});

it("publishes current-sound metadata only for the current loaded iframe generation", async () => {
  const f = fake(), metadata = vi.fn();
  const player = createSoundCloudPlayer({ loadApi: async () => f.api });
  player.onMetadata?.(metadata); player.mount(document.createElement("div")); player.load("123", 0);
  await Promise.resolve(); await Promise.resolve(); f.emit("READY");
  expect(metadata).toHaveBeenCalledWith(f.sound);
  player.stop(); f.emit("READY"); expect(metadata).toHaveBeenCalledTimes(1); player.dispose();
});

it("waits for api.js before initial navigation so fast READY is observable", async () => {
  vi.useFakeTimers();
  const f = fake();
  let resolve!: (api: SCNamespace) => void;
  const player = createSoundCloudPlayer({ loadApi: () => new Promise(done => { resolve = done; }) });
  const container = document.createElement("div");
  player.mount(container); player.load("123", 0); player.play();
  const frame = container.querySelector("iframe")!;
  expect(frame.hasAttribute("src")).toBe(false);
  await vi.advanceTimersByTimeAsync(3000);
  resolve(f.api); await vi.advanceTimersByTimeAsync(0);
  expect(new URL(frame.src).searchParams.get("url")).toBe("https://api.soundcloud.com/tracks/123");
  f.emit("READY");
  expect(f.widget.play).toHaveBeenCalledOnce();
  player.dispose();
});

it("starts the room player's existing 15 s READY budget after api.js loads", async () => {
  vi.useFakeTimers();
  const f = fake();
  let resolve!: (api: SCNamespace) => void;
  const player = createSoundCloudPlayer({ loadApi: () => new Promise(done => { resolve = done; }) });
  const events = vi.fn(); player.onEvent(events);
  player.mount(document.createElement("div")); player.load("123", 0);
  await vi.advanceTimersByTimeAsync(19000);
  expect(events).not.toHaveBeenCalled();
  resolve(f.api); await vi.advanceTimersByTimeAsync(14900);
  expect(events).not.toHaveBeenCalled();
  await vi.advanceTimersByTimeAsync(100);
  expect(events).toHaveBeenCalledWith("transient");
  player.dispose();
});
