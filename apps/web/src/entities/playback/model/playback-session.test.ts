// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { recordClientEvent } from "@/shared/lib/telemetry";

import { createCachedFetchMedia } from "../api/playback-media";
import { HALL_CHANNEL } from "./channel";
import { createPlaybackSession, type PlaybackSession, type PlaybackSessionOptions } from "./playback-session";
import type { AudioTrackPlayer, PlayerEvent, VideoPlayer } from "./ports";
import type { PlaybackItem, PlaybackMedia, PlaybackState } from "./types";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

const STUDIO = "studio:public-1";

/** A player that plays along the fake clock: position = loaded start + time since play() (+ injected drift). */
class FakePlayer {
  calls: string[] = [];
  src: string | null = null;
  startMs = 0;
  playingSince: number | null = null;
  drift = 0;
  volume = 1;
  mounted: HTMLElement | null = null;
  private listeners = new Set<(event: PlayerEvent) => void>();
  constructor(private readonly clock: () => number) {}

  load(src: string, startMs: number) {
    this.calls.push(`load ${src} ${startMs}`);
    this.src = src;
    this.startMs = startMs;
    this.playingSince = null;
  }
  play() {
    this.calls.push("play");
    if (this.playingSince === null) this.playingSince = this.clock();
  }
  seek(ms: number) {
    this.calls.push(`seek ${ms}`);
    this.startMs = ms;
    this.drift = 0;
    if (this.playingSince !== null) this.playingSince = this.clock();
  }
  resync(ms: number) { this.seek(ms); }
  positionMs() {
    if (this.playingSince === null) return null;
    return this.startMs + (this.clock() - this.playingSince) + this.drift;
  }
  setVolume(value: number) {
    this.volume = value;
  }
  stop() {
    this.calls.push("stop");
    this.src = null;
    this.playingSince = null;
  }
  onEvent(listener: (event: PlayerEvent) => void) {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }
  emit(event: PlayerEvent) {
    if (event !== "playing") this.playingSince = null;
    this.listeners.forEach((l) => l(event));
  }
  mount(element: HTMLElement | null) {
    this.mounted = element;
  }
  analyser() {
    return null;
  }
  dispose() {
    this.calls.push("dispose");
  }
}

const item = (over: Partial<PlaybackItem> = {}): PlaybackItem => ({
  itemId: "item-1",
  source: "SOUNDCLOUD",
  sourceRef: "dQw4w9WgXcQ",
  title: "곡",
  durationMs: 180_000,
  thumbnailUrl: null,
  addedBy: { userId: "u1", name: "지크" },
  perform: false,
  hasCover: false,
  ...over,
});

const state = (over: Partial<PlaybackState> = {}): PlaybackState => ({
  channelId: STUDIO,
  version: 1n,
  nowPlaying: null,
  upcoming: [],
  listenerDelayMs: 500,
  ...over,
});

class MemoryStorage {
  map = new Map<string, string>();
  getItem = (k: string) => this.map.get(k) ?? null;
  setItem = (k: string, v: string) => void this.map.set(k, v);
  removeItem = (k: string) => void this.map.delete(k);
}

function setup(over: Partial<PlaybackSessionOptions> = {}) {
  let now = 1_000_000;
  let offset: number | null = 0;
  const clock = () => now;
  const video = new FakePlayer(clock);
  const audio = new FakePlayer(clock);
  const requests: number[] = [];
  const reported = new Map<string, () => void>();
  const unlock = {
    report: vi.fn((source: string, resume: () => void) => void reported.set(source, resume)),
    clear: vi.fn((source: string) => void reported.delete(source)),
  };
  let mediaCount = 0;
  const fetchMedia = vi.fn(
    async (itemId: string): Promise<PlaybackMedia> => {
      mediaCount += 1;
      return {
        encoderDelaySamples: null,
        encoderPaddingSamples: null,
        audioUrl: `https://media.test/${itemId}.mp3?v=${mediaCount}`,
        coverUrl: null,
        expiresAt: now + 10 * 60_000,
      };
    },
  );
  const storage = new MemoryStorage();
  const session = createPlaybackSession({
    now: clock,
    clockOffset: () => offset,
    requestPlayback: () => requests.push(now),
    fetchMedia,
    soundcloud: video as unknown as VideoPlayer,
    audio: audio as unknown as AudioTrackPlayer,
    unlock,
    storage,
    ...over,
  });
  const advance = async (ms: number) => {
    now += ms;
    await vi.advanceTimersByTimeAsync(ms);
  };
  return {
    session,
    video,
    audio,
    requests,
    unlock,
    reported,
    fetchMedia,
    storage,
    advance,
    now: () => now,
    elapse: (ms: number) => { now += ms; },
    setOffset: (ms: number | null) => {
      offset = ms;
    },
    /** A state whose song started `positionMs` ago for this listener (D included). */
    playingAt(positionMs: number, over: Partial<PlaybackItem> = {}, version = 1n, channelId = STUDIO): PlaybackState {
      return state({
        channelId,
        version,
        nowPlaying: { item: item(over), startedAtServerMs: now - positionMs - 500, delayMs: 500 },
      });
    },
  };
}

let t: ReturnType<typeof setup>;
let session: PlaybackSession;

beforeEach(() => {
  vi.useFakeTimers();
});
afterEach(() => {
  session?.dispose();
  vi.useRealTimers();
});

