// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import type { PlayerEvent } from "@/entities/playback";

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
  constructor(
    public readonly element: HTMLElement,
    public readonly options: Options,
  ) {
    FakeYTPlayer.instances.push(this);
  }
  cueVideoById(arg: { videoId: string; startSeconds: number }) {
    this.calls.push(`cue ${arg.videoId} ${arg.startSeconds}`);
    this.state = 5;
  }
  playVideo() {
    this.calls.push("play");
  }
  seekTo(seconds: number, allowSeekAhead: boolean) {
    this.calls.push(`seek ${seconds} ${allowSeekAhead}`);
  }
  getCurrentTime() {
    return this.time;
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
    expect(yt.options.playerVars).toEqual({ controls: 0, disablekb: 1, playsinline: 1, rel: 0 });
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

  it("resumes after an outside pause while it should be playing", async () => {
    const { player, yt } = await mounted();
    yt.ready();
    player.load("abcdefghijk", 0);
    player.play();
    yt.change(1);
    yt.calls = [];
    yt.change(2);
    expect(yt.calls).toEqual(["play"]);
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
    expect(yt.calls).toEqual(["play"]);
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
