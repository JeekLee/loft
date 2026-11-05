import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import type { PlayerEvent } from "@/entities/playback";
import type { SharedAudio } from "@/shared/lib/audio";

import { createAudioElementPlayer } from "./audio-element-player";

class FakeNode {
  connected: unknown[] = [];
  gain = { value: 1 };
  connect(node: unknown) {
    this.connected.push(node);
    return node;
  }
  disconnect() {
    this.connected = [];
  }
}

class FakeElement {
  src = "";
  crossOrigin: string | null = null;
  preload = "";
  volume = 1;
  muted = false;
  setAttribute = vi.fn();
  currentTime = 0;
  paused = true;
  playResult: Promise<void> = Promise.resolve();
  private listeners = new Map<string, (() => void)[]>();
  play = vi.fn(() => {
    this.paused = false;
    return this.playResult.catch((error: unknown) => {
      this.paused = true;
      throw error;
    });
  });
  pause = vi.fn(() => {
    this.paused = true;
  });
  load = vi.fn();
  removeAttribute = vi.fn((name: string) => {
    if (name === "src") this.src = "";
  });
  addEventListener(type: string, listener: () => void) {
    this.listeners.set(type, [...(this.listeners.get(type) ?? []), listener]);
  }
  dispatch(type: string) {
    this.listeners.get(type)?.forEach((l) => l());
  }
}

function setup(output: "element" | "shared-context" = "shared-context") {
  let running = false;
  const element = new FakeElement();
  const source = new FakeNode();
  const gain = new FakeNode();
  const analyser = new FakeNode();
  const master = new FakeNode();
  const context = {
    createMediaElementSource: vi.fn(() => source),
    createGain: vi.fn(() => gain),
    createAnalyser: vi.fn(() => analyser),
  };
  const resume = vi.fn(async () => {
    running = true;
  });
  const audio: SharedAudio = {
    context: () => context as unknown as AudioContext,
    master: () => master as unknown as GainNode,
    isRunning: () => running,
    resume,
  };
  const player = createAudioElementPlayer({ audio, output, createElement: () => element as unknown as HTMLAudioElement });
  const events: PlayerEvent[] = [];
  player.onEvent((e) => events.push(e));
  return {
    player,
    element,
    source,
    gain,
    analyser,
    master,
    context,
    resume,
    events,
    setRunning: (v: boolean) => {
      running = v;
    },
  };
}

beforeEach(() => {
  vi.useFakeTimers();
});
afterEach(() => {
  vi.useRealTimers();
});

describe("<audio> player into the shared AudioContext (ruling R13)", () => {
  it("routes <audio> → MediaElementSource → gain → master once, with an analyser tap and CORS on", () => {
    const t = setup();
    t.player.load("https://media.test/a.mp3", 0);
    t.player.load("https://media.test/b.mp3", 0);
    expect(t.context.createMediaElementSource).toHaveBeenCalledTimes(1);
    expect(t.source.connected).toEqual([t.gain, t.analyser]);
    expect(t.gain.connected).toEqual([t.master]);
    expect(t.element.crossOrigin).toBe("anonymous");
    expect(t.player.analyser()).toBe(t.analyser);
  });

  it("loads at the start position and plays, resuming the context inside the call", async () => {
    const t = setup();
    t.player.load("https://media.test/a.mp3", 90_000);
    expect(t.element.src).toBe("https://media.test/a.mp3");
    expect(t.element.currentTime).toBe(90);
    t.player.play();
    expect(t.resume).toHaveBeenCalledTimes(1);
    expect(t.element.play).toHaveBeenCalledTimes(1);
    await vi.advanceTimersByTimeAsync(0);
    expect(t.events).toEqual(["playing"]);
    t.element.currentTime = 91.25;
    expect(t.player.positionMs()).toBe(91_250);
  });

  it("is blocked when the browser refuses play() (NotAllowedError)", async () => {
    const t = setup();
    t.element.playResult = Promise.reject(new DOMException("no gesture", "NotAllowedError"));
    t.player.load("https://media.test/a.mp3", 0);
    t.player.play();
    await vi.advanceTimersByTimeAsync(0);
    expect(t.events).toEqual(["blocked"]);
    expect(t.player.positionMs()).toBeNull();
  });

  it("is blocked when the element plays but the shared context stays suspended (silent output)", async () => {
    const t = setup();
    t.resume.mockImplementation(async () => {});
    t.player.load("https://media.test/a.mp3", 0);
    t.player.play();
    await vi.advanceTimersByTimeAsync(0);
    expect(t.events).toEqual(["blocked"]);
  });

  it("a load that interrupts play() (AbortError) is not an error", async () => {
    const t = setup();
    t.element.playResult = Promise.reject(new DOMException("interrupted", "AbortError"));
    t.player.load("https://media.test/a.mp3", 0);
    t.player.play();
    await vi.advanceTimersByTimeAsync(0);
    expect(t.events).toEqual([]);
  });

  it("a media error is unplayable", () => {
    const t = setup();
    t.player.load("https://media.test/a.mp3", 0);
    t.element.dispatch("error");
    expect(t.events).toEqual(["unplayable"]);
  });

  it("volume goes on the gain node (set before the graph exists, too)", () => {
    const t = setup();
    t.player.setVolume(0.3);
    t.player.load("https://media.test/a.mp3", 0);
    expect(t.gain.gain.value).toBe(0.3);
    t.player.setVolume(0.8);
    expect(t.gain.gain.value).toBe(0.8);
  });

  it("seek sets currentTime; stop pauses and unloads without an error event", () => {
    const t = setup();
    t.player.load("https://media.test/a.mp3", 0);
    t.player.seek(42_000);
    expect(t.element.currentTime).toBe(42);
    t.player.stop();
    expect(t.element.pause).toHaveBeenCalled();
    expect(t.element.src).toBe("");
    t.element.dispatch("error");
    expect(t.events).toEqual([]);
  });
});

describe("normal mp3 background output", () => {
  it("never creates a MediaElementSource and uses element volume/mute, even before load", async () => {
    const t = setup("element");
    t.player.setVolume(0.3);
    t.player.load("a.mp3", 0);
    expect(t.context.createMediaElementSource).not.toHaveBeenCalled();
    expect(t.element.volume).toBe(0.3);
    expect(t.element.preload).toBe("auto");
    expect(t.element.setAttribute).toHaveBeenCalledWith("playsinline", "");
    t.player.setVolume(0);
    expect(t.element.muted).toBe(true);
    t.player.setVolume(0.8);
    expect(t.element.volume).toBe(0.8);
    expect(t.element.muted).toBe(false);
    t.player.play();
    await vi.advanceTimersByTimeAsync(0);
    expect(t.resume).not.toHaveBeenCalled();
    expect(t.events).toEqual(["playing"]);
    expect(t.player.analyser()).toBeNull();
  });
});
