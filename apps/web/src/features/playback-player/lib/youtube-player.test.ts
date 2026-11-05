// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { createPlaybackSession, type AudioTrackPlayer, type PlayerEvent } from "@/entities/playback";

import { loadYouTubeApi, resetYouTubeApiForTests, YOUTUBE_API_SRC } from "./youtube-api";
import { BLOCKED_AFTER_MS, createYouTubePlayer, UNPLAYABLE_ERRORS, YOUTUBE_HOST } from "./youtube-player";

type Options = {
  host: string;
  playerVars: Record<string, number>;
  events: {
    onReady: () => void;
    onStateChange: (e: { data: number }) => void;
    onError: (e: { data: number }) => void;
  };
};

/** The fake `YT` global (plan P7: test with a fake YT). */
class FakeYTPlayer {
  static instances: FakeYTPlayer[] = [];
  calls: string[] = [];
  state = -1;
  time = 0;
  playingAt = 0;
  constructor(
    public readonly element: HTMLElement,
    public readonly options: Options,
  ) {
    FakeYTPlayer.instances.push(this);
  }
  cueVideoById(arg: { videoId: string; startSeconds: number }) {
    this.calls.push(`cue ${arg.videoId} ${arg.startSeconds}`);
    this.state = 5;
    this.time = arg.startSeconds;
  }
  playVideo() {
    this.calls.push("play");
  }
  seekTo(seconds: number, allowSeekAhead: boolean) {
    this.calls.push(`seek ${seconds} ${allowSeekAhead}`);
    this.time = seconds;
    this.playingAt = Date.now();
  }
  getCurrentTime() {
    return this.time + (this.state === 1 ? (Date.now() - this.playingAt) / 1000 : 0);
  }
  getPlayerState() {
    return this.state;
  }
  setVolume(v: number) {
    this.calls.push(`volume ${v}`);
  }
  stopVideo() {
    this.calls.push("stop");
  }
  destroy() {
    this.calls.push("destroy");
  }
  ready() {
    this.options.events.onReady();
  }
  change(state: number) {
    this.time = this.getCurrentTime();
    this.playingAt = Date.now();
    this.state = state;
    this.options.events.onStateChange({ data: state });
  }
  error(code: number) {
    this.options.events.onError({ data: code });
  }
}

const w = window as unknown as { YT?: unknown; onYouTubeIframeAPIReady?: () => void };

beforeEach(() => {
  vi.useFakeTimers();
  FakeYTPlayer.instances = [];
  w.YT = { Player: FakeYTPlayer };
});
afterEach(() => {
  vi.useRealTimers();
  delete w.YT;
  delete w.onYouTubeIframeAPIReady;
  resetYouTubeApiForTests();
  document.head.innerHTML = "";
  document.body.innerHTML = "";
});

async function mounted() {
  const player = createYouTubePlayer();
  const events: PlayerEvent[] = [];
  player.onEvent((e) => events.push(e));
  const container = document.createElement("div");
  document.body.append(container);
  player.mount(container);
  await vi.advanceTimersByTimeAsync(0);
  const yt = FakeYTPlayer.instances[0]!;
  return { player, events, container, yt };
}

describe("loadYouTubeApi", () => {
  it("uses an already loaded YT global", async () => {
    await expect(loadYouTubeApi()).resolves.toMatchObject({ Player: FakeYTPlayer });
    expect(document.querySelector("script")).toBeNull();
  });

  it("adds the IFrame API script once and resolves on onYouTubeIframeAPIReady", async () => {
    delete w.YT;
    const first = loadYouTubeApi();
    const second = loadYouTubeApi();
    expect(first).toBe(second);
    const scripts = document.querySelectorAll("script");
    expect(scripts).toHaveLength(1);
    expect(scripts[0]?.src).toBe(YOUTUBE_API_SRC);
    expect(YOUTUBE_API_SRC).toBe("https://www.youtube.com/iframe_api");
    w.YT = { Player: FakeYTPlayer };
    w.onYouTubeIframeAPIReady?.();
    await expect(first).resolves.toMatchObject({ Player: FakeYTPlayer });
  });
});