describe("PlaybackSession: state and versions (ruling R3)", () => {
  it("applies a state for the current channel", () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(state({ version: 5n }));
    expect(session.store.getState().state?.version).toBe(5n);
  });

  it("drops an older or equal version", () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(1000, { itemId: "new" }, 5n));
    session.receive(t.playingAt(1000, { itemId: "old" }, 4n));
    session.receive(t.playingAt(1000, { itemId: "same" }, 5n));
    expect(session.store.getState().state?.nowPlaying?.item.itemId).toBe("new");
  });

  it("drops a state for another channel", () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(state({ channelId: "studio:other", version: 9n }));
    expect(session.store.getState().state).toBeNull();
  });

  it("an empty state (Ruling R19: channel \"\", version 0) means nothing plays: stop, no error", () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(5000, {}, 3n));
    session.receive(state({ channelId: "", version: 0n }));
    expect(t.video.calls.at(-1)).toBe("stop");
    expect(session.store.getState()).toMatchObject({ channelId: STUDIO, state: null, player: "idle" });
    // The version floor is untouched: a real state still applies.
    session.receive(t.playingAt(5000, { itemId: "item-2" }, 4n));
    expect(session.store.getState().state?.nowPlaying?.item.itemId).toBe("item-2");
  });

  it("coming back to a channel whose state did not change plays it again at the right position (review C1)", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    const v7 = t.playingAt(5000, {}, 7n);
    session.receive(v7);
    session.setChannel(null);
    await t.advance(10_000);
    session.setChannel(STUDIO);
    session.receive(v7);
    expect(session.store.getState().state?.version).toBe(7n);
    expect(t.video.calls.at(-2)).toBe("load dQw4w9WgXcQ 15000");
  });

  it("after the EMPTY state, the same version plays again (review C1)", () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    const v7 = t.playingAt(5000, {}, 7n);
    session.receive(v7);
    session.receive(state({ channelId: "", version: 0n }));
    session.receive(v7);
    expect(session.store.getState().state?.version).toBe(7n);
    expect(t.video.calls.slice(-2)).toEqual(["load dQw4w9WgXcQ 5000", "play"]);
  });

  it("an equal version is an idempotent duplicate (no reload, not recorded); only an older one is stale (review I1)", () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(5000, {}, 7n));
    vi.mocked(recordClientEvent).mockClear();
    session.receive(t.playingAt(5000, {}, 7n));
    expect(t.video.calls).toEqual(["load dQw4w9WgXcQ 5000", "play"]);
    expect(recordClientEvent).not.toHaveBeenCalledWith("playback_state_stale", expect.anything());
    session.receive(t.playingAt(5000, {}, 6n));
    expect(recordClientEvent).toHaveBeenCalledWith("playback_state_stale", expect.anything());
  });

  it("keeps the version floor across leaving and coming back to a channel", () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(state({ version: 7n }));
    session.setChannel(null);
    session.setChannel(STUDIO);
    expect(session.store.getState().state).toBeNull();
    session.receive(state({ version: 6n }));
    expect(session.store.getState().state).toBeNull();
    session.receive(state({ version: 8n }));
    expect(session.store.getState().state?.version).toBe(8n);
  });
});

describe("PlaybackSession: playing in sync", () => {
  it("a late joiner starts where everyone is (90 s into the song)", () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(90_000));
    expect(t.video.calls).toEqual(["load dQw4w9WgXcQ 90000", "play"]);
    t.video.emit("playing");
    expect(session.store.getState().player).toBe("playing");
  });

  it("uses the clock offset: a client 300 ms behind the server still starts at the server position", () => {
    t = setup();
    session = t.session;
    const s = t.playingAt(90_000);
    t.setOffset(300);
    session.setChannel(STUDIO);
    session.receive(s);
    expect(t.video.calls[0]).toBe("load dQw4w9WgXcQ 90300");
  });

  it("waits for the start (1.5 s lead) before playing, cued at 0", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(-2000));
    expect(t.video.calls).toEqual(["load dQw4w9WgXcQ 0"]);
    expect(session.store.getState().player).toBe("waiting");
    await t.advance(1999);
    expect(t.video.calls).toEqual(["load dQw4w9WgXcQ 0"]);
    await t.advance(1);
    expect(t.video.calls).toEqual(["load dQw4w9WgXcQ 0", "play"]);
  });

  it("an upload item fetches its media URL and plays it on the audio player", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(10_000, { itemId: "up-1", source: "UPLOAD", sourceRef: "upload-9" }));
    expect(t.fetchMedia).toHaveBeenCalledWith("up-1");
    expect(session.store.getState().player).toBe("loading");
    await t.advance(0);
    expect(t.audio.calls).toEqual(["load https://media.test/up-1.mp3?v=1 10000", "play"]);
    expect(t.video.calls).toEqual([]);
  });

  it("does not reload when only the queue changed (same song, newer version)", () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    const first = t.playingAt(5000);
    session.receive(first);
    session.receive({ ...first, version: 2n, upcoming: [item({ itemId: "next" })] });
    expect(t.video.calls).toEqual(["load dQw4w9WgXcQ 5000", "play"]);
  });

  it("reloads the same item when it starts again (playlist loop: same item id, new start)", () => {
    t = setup();
    session = t.session;
    session.setChannel(HALL_CHANNEL);
    session.receive(t.playingAt(5000, { source: "UPLOAD" }, 1n, HALL_CHANNEL));
    session.receive(t.playingAt(0, { source: "UPLOAD" }, 2n, HALL_CHANNEL));
    expect(t.fetchMedia).toHaveBeenCalledTimes(2);
  });

  it("a state without a song stops the player", () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(5000));
    session.receive(state({ version: 2n }));
    expect(t.video.calls.at(-1)).toBe("stop");
    expect(session.store.getState().player).toBe("idle");
  });

  it("corrects drift: +250 ms is sought back after the 3 s quiet that follows a load", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(5000, { source: "UPLOAD" }));
    await t.advance(0);
    t.audio.emit("playing");
    t.audio.play();
    t.audio.drift = 250;
    await t.advance(3000);
    expect(t.audio.calls.filter((c) => c.startsWith("seek"))).toEqual(["seek 8000"]);
  });

  it("leaves +150 ms alone", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(5000, { source: "UPLOAD" }));
    await t.advance(0);
    t.audio.emit("playing");
    t.audio.play();
    t.audio.drift = 150;
    await t.advance(10_000);
    expect(t.audio.calls.filter((c) => c.startsWith("seek"))).toEqual([]);
  });

  it.each(["visible", "reconnect"])("checks drift at once on %s, and asks for the state", async (reason) => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(5000, { source: "UPLOAD" }));
    await t.advance(0);
    t.audio.emit("playing");
    t.audio.play();
    t.audio.drift = 4000;
    if (reason === "visible") session.visibilityChanged(true);
    else session.worldJoined();
    expect(t.audio.calls.filter((c) => c.startsWith("seek"))).toEqual(["seek 5000"]);
    expect(t.requests).toHaveLength(2);
  });
});

