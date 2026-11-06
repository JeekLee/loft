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
  onended: (() => void) | null = null;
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
    if (type === "ended") this.onended?.();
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
  vi.stubGlobal("URL", class extends URL { static override createObjectURL = vi.fn(() => "blob:silent"); static override revokeObjectURL = vi.fn(); });
});
afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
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
    expect(t.events).toEqual(["seeked"]);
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


describe("native transition lifecycle", () => {
  it("preloads the idle element and preserves the outgoing source through incoming play", async () => {
    const elements: FakeElement[] = [];
    const player = createAudioElementPlayer({ audio: {} as SharedAudio, createElement: () => {
      const el = new FakeElement(); elements.push(el); return el as unknown as HTMLAudioElement;
    } });
    player.load("a.mp3", 0); player.play(); await vi.advanceTimersByTimeAsync(0);
    player.prepareNext!("b.mp3");
    expect(elements).toHaveLength(2);
    expect(elements[1]!.src).toBe("b.mp3");
    expect(elements[0]!.pause).not.toHaveBeenCalled();
    player.load("b.mp3", 0, true); player.play(); await vi.advanceTimersByTimeAsync(0);
    expect(elements[0]!.pause).not.toHaveBeenCalled();
    expect(elements[1]!.play).toHaveBeenCalledOnce();
    elements[0]!.dispatch("ended");
    player.prepareNext!("c.mp3");
    expect(elements).toHaveLength(2);
    expect(elements[0]!.src).toBe("c.mp3");
    player.dispose();
  });
  it("plays real silent samples through native output and stops on demand/dispose", async () => {
    const elements: FakeElement[] = [];
    const player = createAudioElementPlayer({ audio: {} as SharedAudio, createElement: () => {
      const el = new FakeElement(); elements.push(el); return el as unknown as HTMLAudioElement;
    } });
    player.keepAlive!(true); await vi.advanceTimersByTimeAsync(0);
    expect(elements[0]!.src).toBe("blob:silent");
    expect(elements[0]!.muted).toBe(false);
    expect(elements[0]!.volume).toBe(1);
    expect(elements[0]!.play).toHaveBeenCalledOnce();
    player.keepAlive!(false); expect(elements[0]!.paused).toBe(true);
    player.keepAlive!(true); player.dispose(); expect(elements[0]!.paused).toBe(true);
  });
});


it("replaces a refreshed URL only after the new native element plays", async () => {
  const elements: FakeElement[] = [];
  const player = createAudioElementPlayer({ audio: {} as SharedAudio, createElement: () => {
    const el = new FakeElement(); elements.push(el); return el as unknown as HTMLAudioElement;
  } });
  player.load("a.mp3?old", 1000); player.play(); await vi.advanceTimersByTimeAsync(0);
  let finish: () => void = () => {};
  player.load("a.mp3?fresh", 2000);
  elements[1]!.playResult = new Promise<void>(resolve => { finish = resolve; });
  player.play(); expect(elements[0]!.pause).not.toHaveBeenCalled();
  finish(); await vi.advanceTimersByTimeAsync(0);
  expect(elements[0]!.pause).toHaveBeenCalledOnce();
  expect(elements[1]!.currentTime).toBe(2);
  player.dispose();
});


it("reports natural completion and ignores an ended callback captured for an old source", async () => {
  const t = setup(); t.player.load("first.mp3", 0); t.player.play(); await vi.advanceTimersByTimeAsync(0);
  const old = t.element.onended!;
  t.player.load("next.mp3", 0); old();
  expect(t.events).not.toContain("ended");
  t.element.dispatch("ended"); expect(t.events.filter(e => e === "ended")).toHaveLength(1);
  const stopped = t.element.onended!; t.player.stop(); stopped();
  expect(t.events.filter(e => e === "ended")).toHaveLength(1); t.player.dispose();
});

it("pauses and cues a native source without unloading it, then resumes that same element", async () => {
  const t = setup("element"); t.player.load("early.mp3", 0); t.player.play(); await vi.advanceTimersByTimeAsync(0);
  t.element.currentTime = .1;
  t.player.pause!(); t.player.seek(0);
  expect(t.element.paused).toBe(true); expect(t.element.src).toBe("early.mp3");
  expect(t.player.positionMs()).toBeNull();
  t.player.play(); await vi.advanceTimersByTimeAsync(0);
  expect(t.player.positionMs()).toBe(0); expect(t.element.paused).toBe(false); t.player.dispose();
});


it("reports only unrequested native pause/stalled and prolonged waiting, clearing waits on progress", async () => {
  const t = setup("element"); t.player.load("a.mp3", 0); t.player.play(); await vi.advanceTimersByTimeAsync(0);
  t.element.paused = true; t.element.dispatch("pause"); expect(t.events.at(-1)).toBe("interrupted");
  t.element.dispatch("stalled"); expect(t.events.filter(e => e === "interrupted")).toHaveLength(2);
  t.element.dispatch("waiting"); await vi.advanceTimersByTimeAsync(2999);
  expect(t.events.filter(e => e === "interrupted")).toHaveLength(2);
  t.element.dispatch("playing"); await vi.advanceTimersByTimeAsync(1);
  expect(t.events.filter(e => e === "interrupted")).toHaveLength(2);
  t.element.dispatch("waiting"); await vi.advanceTimersByTimeAsync(3000);
  expect(t.events.filter(e => e === "interrupted")).toHaveLength(3);
  t.player.pause!(); t.element.dispatch("pause"); t.player.stop(); t.element.dispatch("stalled");
  expect(t.events.filter(e => e === "interrupted")).toHaveLength(3); t.player.dispose();
});

it("transfers explicit ownership before another native source pauses the old source", async () => {
  const elements: FakeElement[] = [];
  let audible: FakeElement | null = null;
  const player = createAudioElementPlayer({ audio: {} as SharedAudio, createElement: () => {
    const el = new FakeElement();
    el.play.mockImplementation(async () => {
      if (audible && audible !== el && !audible.paused) { audible.paused = true; audible.dispatch("pause"); }
      audible = el; el.paused = false;
    });
    elements.push(el); return el as unknown as HTMLAudioElement;
  } });
  const events: PlayerEvent[] = []; player.onEvent(e => events.push(e));
  player.load("first.mp3", 0); player.play(); await vi.advanceTimersByTimeAsync(0);
  player.keepAlive!(true); await vi.advanceTimersByTimeAsync(0);
  expect(events).not.toContain("interrupted");
  player.load("second.mp3", 0, true); player.play(); await vi.advanceTimersByTimeAsync(0);
  expect(events).not.toContain("interrupted");
  // A delayed pause notification from the outgoing slot is still owned by that slot.
  elements[0]!.dispatch("pause"); expect(events).not.toContain("interrupted");
  const current = elements.find(el => el.src === "second.mp3")!;
  current.paused = true; current.dispatch("pause"); expect(events.at(-1)).toBe("interrupted");
  player.dispose();
});