describe("YouTube player adapter (plan P7)", () => {
  it("renders into the panel's container with the nocookie host and no controls", async () => {
    const { container, yt } = await mounted();
    expect(container.contains(yt.element)).toBe(true);
    expect(yt.options.host).toBe(YOUTUBE_HOST);
    expect(YOUTUBE_HOST).toBe("https://www.youtube-nocookie.com");
    expect(yt.options.playerVars).toEqual({ controls: 0, disablekb: 1, fs: 0, rel: 0, iv_load_policy: 3, playsinline: 1 });
  });

  it("cues at the start position once ready, then plays", async () => {
    const { player, yt, events } = await mounted();
    player.load("dQw4w9WgXcQ", 90_000);
    player.play();
    expect(yt.calls).toEqual([]);
    yt.ready();
    expect(yt.calls).toEqual(["volume 100", "cue dQw4w9WgXcQ 90", "play"]);
    yt.change(1);
    expect(events).toEqual(["playing"]);
  });

  it("a load before the panel mounted is played when it mounts", async () => {
    const player = createYouTubePlayer();
    player.load("abcdefghijk", 0);
    player.play();
    player.mount(document.createElement("div"));
    await vi.advanceTimersByTimeAsync(0);
    const yt = FakeYTPlayer.instances[0]!;
    yt.ready();
    expect(yt.calls).toEqual(["volume 100", "cue abcdefghijk 0", "play"]);
  });

  it("seeks, reports the position while playing and maps volume to 0..100", async () => {
    const { player, yt } = await mounted();
    yt.ready();
    player.load("abcdefghijk", 0);
    player.play();
    expect(player.positionMs()).toBeNull();
    yt.time = 12.5;
    yt.change(1);
    expect(player.positionMs()).toBe(12_500);
    player.seek(30_000);
    player.setVolume(0.3);
    expect(yt.calls.slice(-2)).toEqual(["seek 30 true", "volume 30"]);
  });

  it("reports blocked when playback has not started 1.5 s after play()", async () => {
    const { player, yt, events } = await mounted();
    yt.ready();
    player.load("abcdefghijk", 0);
    player.play();
    expect(BLOCKED_AFTER_MS).toBe(1500);
    await vi.advanceTimersByTimeAsync(1499);
    expect(events).toEqual([]);
    await vi.advanceTimersByTimeAsync(1);
    expect(events).toEqual(["blocked"]);
    // The 소리 켜기 click calls play() inside the gesture.
    player.play();
    yt.change(1);
    expect(events).toEqual(["blocked", "playing"]);
  });

  it("does not report blocked when it started in time", async () => {
    const { player, yt, events } = await mounted();
    yt.ready();
    player.load("abcdefghijk", 0);
    player.play();
    yt.change(1);
    await vi.advanceTimersByTimeAsync(5000);
    expect(events).toEqual(["playing"]);
  });

  it("reports an outside pause so the session can resume at the timeline", async () => {
    const { player, yt, events } = await mounted();
    yt.ready();
    player.load("abcdefghijk", 0);
    player.play();
    yt.change(1);
    yt.calls = [];
    yt.change(2);
    expect(events).toEqual(["playing", "interrupted"]);
    expect(yt.calls).toEqual([]);
  });

  it("after a false blocked (slow buffering) it plays by itself and still resumes an outside pause (review M6)", async () => {
    const { player, yt, events } = await mounted();
    yt.ready();
    player.load("abcdefghijk", 0);
    player.play();
    await vi.advanceTimersByTimeAsync(BLOCKED_AFTER_MS);
    expect(events).toEqual(["blocked"]);
    yt.change(1);
    yt.calls = [];
    yt.change(2);
    expect(events).toEqual(["blocked", "playing", "interrupted"]);
  });

  it.each([2, 5, 100, 101, 150])("error %i → unplayable (no client-side skip)", async (code) => {
    const { player, yt, events } = await mounted();
    yt.ready();
    player.load("abcdefghijk", 0);
    player.play();
    yt.error(code);
    expect(events).toEqual(["unplayable"]);
    await vi.advanceTimersByTimeAsync(5000);
    expect(events).toEqual(["unplayable"]);
    expect(UNPLAYABLE_ERRORS).toContain(code);
  });

  it("stop() stops the video and cancels a pending blocked check", async () => {
    const { player, yt, events } = await mounted();
    yt.ready();
    player.load("abcdefghijk", 0);
    player.play();
    player.stop();
    await vi.advanceTimersByTimeAsync(5000);
    expect(yt.calls.at(-1)).toBe("stop");
    expect(events).toEqual([]);
  });

  it("unmounting destroys the player; mounting again creates a new one", async () => {
    const { player, yt } = await mounted();
    player.mount(null);
    expect(yt.calls).toContain("destroy");
    player.mount(document.createElement("div"));
    await vi.advanceTimersByTimeAsync(0);
    expect(FakeYTPlayer.instances).toHaveLength(2);
  });
});