describe("PlaybackSession: natural listener ends (R39)", () => {
  it.each([249, 250, 251].flatMap((beforeEnd) => ["idle", "next"].map((transition) => ({ beforeEnd, transition }))))(
    "R43: $transition at $beforeEnd ms before the estimated server end uses the 250 ms boundary", async ({ beforeEnd, transition }) => {
      t = setup();
      session = t.session;
      session.setChannel(STUDIO);
      session.receive(t.playingAt(10_000 - 500 - beforeEnd, { durationMs: 10_000 }));
      session.receive(transition === "idle" ? state({ version: 2n }) : t.playingAt(-2000, { itemId: "next" }, 2n));
      if (beforeEnd > 250) {
        expect(t.video.calls).toContain("stop");
        expect(t.video.positionMs()).toBeNull();
      } else {
        expect(t.video.calls).not.toContain("stop");
        await t.advance(500 + beforeEnd - 1);
        expect(t.video.positionMs()).toBe(9999);
        await t.advance(1);
        expect(t.video.calls).toContain("stop");
      }
    },
  );

  it.each(["SOUNDCLOUD", "UPLOAD"] as const)("keeps %s output through every natural audible boundary", async (source) => {
    for (const [durationMs, oldD, nextD, idle] of [
      [10_000, 400, 400, false], [10_000, 1500, 1500, false],
      [10_000, 1500, 400, false], [10_000, 400, 400, true],
      [10_000, 1500, 1500, true], [1000, 1500, 400, false], [1000, 1500, 1500, true],
    ] as const) {
      t = setup();
      session = t.session;
      session.setChannel(STUDIO);
      const startedAtServerMs = t.now();
      const old = { item: item({ source, durationMs }), startedAtServerMs, delayMs: oldD };
      session.receive(state({ nowPlaying: old }));
      await t.advance(0);
      const output = source === "SOUNDCLOUD" ? t.video : t.audio;
      if (oldD < durationMs) {
        await t.advance(oldD);
        await t.advance(durationMs - oldD);
      } else await t.advance(durationMs);
      const next = { item: item({ source, itemId: "next", sourceRef: "next" }),
        startedAtServerMs: startedAtServerMs + durationMs + 1500 + Math.max(0, oldD - nextD), delayMs: nextD };
      session.receive(state({ version: 2n, nowPlaying: idle ? null : next, listenerDelayMs: nextD }));
      await t.advance(0);
      expect(output.src, `${source}: old source at server end`).not.toBeNull();
      expect(output.calls).not.toContain("stop");
      if (!idle && source === "UPLOAD") expect(t.fetchMedia).toHaveBeenCalledWith("next");
      if (oldD >= durationMs) await t.advance(oldD - durationMs);
      await t.advance(Math.min(oldD, durationMs) - 1);
      expect(output.positionMs(), `${source}: last audible sample`).toBe(durationMs - 1);
      expect(output.src).toBe(source === "SOUNDCLOUD" ? old.item.sourceRef : "https://media.test/item-1.mp3?v=1");
      await t.advance(1);
      expect(output.calls).toContain("stop");
      expect(output.positionMs()).toBeNull();
      if (idle) expect(output.src).toBeNull();
      else expect(output.src).toBe(source === "SOUNDCLOUD" ? "next" : "https://media.test/next.mp3?v=2");
      session.dispose();
    }
  });

  it.each(["skip", "delete", "channel", "exit", "flag"] as const)("%s stops immediately, including during an outgoing tail", async (action) => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(9000, { durationMs: 10_000 }));
    if (action === "skip" || action === "delete") {
      // Removed before T+duration: an explicit interruption, even with a future next start.
      session.receive(action === "delete" ? state({ version: 2n }) : t.playingAt(-2000, { itemId: "next" }, 2n));
    } else {
      await t.advance(500);
      session.receive(state({ version: 2n }));
      if (action === "channel") session.setChannel(HALL_CHANNEL);
      if (action === "exit") session.setChannel(null);
      if (action === "flag") session.receive(state({ channelId: "", version: 0n }));
    }
    expect(t.video.calls).toContain("stop");
    expect(t.video.positionMs()).toBeNull();
  });
});

