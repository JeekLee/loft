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
  expect(outgoing.pause).not.toHaveBeenCalled();
  expect(loop.paused).toBe(false);
  expect(session.store.getState().player).toBe("waiting");
  await vi.advanceTimersByTimeAsync(1000);
  if (nextSource === "SOUNDCLOUD") event("playing");
  expect(loop.paused).toBe(true);
  // Explicit cross-source change with a delayed URL: native loop must cover the fetch.
  session.receive(state("third", "UPLOAD", Date.now() - 500, 3n));
  expect(loop.paused).toBe(false);
  (resolveMedia as unknown as (m: PlaybackMedia) => void)(media("third"));
  await vi.advanceTimersByTimeAsync(0);
  expect(loop.paused).toBe(true);
  expect(session.debugView().itemId()).toBe("third");
  session.receive({ ...state("third", "UPLOAD", Date.now(), 4n), nowPlaying: null });
  expect(loop.paused).toBe(true);
  session.dispose(); expect(elements.every(el => el.paused)).toBe(true);
});