describe.each(["hall", "studio:public-1"])("shared YouTube timeline guard (%s)", (channel) => {
  async function running() {
    const { player, yt } = await mounted();
    const session = createPlaybackSession({
      now: () => Date.now(), clockOffset: () => 0, video: player,
      audio: { ...player, analyser: () => null } as AudioTrackPlayer,
      fetchMedia: vi.fn(), requestPlayback: vi.fn(),
      unlock: { report: vi.fn(), clear: vi.fn() }, storage: null,
    });
    yt.ready();
    session.setChannel(channel);
    session.receive({ channelId: channel, version: 1n, listenerDelayMs: 500, upcoming: [], nowPlaying: {
      startedAtServerMs: Date.now() - 10_500, delayMs: 500,
      item: { itemId: "guard", source: "YOUTUBE", sourceRef: "abcdefghijk", title: "song", durationMs: 60_000,
        addedBy: { userId: "a", name: "A" }, perform: false, lyrics: "NONE", hasCover: false, thumbnailUrl: null },
    } });
    yt.change(1);
    yt.calls = [];
    return { player, yt, session };
  }

  it("a user pause immediately seeks to the timeline and resumes", async () => {
    const { yt, session } = await running();
    yt.time = 3;
    yt.change(2);
    expect(yt.calls).toEqual(["seek 10 true", "play"]);
    yt.change(1);
    expect(yt.getCurrentTime()).toBe(10);
    session.dispose();
  });

  it.each([3, 1])("a user seek with state %s immediately restores the timeline", async (state) => {
    const { yt, session } = await running();
    yt.time = 40;
    yt.change(state);
    expect(yt.calls).toEqual(["seek 10 true", "play"]);
    yt.change(1);
    expect(Math.abs(yt.getCurrentTime() * 1000 - 10_000)).toBeLessThanOrEqual(200);
    session.dispose();
  });

  it("a seek without any state callback is corrected by the bounded position check", async () => {
    const { yt, session } = await running();
    yt.time = 40;
    await vi.advanceTimersByTimeAsync(250);
    expect(yt.calls).toEqual(["seek 10.25 true", "play"]);
    session.dispose();
  });

  it("does not repeatedly seek while our own correction is still buffering", async () => {
    const { yt, session, player } = await running();
    player.seek(10_000);
    yt.change(3);
    await vi.advanceTimersByTimeAsync(4000);
    expect(yt.calls).toEqual(["seek 10 true"]);
    yt.change(1);
    expect(yt.calls).toEqual(["seek 10 true", "seek 14 true", "play"]);
    session.dispose();
  });

  it("a pause during an own seek cannot remain suppressed after the settle deadline", async () => {
    const { yt, session, player } = await running();
    player.seek(10_000);
    yt.change(2);
    await vi.advanceTimersByTimeAsync(3000);
    expect(yt.calls).toContain("seek 13 true");
    expect(yt.calls).toContain("play");
    session.dispose();
  });

  it("our own seek's buffering/playing callbacks do not start a guard loop, and stop stays stopped", async () => {
    const { yt, session, player } = await running();
    player.seek(10_000);
    yt.change(3);
    yt.change(2);
    yt.change(1);
    await vi.advanceTimersByTimeAsync(100);
    expect(yt.calls).toEqual(["seek 10 true"]);
    session.setChannel(null);
    yt.calls = [];
    yt.change(2);
    yt.change(1);
    await vi.advanceTimersByTimeAsync(3000);
    expect(yt.calls).toEqual([]);
    session.dispose();
  });
});