describe("PlaybackSession: clock offset updates (ruling R38)", () => {
  it("accumulates small offset improvements from the last player alignment (M6)", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    t.setOffset(-188);
    session.clockOffsetChanged();
    session.receive(t.playingAt(5000, { source: "UPLOAD" }));
    await t.advance(0);
    t.audio.emit("playing");
    for (const offset of [-145, -100, -60, -20]) {
      t.setOffset(offset);
      session.clockOffsetChanged();
    }
    expect(t.audio.positionMs()).toBe(4980);
    expect(t.audio.calls.filter((c) => c.startsWith("seek"))).toEqual(["seek 4900", "seek 4980"]);
  });

  it("a noisy first offset then a good one: the player seeks once to the right position", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    // The first Pong came back slowly during page load: the estimate is 188 ms off.
    t.setOffset(-188);
    session.clockOffsetChanged();
    session.receive(t.playingAt(5000, { source: "UPLOAD" }));
    await t.advance(0);
    expect(t.audio.calls[0]).toBe("load https://media.test/item-1.mp3?v=1 4812");
    t.audio.emit("playing");
    t.audio.play();
    await t.advance(500);
    // A burst Pong with a small RTT wins: the estimate moves by 188 ms (> 50) and the drift is checked at once,
    // although 188 ms is under the periodic 200 ms threshold and the 3 s quiet after the load is not over.
    t.setOffset(0);
    session.clockOffsetChanged();
    expect(t.audio.calls.filter((c) => c.startsWith("seek"))).toEqual(["seek 5500"]);
    // Small moves of the estimate and the periodic checks leave it alone.
    t.setOffset(10);
    session.clockOffsetChanged();
    await t.advance(10_000);
    expect(t.audio.calls.filter((c) => c.startsWith("seek"))).toEqual(["seek 5500"]);
    expect(recordClientEvent).toHaveBeenCalledWith("playback_drift_corrected", { errorMs: -188, channelId: STUDIO });
  });

  it("does nothing while nothing plays", () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    t.setOffset(-500);
    session.clockOffsetChanged();
    t.setOffset(0);
    session.clockOffsetChanged();
    expect(t.video.calls).toEqual([]);
  });
});

describe("PlaybackSession: places (plan P7 scope)", () => {
  it("leaving the room for a 2nd-floor hallway stops the music", () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(5000));
    session.setChannel(null);
    expect(t.video.calls.at(-1)).toBe("stop");
    expect(session.store.getState()).toMatchObject({ channelId: null, state: null, player: "idle" });
  });

  it("floor 1 plays the hall at its own volume (default 0.3)", async () => {
    t = setup();
    session = t.session;
    session.setChannel(HALL_CHANNEL);
    session.receive(t.playingAt(1000, { source: "UPLOAD" }, 1n, HALL_CHANNEL));
    await t.advance(0);
    expect(t.audio.volume).toBe(0.3);
  });

  it("plays SoundCloud in the hall through the existing video adapter and stops on studio entry", async () => {
    t = setup(); session = t.session;
    session.setChannel(HALL_CHANNEL);
    session.receive(t.playingAt(1000, { source: "SOUNDCLOUD" }, 1n, HALL_CHANNEL));
    await t.advance(0);
    expect(t.video.volume).toBe(0.3);
    expect(session.store.getState().player).not.toBe("unplayable");
    session.setChannel(STUDIO);
    expect(t.video.calls.at(-1)).toBe("stop");
  });

  it("hall mute and volume are remembered in this browser", async () => {
    t = setup();
    session = t.session;
    session.setChannel(HALL_CHANNEL);
    session.setHallVolume(0.5);
    expect(t.audio.volume).toBe(0.5);
    session.setHallMuted(true);
    expect(t.audio.volume).toBe(0);
    expect(t.storage.getItem("loft.playback.hall.muted")).toBe("true");
    expect(t.storage.getItem("loft.playback.hall.volume")).toBe("0.5");
  });

  it("a studio plays at the studio volume (default 0.8, remembered)", () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    expect(t.video.volume).toBe(0.8);
    session.setVolume(0.4);
    expect(t.video.volume).toBe(0.4);
    expect(t.storage.getItem("loft.playback.volume")).toBe("0.4");
  });

  it("works without storage (blocked localStorage)", () => {
    const throwing = {
      getItem: () => {
        throw new Error("SecurityError");
      },
      setItem: () => {
        throw new Error("SecurityError");
      },
      removeItem: () => {},
    };
    t = setup({ storage: throwing });
    session = t.session;
    session.setChannel(HALL_CHANNEL);
    session.setHallMuted(true);
    expect(session.store.getState().hallMuted).toBe(true);
    expect(session.store.getState().hallVolume).toBe(0.3);
  });
});

describe("PlaybackSession: asking for the state again (ruling R3)", () => {
  it("asks once whenever it moves to a channel, not when it leaves one (review I3)", () => {
    t = setup();
    session = t.session;
    session.setChannel(HALL_CHANNEL);
    expect(t.requests).toHaveLength(1);
    session.setChannel(HALL_CHANNEL);
    expect(t.requests).toHaveLength(1);
    session.setChannel(STUDIO);
    expect(t.requests).toHaveLength(2);
    session.setChannel(null);
    expect(t.requests).toHaveLength(2);
  });

  it("asks after a (re)join while in a channel, not outside one", () => {
    t = setup();
    session = t.session;
    session.worldJoined();
    expect(t.requests).toHaveLength(0);
    session.setChannel(STUDIO);
    session.worldJoined();
    expect(t.requests).toHaveLength(2);
  });

  it("asks when the song ended here and no new state came within 3 s", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(170_000)); // 10 s left
    await t.advance(10_000 + 2999);
    expect(t.requests).toHaveLength(1);
    await t.advance(1);
    expect(t.requests).toHaveLength(2);
  });

  it("does not ask when the next state came in time", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(170_000));
    await t.advance(10_500);
    session.receive(t.playingAt(0, { itemId: "item-2" }, 2n));
    await t.advance(5000);
    expect(t.requests).toHaveLength(1);
  });

  it("a state for a song that already ended here is not played, and the state is asked for after 3 s", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(181_000));
    expect(t.video.calls).toEqual([]);
    await t.advance(3000);
    expect(t.requests).toHaveLength(2);
  });
});

