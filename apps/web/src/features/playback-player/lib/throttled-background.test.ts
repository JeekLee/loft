// @vitest-environment jsdom
import { afterEach, expect, it, vi } from "vitest";
import { ClientMessageSchema, create, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { createPlaybackSession, type PlaybackMedia, type PlaybackState, type PlayerEvent } from "@/entities/playback";
import { createSocketClient } from "@/shared/api/realtime";
import type { SharedAudio } from "@/shared/lib/audio";
import { createThrottledClock } from "@/shared/lib/testing/throttled-clock";
import { createAudioElementPlayer } from "./audio-element-player";
import { createSoundCloudPlayer } from "./soundcloud-player";
import type { SCNamespace } from "./soundcloud-api";

const clocks: ReturnType<typeof createThrottledClock>[] = [];
const clockAt = (start: number) => { const clock = createThrottledClock(start); clocks.push(clock); return clock; };
afterEach(() => { clocks.reverse().forEach(clock => clock.dispose()); clocks.length = 0; vi.restoreAllMocks(); vi.unstubAllGlobals(); vi.useRealTimers(); });
const state = (id: string, startedAtServerMs: number, durationMs = 1300, version = 1n): PlaybackState => ({
  channelId: "studio:test", version, upcoming: [], listenerDelayMs: 0, nowPlaying: { startedAtServerMs, delayMs: 0,
    item: { itemId: id, source: "UPLOAD", sourceRef: id, title: id, durationMs, perform: false, hasCover: false,
      thumbnailUrl: null, lyrics: "NONE", addedBy: { userId: "me", name: "me" } } },
});
class Element extends EventTarget {
  onended: (() => void) | null = null;
  src = ""; paused = true; ended = false; muted = false; volume = 1;
  position = 0; at = 0; plays: number[] = [];
  get currentTime() { return this.position + (this.paused ? 0 : (Date.now() - this.at) / 1000); }
  set currentTime(value: number) { this.position = value; this.at = Date.now(); }
  setAttribute() {} removeAttribute() { this.src = ""; } load() {}
  play = vi.fn(async () => { this.at = Date.now(); this.paused = false; this.plays.push(Date.now()); });
  pause = vi.fn(() => { this.position = this.currentTime; this.paused = true; this.dispatchEvent(new Event("pause")); });
}
it("throttled hidden early starts, completion, transition and non-aligned visible return follow actual delivery time", async () => {
  const clock = clockAt(137); clock.hidden(true);
  vi.stubGlobal("URL", class extends URL { static override createObjectURL = () => "blob:silent"; static override revokeObjectURL() {} });
  const elements: Element[] = [];
  const audio = createAudioElementPlayer({ audio: {} as SharedAudio, createElement: () => {
    const element = new Element(); elements.push(element); return element as unknown as HTMLAudioElement;
  } });
  const requests = vi.fn();
  const session = createPlaybackSession({ audio, now: clock.now, clockOffset: () => 0, requestPlayback: requests,
    fetchMedia: async id => ({ audioUrl: `${id}.mp3`, expiresAt: Date.now() + 600000 } as PlaybackMedia),
    storage: null, unlock: { clear() {}, report() {} } });
  session.setChannel("studio:test"); session.receive(state("early", 787)); await clock.advance(0);
  expect(session.store.getState().player).toBe("playing");
  const first = elements.find(el => el.src === "early.mp3")!;
  expect(first.plays).toEqual([137]); // bypass future lead, no hidden timer needed
  const loop = elements.find(el => el.src === "blob:silent")!;
  setTimeout(() => { first.currentTime = 1.3; first.paused = true; first.ended = true; first.onended?.(); }, 1300);
  await clock.advance(1862); expect(Date.now()).toBe(1999); expect(loop.paused).toBe(true);
  await clock.advance(1); expect(loop.plays.at(-1)).toBe(2000); // 1437 ms deadline delivered at 2000
  await clock.advance(137);
  session.receive(state("next", 4000, 1300, 2n)); await clock.advance(0);
  const next = elements.find(el => el.src === "next.mp3")!;
  expect(next.plays).toEqual([2137]); expect(next.currentTime).toBe(0);
  await clock.advance(400); clock.hidden(false); session.visibilityChanged(true);
  expect(Date.now()).toBe(2537); expect(session.store.getState().player).toBe("waiting"); expect(next.paused).toBe(true);
  await clock.advance(1462); expect(next.plays).toEqual([2137]);
  await clock.advance(1); expect(next.plays).toEqual([2137, 4000]); expect(session.store.getState().player).toBe("playing");
  session.dispose();
});

it("throttled coalesced recovery triggers obey per-item backoff across a non-aligned visible return", async () => {
  const clock = clockAt(137); clock.hidden(true);
  const fetchMedia = vi.fn(async (): Promise<PlaybackMedia> => { throw new Error("offline"); });
  const player = { load() {}, play() {}, stop() {}, seek() {}, setVolume() {}, positionMs: () => null, analyser: () => null,
    dispose() {}, onEvent: () => () => {} };
  const session = createPlaybackSession({ audio: player, fetchMedia, now: clock.now, clockOffset: () => 0,
    requestPlayback() {}, storage: null, unlock: { clear() {}, report() {} } });
  session.setChannel("studio:test"); session.receive(state("offline", 0, 60000)); await clock.advance(0);
  const trigger = setInterval(() => session.recover("focus"), 333);
  await clock.advance(862); expect(fetchMedia).toHaveBeenCalledTimes(1);
  await clock.advance(1); expect(fetchMedia).toHaveBeenCalledTimes(2); // retry at 1000, next >= 3000
  await clock.advance(1999); expect(fetchMedia).toHaveBeenCalledTimes(2);
  await clock.advance(1); expect(fetchMedia).toHaveBeenCalledTimes(3); // next >= 7000
  await clock.advance(3999); expect(fetchMedia).toHaveBeenCalledTimes(3);
  await clock.advance(1); expect(fetchMedia).toHaveBeenCalledTimes(4); // next >= 15000
  await clock.advance(537); clock.hidden(false); session.visibilityChanged(true);
  await clock.advance(0); expect(fetchMedia).toHaveBeenCalledTimes(4);
  clearInterval(trigger);
  setTimeout(() => session.recover("focus"), 14999 - Date.now());
  await clock.advance(14999 - Date.now()); expect(fetchMedia).toHaveBeenCalledTimes(4);
  session.recover("focus"); expect(fetchMedia).toHaveBeenCalledTimes(4);
  await clock.advance(1); session.recover("focus"); await clock.advance(0); expect(fetchMedia).toHaveBeenCalledTimes(5);
  session.dispose();
});

it("pauses READY/PLAY budgets during true 1 Hz hidden delivery and re-arms exact non-aligned visible residuals", async () => {
  const clock = clockAt(137); clock.hidden(false);
  const callbacks = new Map<string, () => void>(); let reload: () => void = () => {};
  const widget = { bind: (name: string, cb: () => void) => callbacks.set(name, cb), unbind() {}, play() {}, pause() {}, seekTo() {}, setVolume() {},
    load: (_url: string, options: { callback: () => void }) => { reload = options.callback; },
    getCurrentSound: (cb: (sound: { duration: number; full_duration: number }) => void) => cb({ duration: 60000, full_duration: 60000 }), getPosition() {} };
  const Widget = Object.assign(() => widget, { Events: Object.fromEntries(["READY", "PLAY", "PAUSE", "FINISH", "SEEK", "ERROR", "PLAY_PROGRESS"].map(e => [e, e])) });
  const sc = createSoundCloudPlayer({ loadApi: async () => ({ Widget }) as unknown as SCNamespace });
  const events: PlayerEvent[] = []; sc.onEvent(event => events.push(event));
  sc.mount(document.createElement("div")); sc.load("123", 0); sc.play(); await clock.advance(726);
  clock.hidden(true); await clock.advance(100000); expect(events).toEqual([]);
  clock.hidden(false); await clock.advance(14273); expect(events).toEqual([]);
  await clock.advance(1); expect(events).toEqual(["transient"]); expect(Date.now()).toBe(115137);
  sc.load("456", 0); sc.play(); reload(); events.length = 0;
  await clock.advance(611); clock.hidden(true); await clock.advance(3000); expect(events).toEqual([]);
  clock.hidden(false); await clock.advance(888); expect(events).toEqual([]);
  await clock.advance(1); expect(events).toEqual(["blocked"]); expect(Date.now()).toBe(119637);
  sc.dispose();
});

class Socket {
  static instances: Socket[] = []; readyState = 0; binaryType = "";
  onopen: (() => void) | null = null; onclose: ((event: { code: number }) => void) | null = null;
  onmessage: ((event: { data: ArrayBuffer }) => void) | null = null;
  sent: number[] = []; close = vi.fn(() => { this.readyState = 3; this.onclose?.({ code: 1000 }); });
  constructor() { Socket.instances.push(this); }
  send(bytes: Uint8Array) {
    const message = fromBinary(ClientMessageSchema, bytes); if (message.body.case === "ping") this.sent.push(Number(message.body.value.clientSentAtMs));
  }
  open() { this.readyState = 1; this.onopen?.(); }
  pong() {
    const bytes = toBinary(ServerMessageSchema, create(ServerMessageSchema, { body: { case: "pong", value: {
      clientSentAtMs: BigInt(Date.now()), serverNowMs: BigInt(Date.now()),
    } } })); this.onmessage?.({ data: bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength) as ArrayBuffer });
  }
}
it("throttled watchdog requires 45 s and an awake probe, and visible return rescues a frozen non-aligned socket", async () => {
  const clock = clockAt(137); clock.hidden(true);
  const client = () => createSocketClient({ url: "ws://test", now: clock.now, random: () => 0, WebSocketImpl: Socket as unknown as typeof WebSocket });
  const dead = client(); dead.connect(); const first = Socket.instances.at(-1)!; first.open();
  await clock.advance(44999); expect(first.close).not.toHaveBeenCalled();
  await clock.advance(864); expect(Date.now()).toBe(46000); expect(first.sent.at(-1)).toBe(46000); expect(first.close).not.toHaveBeenCalled();
  await clock.advance(4999); expect(first.close).not.toHaveBeenCalled();
  await clock.advance(1); expect(first.close).toHaveBeenCalledOnce(); dead.disconnect();
  await clock.advance(137);
  const live = client(); live.connect(); const second = Socket.instances.at(-1)!; second.open();
  clock.freeze(60000); await clock.advance(862); expect(second.close).not.toHaveBeenCalled();
  await clock.advance(1); expect(Date.now()).toBe(112000); expect(second.sent.at(-1)).toBe(112000); expect(second.close).not.toHaveBeenCalled();
  await clock.advance(1789); clock.hidden(false); second.pong();
  expect(second.sent.at(-1)).toBe(113789);
  await clock.advance(4000); expect(second.close).not.toHaveBeenCalled(); live.disconnect();
});
