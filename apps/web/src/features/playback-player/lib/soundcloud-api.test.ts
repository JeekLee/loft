// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from "vitest";
let dispose: (() => void) | undefined;
afterEach(() => { dispose?.(); dispose = undefined; delete (window as unknown as { SC?: unknown }).SC; document.head.innerHTML = ""; vi.unstubAllGlobals(); vi.useRealTimers(); vi.resetModules(); });
describe("SoundCloud script loader", () => {
  it("shares one async script and promise", async () => {
    vi.resetModules();
    const { loadSoundCloudApi } = await import("./soundcloud-api");
    const first = loadSoundCloudApi();
    expect(loadSoundCloudApi()).toBe(first);
    const script = document.querySelector("script")!;
    expect(script.async).toBe(true);
    expect(document.querySelectorAll("script")).toHaveLength(1);
    const api = { Widget: {} };
    Object.assign(window, { SC: api });
    script.dispatchEvent(new Event("load"));
    expect(await first).toBe(api);
    expect(loadSoundCloudApi()).toBe(first);
    expect(document.querySelectorAll("script")).toHaveLength(1);
    delete (window as unknown as { SC?: unknown }).SC;
  });
  it.each(["error", "timeout", "missing-SC"])("evicts %s failures and rechecks an available API", async cause => {
    vi.useFakeTimers(); vi.resetModules();
    const { loadSoundCloudApi } = await import("./soundcloud-api");
    const first = loadSoundCloudApi();
    const failure = expect(first).rejects.toThrow("SoundCloud API unavailable");
    const script = document.querySelector("script")!;
    if (cause === "timeout") await vi.advanceTimersByTimeAsync(20000);
    else script.dispatchEvent(new Event(cause === "error" ? "error" : "load"));
    await failure;
    expect(script.isConnected).toBe(false);
    const api = { Widget: {} }; Object.assign(window, { SC: api });
    const retry = loadSoundCloudApi();
    expect(retry).not.toBe(first); expect(await retry).toBe(api);
    expect(document.querySelectorAll("script")).toHaveLength(0);
    expect(loadSoundCloudApi()).toBe(retry);
  });
});

it.each(["error", "timeout", "missing-SC"])("real loader/session recovers %s on the same iframe at the current position", async cause => {
  vi.useFakeTimers(); vi.resetModules();
  const { loadSoundCloudApi } = await import("./soundcloud-api");
  const { createSoundCloudPlayer } = await import("./soundcloud-player");
  const { createPlaybackSession } = await import("@/entities/playback");
  const callbacks = new Map<string, () => void>();
  let position = 0, at = Date.now();
  const widget = {
    bind: vi.fn((event: string, callback: () => void) => callbacks.set(event, callback)), unbind: vi.fn(), load: vi.fn(),
    play: vi.fn(() => { at = Date.now(); callbacks.get("PLAY")?.(); }), pause: vi.fn(),
    seekTo: vi.fn((ms: number) => { position = ms; at = Date.now(); }), setVolume: vi.fn(),
    getPosition: (callback: (ms: number) => void) => callback(position + Date.now() - at),
    getDuration: (callback: (ms: number) => void) => callback(180000),
    getCurrentSound: (callback: (sound: { duration: number; full_duration: number }) => void) => callback({ duration: 180000, full_duration: 180000 }),
  };
  const Widget = Object.assign(vi.fn(() => widget), { Events: Object.fromEntries(["READY", "PLAY", "PAUSE", "SEEK", "FINISH", "ERROR", "PLAY_PROGRESS"].map(e => [e, e])) });
  const soundcloud = createSoundCloudPlayer(); // The production loader is deliberately not injected.
  const session = createPlaybackSession({ now: () => Date.now(), clockOffset: () => 0, soundcloud,
    audio: { load() {}, play() {}, seek() {}, stop() {}, setVolume() {}, positionMs: () => null, analyser: () => null, onEvent: () => () => {}, dispose() {} },
    fetchMedia: async () => { throw new Error("unused"); }, requestPlayback() {}, unlock: { report() {}, clear() {} }, storage: null });
  dispose = () => session.dispose();
  const container = document.createElement("div"); session.mountSoundCloud(container);
  const started = Date.now() - 10000;
  session.setChannel("hall"); session.receive({ channelId: "hall", version: 1n, listenerDelayMs: 0, upcoming: [], nowPlaying: {
    startedAtServerMs: started, delayMs: 0, item: { itemId: "sc", source: "SOUNDCLOUD", sourceRef: "123", title: "Recover",
      durationMs: 180000, thumbnailUrl: null, addedBy: { userId: "u", name: "u" }, perform: false, hasCover: false },
  } });
  const frame = container.querySelector("iframe")!;
  const script = document.querySelector("script")!;
  const first = loadSoundCloudApi();
  expect(loadSoundCloudApi()).toBe(first);
  const failed = expect(first).rejects.toThrow("SoundCloud API unavailable");
  if (cause === "timeout") await vi.advanceTimersByTimeAsync(20000);
  else script.dispatchEvent(new Event(cause === "error" ? "error" : "load"));
  await failed; await vi.advanceTimersByTimeAsync(0);
  expect(session.store.getState().player).toBe("unplayable");
  expect(script.isConnected).toBe(false);
  await vi.advanceTimersByTimeAsync(4000);
  expect(document.querySelectorAll("script")).toHaveLength(0); // No loader-internal retry loop.
  session.recover("focus");
  const retryScript = document.querySelector("script")!;
  expect(retryScript).not.toBeNull(); expect(retryScript).not.toBe(script);
  const retry = loadSoundCloudApi(); expect(retry).not.toBe(first); expect(loadSoundCloudApi()).toBe(retry);
  expect(document.querySelectorAll("script")).toHaveLength(1);
  Object.assign(window, { SC: { Widget } }); retryScript.dispatchEvent(new Event("load"));
  await retry; await vi.advanceTimersByTimeAsync(0);
  callbacks.get("READY")!();
  expect(session.store.getState().player).toBe("playing");
  expect(widget.seekTo).toHaveBeenLastCalledWith(Date.now() - started);
  expect(container.querySelector("iframe")).toBe(frame); expect(container.querySelectorAll("iframe")).toHaveLength(1);
  await vi.advanceTimersByTimeAsync(4000);
  expect(session.debugView().positionMs()).toBe(Date.now() - started);
  expect(loadSoundCloudApi()).toBe(retry); expect(document.querySelectorAll("script")).toHaveLength(1);
  expect(Widget).toHaveBeenCalledTimes(1);
});

it("keeps api.js pending at 19.9 s and rejects at 20 s", async () => {
  vi.useFakeTimers();
  const { loadSoundCloudApi } = await import("./soundcloud-api");
  const pending = loadSoundCloudApi();
  const rejected = expect(pending).rejects.toThrow("SoundCloud API unavailable");
  const settled = vi.fn(); void pending.then(settled, settled);
  await vi.advanceTimersByTimeAsync(19900);
  expect(settled).not.toHaveBeenCalled();
  expect(document.querySelector("script")).not.toBeNull();
  await vi.advanceTimersByTimeAsync(100);
  await rejected;
  expect(document.querySelector("script")).toBeNull();
});