describe("PlaybackSession: autoplay blocked and unplayable", () => {
  it("blocked → reports to the 소리 켜기 pill; the click seeks to now and plays; playing clears it", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(5000));
    t.video.emit("blocked");
    expect(session.store.getState().player).toBe("blocked");
    expect(t.unlock.report).toHaveBeenCalledWith("playback", expect.any(Function));
    await t.advance(4000);
    t.reported.get("playback")?.();
    expect(t.video.calls.slice(-2)).toEqual(["seek 9000", "play"]);
    t.video.emit("playing");
    expect(t.unlock.clear).toHaveBeenCalledWith("playback");
    expect(session.store.getState().player).toBe("playing");
  });

  it("unplayable → shown, no skip and no request: the server timeline goes on", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(5000));
    t.video.emit("unplayable");
    expect(session.store.getState().player).toBe("unplayable");
    await t.advance(5000);
    expect(t.requests).toHaveLength(1);
    session.receive(t.playingAt(-1500, { itemId: "item-2" }, 2n));
    expect(session.store.getState().player).toBe("waiting");
  });

  it("leaving the channel clears a blocked report", () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(5000));
    t.video.emit("blocked");
    session.setChannel(null);
    expect(t.unlock.clear).toHaveBeenCalledWith("playback");
  });

  it("a failed media request shows the song as unplayable", async () => {
    t = setup({ fetchMedia: vi.fn(async () => Promise.reject(new Error("PLY-007"))) });
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(5000, { source: "UPLOAD" }));
    await t.advance(0);
    expect(session.store.getState().player).toBe("unplayable");
  });
});

describe("PlaybackSession: media URL refresh", () => {
  it("fetches a fresh URL one minute before it expires and continues at the right position", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(0, { source: "UPLOAD", durationMs: 20 * 60_000 }));
    await t.advance(0);
    t.audio.emit("playing");
    t.audio.play();
    expect(t.fetchMedia).toHaveBeenCalledTimes(1);
    await t.advance(9 * 60_000 - 1);
    expect(t.fetchMedia).toHaveBeenCalledTimes(1);
    await t.advance(1);
    expect(t.fetchMedia).toHaveBeenCalledTimes(2);
    expect(t.audio.calls.slice(-2)).toEqual([`load https://media.test/item-1.mp3?v=2 ${9 * 60_000}`, "play"]);
  });

  it("times the refresh on the server clock (client clock 2 min slow, review M1)", async () => {
    t = setup();
    session = t.session;
    t.setOffset(120_000);
    session.setChannel(STUDIO);
    // The fake media expires 10 min after the client's clock = 8 min after the server's.
    session.receive(t.playingAt(-120_000, { source: "UPLOAD", durationMs: 20 * 60_000 }));
    await t.advance(0);
    await t.advance(7 * 60_000 - 1);
    expect(t.fetchMedia).toHaveBeenCalledTimes(1);
    await t.advance(1);
    expect(t.fetchMedia).toHaveBeenCalledTimes(2);
  });

  it("retries a failed refresh with a backoff until the URL expires (review M1)", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(0, { source: "UPLOAD", durationMs: 20 * 60_000 }));
    await t.advance(0);
    t.fetchMedia.mockRejectedValueOnce(new Error("503")).mockRejectedValueOnce(new Error("503"));
    await t.advance(9 * 60_000);
    expect(t.fetchMedia).toHaveBeenCalledTimes(2);
    await t.advance(1000);
    expect(t.fetchMedia).toHaveBeenCalledTimes(3);
    await t.advance(2000);
    expect(t.fetchMedia).toHaveBeenCalledTimes(4);
    expect(t.audio.calls.at(-2)).toBe(`load https://media.test/item-1.mp3?v=2 ${9 * 60_000 + 3000}`);
  });

  it("refreshes through the shared media cache with a client clock 5 s behind the server: one new URL, no reload loop (P8 re-review N1)", async () => {
    const queryClient = new QueryClient();
    let served = 0;
    const server = vi.fn(async (itemId: string): Promise<PlaybackMedia> => {
      served += 1;
      // expiresAt is a server time: 10 min after the server's now.
      return { encoderDelaySamples: null, encoderPaddingSamples: null, audioUrl: `https://media.test/${itemId}.mp3?v=${served}`, coverUrl: null, expiresAt: t.now() + 5000 + 10 * 60_000 };
    });
    // Worst case: the cache judges freshness on the plain client clock (5 s behind the server).
    t = setup({ fetchMedia: createCachedFetchMedia(queryClient, () => t.now(), server) });
    session = t.session;
    t.setOffset(5000);
    session.setChannel(STUDIO);
    session.receive(t.playingAt(-5000, { source: "UPLOAD", durationMs: 20 * 60_000 }));
    await t.advance(0);
    expect(server).toHaveBeenCalledTimes(1);
    const loads = () => t.audio.calls.filter((c) => c.startsWith("load"));
    // The engine refreshes 1 min before expiry on the server clock: 9 min from now.
    await t.advance(9 * 60_000);
    expect(server).toHaveBeenCalledTimes(2);
    expect(loads()).toHaveLength(2);
    expect(loads().at(-1)).toMatch(/\?v=2 /u);
    // No tight reload loop: nothing more until the next refresh, 9 min later.
    await t.advance(30_000);
    expect(server).toHaveBeenCalledTimes(2);
    expect(loads()).toHaveLength(2);
  });

  it("never reloads a refresh answer that is not newer than the URL it replaces; it retries with backoff", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(0, { source: "UPLOAD", durationMs: 20 * 60_000 }));
    await t.advance(0);
    const first = await t.fetchMedia.mock.results[0]!.value;
    t.fetchMedia.mockResolvedValueOnce(first);
    await t.advance(9 * 60_000);
    expect(t.fetchMedia).toHaveBeenCalledTimes(2);
    expect(t.fetchMedia).toHaveBeenLastCalledWith("item-1", { fresh: true });
    expect(t.audio.calls.filter((c) => c.startsWith("load"))).toHaveLength(1);
    await t.advance(1000);
    expect(t.fetchMedia).toHaveBeenCalledTimes(3);
    expect(t.audio.calls.filter((c) => c.startsWith("load")).at(-1)).toMatch(/\?v=2 /u);
  });

  it("does not refresh for a song that is over", async () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(0, { source: "UPLOAD", durationMs: 60_000 }));
    await t.advance(0);
    session.receive(state({ version: 2n }));
    await t.advance(60 * 60_000);
    expect(t.fetchMedia).toHaveBeenCalledTimes(1);
  });
});

