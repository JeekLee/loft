// @vitest-environment jsdom
import { afterEach, expect, it, vi } from "vitest";
import { createPlaybackSession, type PlaybackMedia, type PlaybackState, type PlayerEvent } from "@/entities/playback";
import type { SharedAudio } from "@/shared/lib/audio";
import { createAudioElementPlayer } from "./audio-element-player";

class Element {
  src = ""; currentTime = 0; paused = true; muted = false; volume = 1;
  setAttribute() {}
  addEventListener() {}
  play = vi.fn(async () => { this.paused = false; });
  pause = vi.fn(() => { this.paused = true; });
  removeAttribute() { this.src = ""; }
  load() {}
}
afterEach(() => { vi.useRealTimers(); vi.restoreAllMocks(); vi.unstubAllGlobals(); });
it.each(["UPLOAD", "SOUNDCLOUD"] as const)("prepares the next native slot and covers UPLOAD → %s → UPLOAD", async (nextSource) => {
  vi.useFakeTimers(); vi.setSystemTime(100000);
  vi.stubGlobal("URL", class extends URL { static override createObjectURL = vi.fn(() => "blob:silent"); static override revokeObjectURL = vi.fn(); });
  const elements: Element[] = [];
  const audio = createAudioElementPlayer({ audio: {} as SharedAudio, createElement: () => {
    const el = new Element(); elements.push(el); return el as unknown as HTMLAudioElement;
  } });
  let event: (e: PlayerEvent) => void = () => {};
  const sc = { load: vi.fn(), play: vi.fn(), stop: vi.fn(), seek() {}, setVolume() {}, mount() {}, dispose() {}, positionMs: () => null,
    onEvent(cb: typeof event) { event = cb; return () => {}; } };
  const media = (id: string): PlaybackMedia => ({ audioUrl: `${id}.mp3`, coverUrl: null, lyrics: null, lyricsKind: "NONE",
    encoderDelaySamples: null, encoderPaddingSamples: null, expiresAt: Date.now() + 600000 });
  let resolveMedia: ((m: PlaybackMedia) => void) | null = null;
  const fetchMedia = vi.fn(async (id: string) => id === "third" ? new Promise<PlaybackMedia>(resolve => { resolveMedia = resolve; }) : media(id));
  const session = createPlaybackSession({ audio, soundcloud: sc, now: () => Date.now(), clockOffset: () => 0,
    fetchMedia, requestPlayback() {}, storage: null, unlock: { clear() {}, report() {} } });
  const state = (id: string, source: "UPLOAD" | "SOUNDCLOUD", started: number, version: bigint): PlaybackState => ({
    channelId: "studio:test", version, listenerDelayMs: 500, upcoming: [], nowPlaying: { startedAtServerMs: started, delayMs: 500,
      item: { itemId: id, source, sourceRef: id, title: id, durationMs: 1000, perform: false, hasCover: false,
        thumbnailUrl: null, lyrics: "NONE", addedBy: { userId: "me", name: "me" } } },
  });
  session.setChannel("studio:test"); session.receive(state("first", "UPLOAD", 99500, 1n));
  await vi.advanceTimersByTimeAsync(0);
  const loop = elements.find(el => el.src.startsWith("blob:"))!;
  const outgoing = elements.find(el => el.src === "first.mp3")!;
  expect(loop.paused).toBe(true);
  await vi.advanceTimersByTimeAsync(500); outgoing.currentTime = .5;
  session.receive(state("second", nextSource, 101500, 2n));
  await vi.advanceTimersByTimeAsync(0);
  if (nextSource === "UPLOAD") expect(elements.find(el => el.src === "second.mp3")!.paused).toBe(true);
  expect(outgoing.pause).not.toHaveBeenCalled();
  await vi.advanceTimersByTimeAsync(500);
  if (nextSource === "UPLOAD") expect(outgoing.pause).not.toHaveBeenCalled();
  else expect(outgoing.paused).toBe(true);
  expect(loop.paused).toBe(false);
  expect(session.store.getState().player).toBe("waiting");
  await vi.advanceTimersByTimeAsync(1000);
  if (nextSource === "SOUNDCLOUD") event("playing");
  expect(loop.paused).toBe(true);
  // Explicit cross-source change with a delayed URL: native loop must cover the fetch.
  session.receive(state("third", "UPLOAD", Date.now() - 500, 3n));
  expect(loop.paused).toBe(nextSource === "SOUNDCLOUD");
  (resolveMedia as unknown as (m: PlaybackMedia) => void)(media("third"));
  await vi.advanceTimersByTimeAsync(0);
  expect(loop.paused).toBe(true);
  expect(session.debugView().itemId()).toBe("third");
  session.receive({ ...state("third", "UPLOAD", Date.now(), 4n), nowPlaying: null });
  expect(loop.paused).toBe(true);
  session.dispose(); expect(elements.every(el => el.paused)).toBe(true);
});