describe("PlaybackSession: lifecycle", () => {
  it("starts no timer until it is given a channel (StrictMode-safe, review M5)", () => {
    t = setup();
    session = t.session;
    expect(vi.getTimerCount()).toBe(0);
    session.setChannel(STUDIO);
    expect(vi.getTimerCount()).toBeGreaterThan(0);
  });
});

describe("PlaybackSession: video mount and debug view", () => {
  it("passes the panel's container to the video player", () => {
    t = setup();
    session = t.session;
    const el = {} as HTMLElement;
    session.mountSoundCloud(el);
    expect(t.video.mounted).toBe(el);
  });

  it("debugView reports channel, item and the player's position", () => {
    t = setup();
    session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(5000));
    const view = session.debugView();
    expect(view.channelId()).toBe(STUDIO);
    expect(view.itemId()).toBe("item-1");
    expect(view.positionMs()).toBe(5000);
    expect(view.decoderThread()).toBeNull();
  });

  it("dispose stops and disposes both players", () => {
    t = setup();
    session = t.session;
    session.dispose();
    expect(t.video.calls).toContain("dispose");
    expect(t.audio.calls).toContain("dispose");
  });
});

it("selects precise for every perform upload, prebuffers before start, shares its anchor and exposes fallback state", async () => {
  vi.useFakeTimers();
  const fake = new FakePlayer(() => 0);
  const anchor = { ctxTimeAt: () => 0, songPosAt: () => 0, onMove: () => () => {} };
  let alignmentChanged: (available: boolean) => void = vi.fn();
  let fallback = false;
  const precise = Object.assign(fake, {
    usingFallback: () => fallback, decoderThread: () => "worker",
    prepare: vi.fn(), anchor: () => anchor, alignmentAvailable: () => true, refreshAnchor: vi.fn(), setDelay: vi.fn(),
    onAlignmentChange(cb: (available: boolean) => void) { alignmentChanged = cb; return () => {}; },
  });
  const h = setup({ preciseAudio: precise });
  try {
    h.session.setChannel(STUDIO);
    h.session.receive(state({ nowPlaying: { item: item({ source: "UPLOAD", perform: true }), startedAtServerMs: h.now() + 1500, delayMs: 500 } }));
    await h.advance(0);
    expect(precise.prepare).toHaveBeenCalledWith(expect.objectContaining({ delayMs: 500 }), expect.anything(), 500);
    expect(fake.calls).toContain("play");
    expect(h.audio.calls).not.toContain("play");
    expect(h.session.songAnchor()).toBe(anchor);
    expect(h.session.debugView().decoderThread()).toBe("worker");
    h.session.visibilityChanged(true);
    expect(precise.refreshAnchor).toHaveBeenCalledWith("visible");
    h.session.setPerformDelay(0);
    expect(precise.setDelay).toHaveBeenCalledWith(0);
    h.session.setPerformDelay(null);
    expect(precise.setDelay).toHaveBeenLastCalledWith(0);
    alignmentChanged(true);
    expect(h.session.store.getState().alignmentAvailable).toBe(true);
    alignmentChanged(false);
    expect(h.session.store.getState().alignmentAvailable).toBe(false);
    expect(h.session.store.getState().preciseFallback).toBe(false);
    fallback = true; alignmentChanged(false);
    expect(h.session.store.getState().preciseFallback).toBe(true);
    h.session.receive(state({ version: 2n, nowPlaying: { item: item({ itemId: "next", source: "UPLOAD", perform: true }), startedAtServerMs: h.now() + 1500, delayMs: 500 } }));
    expect(h.session.store.getState().preciseFallback).toBe(false);
  } finally { h.session.dispose(); vi.useRealTimers(); }
});

describe("background mp3 timing", () => {
  it("a throttled start callback seeks to the current clock instead of playing from zero", async () => {
    t = setup(); session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(-1500, { source: "UPLOAD" }));
    await vi.advanceTimersByTimeAsync(0);
    session.visibilityChanged(false);
    // Wall clock advances while background timers are frozen, then a delayed callback runs.
    await t.advance(10_000);
    expect(t.audio.calls).toContain("seek 8500");
    expect(t.audio.calls).toContain("play");
    expect(t.audio.calls).not.toContain("stop");
    t.audio.emit("playing");
    t.audio.drift = -4000;
    session.visibilityChanged(true);
    expect(t.audio.calls.at(-1)).toBe("seek 8500");
  });
});

describe("PlaybackSession SoundCloud", () => {
  it("selects the widget, restores timeline on listener actions and re-seeks on visibility return", async () => {
    const sc = new FakePlayer(() => t.now());
    t = setup({ soundcloud: sc }); session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(12000, { source: "SOUNDCLOUD", sourceRef: "293" }));
    expect(sc.calls).toContain("load 293 12000");
    expect(t.fetchMedia).not.toHaveBeenCalled();
    sc.emit("playing");
    await t.advance(1000);
    sc.emit("interrupted");
    expect(sc.calls).toContain("seek 13000");
    expect(sc.calls.at(-1)).toBe("play");
    await t.advance(1000);
    sc.emit("playing");
    session.visibilityChanged(true);
    expect(sc.calls).toContain("seek 14000");
  });
  it.each(["snippet", "unplayable"] as const)("waits out %s without fetching or skipping", (event) => {
    const sc = new FakePlayer(() => t.now());
    t = setup({ soundcloud: sc }); session = t.session;
    session.setChannel(STUDIO);
    session.receive(t.playingAt(10000, { source: "SOUNDCLOUD" }));
    sc.emit(event);
    expect(session.store.getState().player).toBe(event);
    expect(t.fetchMedia).not.toHaveBeenCalled();
    session.visibilityChanged(true);
    expect(sc.calls.filter(c => c === "play")).toHaveLength(1);
  });
});

it("starts a hidden future item immediately at zero", async () => {
  const visibility = vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
  const t = setup(); t.session.setChannel(STUDIO);
  t.session.receive(t.playingAt(-1500));
  expect(t.video.calls).toContain("play");
  expect(t.video.calls).toContain("load dQw4w9WgXcQ 0");
  t.session.dispose(); visibility.mockRestore();
});

it("keeps native audio alive during fetch/lead and stops the loop on audible, idle and dispose", async () => {
  const keepAlive = vi.fn();
  const base = setup();
  const t = setup({ audio: Object.assign(base.audio, { keepAlive }) });
  t.session.setChannel(STUDIO); t.session.receive(t.playingAt(-1500, { source: "UPLOAD" }));
  expect(keepAlive).toHaveBeenLastCalledWith(true);
  await t.advance(0); expect(keepAlive).toHaveBeenLastCalledWith(true);
  await t.advance(1500); base.audio.emit("playing");
  expect(keepAlive).toHaveBeenLastCalledWith(false);
  t.session.setChannel(null); expect(keepAlive).toHaveBeenLastCalledWith(false);
  t.session.dispose(); base.session.dispose(); expect(keepAlive).toHaveBeenLastCalledWith(false);
});

it("keeps native output alive at natural completion while awaiting a new server state", async () => {
  const keepAlive = vi.fn(); const base = setup();
  const t = setup({ audio: Object.assign(base.audio, { keepAlive }) });
  t.session.setChannel(STUDIO); t.session.receive(t.playingAt(0, { source: "UPLOAD", durationMs: 1000 }));
  await t.advance(0); base.audio.emit("playing"); expect(keepAlive).toHaveBeenLastCalledWith(false);
  await t.advance(1000); expect(keepAlive).toHaveBeenLastCalledWith(true);
  t.session.receive(state({ version: 2n })); expect(keepAlive).toHaveBeenLastCalledWith(false);
  t.session.dispose(); base.session.dispose();
});

it("R19: a short hidden early item keeps output alive at actual completion and requests after its actual end", async () => {
  vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
  const keepAlive = vi.fn(); const base = setup();
  const t = setup({ audio: Object.assign(base.audio, { keepAlive }) });
  t.session.setChannel(STUDIO); t.session.receive(t.playingAt(-1500, { source: "UPLOAD", durationMs: 1000 }));
  await t.advance(0); base.audio.emit("playing");
  await t.advance(999); expect(keepAlive).toHaveBeenLastCalledWith(false);
  await t.advance(1); expect(keepAlive).toHaveBeenLastCalledWith(true);
  const before = t.requests.length;
  for (let tick = 0; tick < 3; tick++) await t.advance(1000);
  expect(t.requests.length).toBe(before + 1);
  t.session.dispose(); base.session.dispose(); vi.restoreAllMocks();
});

it.each(["UPLOAD", "SOUNDCLOUD"] as const)("R19: %s hidden early start returns to a visible cue, including offset refinement", async source => {
  const visibility = vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
  const t = setup(); t.session.setChannel(STUDIO);
  t.session.receive(t.playingAt(-1500, { source })); await t.advance(0);
  const player = source === "UPLOAD" ? t.audio : t.video;
  player.emit("playing"); await t.advance(100);
  visibility.mockReturnValue("visible"); t.session.visibilityChanged(true);
  expect(t.session.store.getState().player).toBe("waiting");
  expect(player.positionMs()).toBeNull();
  expect(player.startMs).toBe(0);
  t.setOffset(-200); t.session.clockOffsetChanged();
  await t.advance(1400); expect(player.positionMs()).toBeNull();
  await t.advance(199); expect(player.positionMs()).toBeNull();
  await t.advance(1); expect(player.positionMs()).toBe(0);
  t.session.dispose(); visibility.mockRestore();
});

it.each(["UPLOAD", "SOUNDCLOUD"] as const)("R19: %s natural completion starts continuity before the estimated deadline", async source => {
  const keepAlive = vi.fn(); const base = setup();
  const t = setup({ audio: Object.assign(base.audio, { keepAlive }) });
  t.session.setChannel(STUDIO); t.session.receive(t.playingAt(0, { source, durationMs: 10000 })); await t.advance(0);
  const player = source === "UPLOAD" ? base.audio : t.video;
  player.emit("playing"); expect(keepAlive).toHaveBeenLastCalledWith(false);
  await t.advance(9750);
  player.emit("ended"); expect(keepAlive).toHaveBeenLastCalledWith(true);
  const before = t.requests.length; await t.advance(3000); expect(t.requests.length).toBe(before + 1);
  t.session.dispose(); base.session.dispose();
});

it("R19: drift realignment moves the actual completion deadline", async () => {
  const keepAlive = vi.fn(); let clock = () => 0;
  const audio = Object.assign(new FakePlayer(() => clock()), { keepAlive });
  const t = setup({ audio }); clock = t.now;
  t.session.setChannel(STUDIO); t.session.receive(t.playingAt(0, { source: "UPLOAD", durationMs: 10000 }));
  await t.advance(0); audio.emit("playing");
  await t.advance(100); t.setOffset(5000); t.session.clockOffsetChanged();
  await t.advance(4899); expect(keepAlive).toHaveBeenLastCalledWith(false);
  await t.advance(1); expect(keepAlive).toHaveBeenLastCalledWith(true);
  t.session.dispose();
});