it("one media session transfers mp3 → delayed SC PLAY → mp3 without recovering our pauses", async () => {
  vi.useFakeTimers(); vi.setSystemTime(100000);
  vi.stubGlobal("URL", class extends URL { static override createObjectURL = vi.fn(() => "blob:silent"); static override revokeObjectURL = vi.fn(); });
  let owner: { pause(): void } | null = null;
  const take = (source: { pause(): void }) => { if (owner !== source) owner?.pause(); owner = source; };
  class SingleSessionElement extends EventTarget {
    src = ""; currentTime = 0; paused = true; ended = false; muted = false; volume = 1;
    setAttribute() {} removeAttribute() { this.src = ""; } load() {}
    play = vi.fn(async () => { take(this); this.paused = false; });
    pause = vi.fn(() => { this.paused = true; this.dispatchEvent(new Event("pause")); });
  }
  const elements: SingleSessionElement[] = [];
  const audio = createAudioElementPlayer({ audio: {} as SharedAudio, createElement: () => {
    const el = new SingleSessionElement(); elements.push(el); return el as unknown as HTMLAudioElement;
  } });
  const callbacks = new Map<string, () => void>();
  const widget = { bind: (event: string, cb: () => void) => callbacks.set(event, cb), unbind: (event: string) => callbacks.delete(event),
    load() {}, seekTo() {}, setVolume() {}, getPosition(cb: (ms: number) => void) { cb(0); },
    getCurrentSound: (cb: (sound: { duration: number; full_duration: number }) => void) => cb({ duration: 3000, full_duration: 3000 }),
    play: vi.fn(() => { take(widget); callbacks.get("PLAY")?.(); }), pause: vi.fn(() => callbacks.get("PAUSE")?.()) };
  const { createSoundCloudPlayer } = await import("./soundcloud-player");
  const Widget = Object.assign(() => widget, { Events: Object.fromEntries(["READY", "PLAY", "PAUSE", "SEEK", "FINISH", "ERROR", "PLAY_PROGRESS"].map(e => [e, e])) });
  const sc = createSoundCloudPlayer({ loadApi: async () => ({ Widget }) as unknown as import("./soundcloud-api").SCNamespace });
  sc.mount(document.createElement("div"));
  const fetchMedia = vi.fn(async () => ({ audioUrl: "song.mp3", expiresAt: Date.now() + 600000 } as PlaybackMedia));
  const session = createPlaybackSession({ audio, soundcloud: sc, now: () => Date.now(), clockOffset: () => 0, fetchMedia,
    requestPlayback() {}, storage: null, unlock: { clear() {}, report() {} } });
  const state = (source: "UPLOAD" | "SOUNDCLOUD", version: bigint): PlaybackState => ({ channelId: "studio:test", version, listenerDelayMs: 0, upcoming: [],
    nowPlaying: { startedAtServerMs: Date.now(), delayMs: 0, item: { itemId: String(version), source, sourceRef: "123", title: "song",
      durationMs: 3000, perform: false, hasCover: false, thumbnailUrl: null, lyrics: "NONE", addedBy: { userId: "me", name: "me" } } } });
  session.setChannel("studio:test"); session.receive(state("UPLOAD", 1n)); await vi.advanceTimersByTimeAsync(0);
  expect(session.store.getState().player).toBe("playing");
  const visibility = vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
  session.receive(state("SOUNDCLOUD", 2n)); await vi.advanceTimersByTimeAsync(0);
  // READY arrives after 10 hidden ticks; even completion timers cannot steal the widget's session.
  for (let i = 0; i < 10; i++) await vi.advanceTimersByTimeAsync(1000);
  expect(elements.find(el => el.src.startsWith("blob:"))!.paused).toBe(false);
  callbacks.get("READY")?.();
  expect(widget.play).toHaveBeenCalledTimes(1);
  expect(session.store.getState().player).toBe("playing");
  expect(elements.every(el => el.paused)).toBe(true);
  for (let i = 0; i < 5; i++) await vi.advanceTimersByTimeAsync(1000);
  expect(widget.play).toHaveBeenCalledTimes(1);
  let finish: (media: PlaybackMedia) => void = () => {};
  fetchMedia.mockImplementationOnce(() => new Promise<PlaybackMedia>(resolve => { finish = resolve; }));
  const pauses = widget.pause.mock.calls.length;
  const loop = elements.find(el => el.src.startsWith("blob:"))!;
  const loopPlays = loop.play.mock.calls.length;
  session.receive(state("UPLOAD", 3n)); await vi.advanceTimersByTimeAsync(0);
  expect(widget.pause).toHaveBeenCalledTimes(pauses);
  expect(loop.play).toHaveBeenCalledTimes(loopPlays);
  visibility.mockReturnValue("visible");
  for (let tick = 0; tick < 4; tick++) await vi.advanceTimersByTimeAsync(1000);
  expect(widget.play).toHaveBeenCalledTimes(1); // outgoing SC must not drift-correct/reclaim output
  callbacks.get("FINISH")?.();
  expect(loop.paused).toBe(false); // old SC finished while bytes are still pending
  expect(widget.play).toHaveBeenCalledTimes(1);
  finish({ audioUrl: "next.mp3", expiresAt: Date.now() + 600000 } as PlaybackMedia);
  await vi.advanceTimersByTimeAsync(0);
  expect(session.store.getState().player).toBe("playing");
  expect(fetchMedia).toHaveBeenCalledTimes(2);
  expect(widget.play).toHaveBeenCalledTimes(1);
  expect(widget.pause).toHaveBeenCalled();
  expect(elements.filter(el => !el.paused)).toHaveLength(1);
  visibility.mockRestore(); session.dispose();
});