describe("M10 recovery", () => {
  beforeEach(() => { t = setup(); session = t.session; session.setChannel(STUDIO); });
  it("starts overdue waiting immediately, once, at the timeline position", async () => {
    session.receive(t.playingAt(-1000));
    t.elapse(2000); // A frozen renderer did not execute the start timer.
    expect(session.store.getState().player).toBe("waiting");
    const before = t.video.calls.filter(c => c === "play").length;
    session.recover("focus"); session.recover("pageshow");
    expect(t.video.calls.filter(c => c === "play")).toHaveLength(before + 1);
    expect(t.video.startMs).toBe(1000);
  });
  it("keeps blocked behind the existing pill until a gesture and retries synchronously", () => {
    session.receive(t.playingAt(10000)); t.video.emit("blocked");
    const before = t.video.calls.length;
    session.recover("focus"); expect(t.video.calls).toHaveLength(before);
    session.recover("pointerdown"); expect(t.video.calls.at(-1)).toBe("play");
    expect(session.store.getState().player).toBe("loading");
  });
  it.each(["snippet", "unplayable"] as const)("never retries sticky %s", async event => {
    session.receive(t.playingAt(10000)); t.video.emit(event);
    await t.advance(10000); const before = t.video.calls.length;
    session.recover("focus"); expect(t.video.calls).toHaveLength(before);
  });
  it("retries transient failures with per-item exponential backoff with hidden elapsed time and no timer loop", async () => {
    vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
    session.receive(t.playingAt(10000)); t.video.emit("transient");
    session.recover("focus"); const count = () => t.video.calls.filter(c => c.startsWith("load ")).length;
    expect(count()).toBe(2); t.video.emit("transient");
    session.recover("focus"); await t.advance(1999); session.recover("focus"); expect(count()).toBe(2);
    await t.advance(1); session.recover("focus"); expect(count()).toBe(3); t.video.emit("transient");
    await t.advance(2000); session.recover("focus"); expect(count()).toBe(3);
    await t.advance(2000); session.recover("focus"); expect(count()).toBe(4);
    t.video.emit("transient");
    for (let tick = 0; tick < 60; tick++) await t.advance(1000);
    expect(count()).toBe(4);
    t.video.emit("playing"); t.video.emit("transient"); session.recover("focus"); expect(count()).toBe(5);
  });
  it("recovers old loading and equal-version states without re-applying them", async () => {
    const original = t.playingAt(10000); session.receive(original);
    session.recover("focus"); expect(t.video.calls.filter(c => c.startsWith("load "))).toHaveLength(1);
    await t.advance(4000);
    session.receive({ ...original, nowPlaying: { ...original.nowPlaying!, item: item({ title: "must not apply" }) } });
    expect(session.store.getState().state).toBe(original);
    expect(t.video.calls.filter(c => c.startsWith("load "))).toHaveLength(2);
    expect(t.video.startMs).toBe(14000);
    expect(recordClientEvent).toHaveBeenCalledWith("playback_recovered", expect.objectContaining({ reason: "equal-version", state: "loading" }));
  });
  it("recovers native interruptions and early ends but preserves actual hidden completion", async () => {
    session.receive(t.playingAt(10000, { source: "UPLOAD" })); await t.advance(0); t.audio.emit("playing");
    t.audio.emit("interrupted"); expect(session.store.getState().player).toBe("loading");
    await t.advance(0);
    expect(t.audio.calls.filter(c => c.startsWith("load "))).toHaveLength(2);
    t.audio.emit("playing"); t.audio.emit("ended"); expect(session.store.getState().player).toBe("loading");
    await t.advance(0);
    expect(t.audio.calls.filter(c => c.startsWith("load "))).toHaveLength(3);
    t.audio.emit("playing"); await t.advance(170000);
    const before = t.audio.calls.length; t.audio.emit("ended"); expect(t.audio.calls).toHaveLength(before);
  });
});

it("first pointerdown after blocked retries once and listeners detach on disposal", () => {
  const t = setup(); t.session.setChannel(STUDIO); t.session.receive(t.playingAt(1000)); t.video.emit("blocked");
  const before = t.video.calls.filter(c => c === "play").length;
  const button = document.createElement("button"); document.body.append(button);
  button.addEventListener("pointerdown", event => event.stopPropagation());
  button.dispatchEvent(new Event("pointerdown", { bubbles: true })); document.dispatchEvent(new Event("pointerdown"));
  button.remove();
  expect(t.video.calls.filter(c => c === "play")).toHaveLength(before + 1);
  t.session.dispose(); const after = t.video.calls.length;
  document.dispatchEvent(new Event("pointerdown")); expect(t.video.calls).toHaveLength(after);
});

it.each([404, 503])("HTTP %s media failure is sticky only for 4xx", async status => {
  const fetchMedia = vi.fn(async () => { throw { status }; });
  const t = setup({ fetchMedia }); t.session.setChannel(STUDIO);
  t.session.receive(t.playingAt(1000, { source: "UPLOAD" })); await t.advance(0);
  t.session.recover("focus"); await t.advance(0);
  expect(fetchMedia).toHaveBeenCalledTimes(status === 404 ? 1 : 2);
  t.session.dispose();
});

it("bounds permanent failure retries at thirty seconds and ignores recovery outside an audible item", async () => {
  const t = setup(); t.session.recover("focus"); t.session.setChannel(STUDIO);
  t.session.receive(t.playingAt(-1000)); t.session.recover("focus");
  expect(t.video.calls.filter(c => c === "play")).toHaveLength(0);
  await t.advance(1000);
  const count = () => t.video.calls.filter(c => c.startsWith("load ")).length;
  t.video.emit("transient"); t.session.recover("focus");
  for (const delay of [2000, 4000, 8000, 16000, 30000, 30000]) {
    t.video.emit("transient"); const before = count();
    await t.advance(delay - 1); t.session.recover("focus"); expect(count()).toBe(before);
    await t.advance(1); t.session.recover("focus"); expect(count()).toBe(before + 1);
  }
  t.session.setChannel(null); const before = count(); t.session.recover("focus"); expect(count()).toBe(before);
  t.session.dispose();
});
