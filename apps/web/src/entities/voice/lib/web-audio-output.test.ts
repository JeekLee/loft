import { describe, expect, it, vi } from "vitest";

import { createWebAudioOutput } from "./web-audio-output";

function fakeContext(state: AudioContextState = "suspended") {
  const node = () => {
    const n = { connect: vi.fn((next: unknown) => next), disconnect: vi.fn() };
    return n;
  };
  const listeners = new Set<() => void>();
  const ctx = {
    state,
    currentTime: 1,
    destination: { id: "destination" },
    sources: [] as { stream: MediaStream; node: ReturnType<typeof node> }[],
    gains: [] as { gain: { value: number; setTargetAtTime: ReturnType<typeof vi.fn> } }[],
    createMediaStreamSource(stream: MediaStream) {
      const n = node();
      ctx.sources.push({ stream, node: n });
      return n;
    },
    createGain() {
      const g = { ...node(), gain: { value: 1, setTargetAtTime: vi.fn() } };
      ctx.gains.push(g);
      return g;
    },
    createAnalyser() {
      return {
        ...node(),
        fftSize: 0,
        getFloatTimeDomainData: (buffer: Float32Array) => buffer.fill(0.5),
      };
    },
    addEventListener: (_: string, l: () => void) => listeners.add(l),
    removeEventListener: (_: string, l: () => void) => listeners.delete(l),
    resume: vi.fn(async () => {
      ctx.state = "running";
      listeners.forEach((l) => l());
    }),
    close: vi.fn(async () => {}),
  };
  return ctx;
}

class FakeMediaStream {
  constructor(readonly tracks: MediaStreamTrack[]) {}
}

function setup(analysers = true) {
  vi.stubGlobal("MediaStream", FakeMediaStream);
  const ctx = fakeContext();
  const elements: { muted: boolean; srcObject: unknown; play: () => Promise<void> }[] = [];
  const output = createWebAudioOutput({
    analysers,
    createContext: () => ctx as unknown as AudioContext,
    createElement: () => {
      const element = { muted: false, srcObject: null as unknown, play: vi.fn(async () => {}) };
      elements.push(element);
      return element as unknown as HTMLAudioElement;
    },
  });
  return { ctx, output, elements };
}

const track = (id: string) => ({ id }) as MediaStreamTrack;

describe("createWebAudioOutput", () => {
  it("routes the original track through a gain node in one shared context, starting silent", () => {
    const { ctx, output, elements } = setup();
    const a = track("a");
    output.attach("a", a);
    output.attach("b", track("b"));
    expect(ctx.sources).toHaveLength(2);
    expect((ctx.sources[0]?.stream as unknown as FakeMediaStream).tracks[0]).toBe(a);
    expect(ctx.gains[0]?.gain.value).toBe(0);
    expect(elements[0]).toMatchObject({ muted: true });
  });

  it("ramps the gain and disconnects on detach", () => {
    const { ctx, output, elements } = setup();
    output.attach("a", track("a"));
    output.setGain("a", 0.4);
    expect(ctx.gains[0]?.gain.setTargetAtTime).toHaveBeenCalledWith(0.4, 1, 0.05);
    output.detach("a");
    expect(ctx.sources[0]?.node.disconnect).toHaveBeenCalled();
    expect(elements[0]?.srcObject).toBeNull();
    expect(output.rms("a")).toBeNull();
  });

  it("reports received RMS only with analysers on", () => {
    const on = setup(true);
    on.output.attach("a", track("a"));
    expect(on.output.rms("a")).toBeCloseTo(0.5);
    const off = setup(false);
    off.output.attach("a", track("a"));
    expect(off.output.rms("a")).toBeNull();
  });

  it("can play until a context exists, then follows its state; resume() starts it", async () => {
    const { output } = setup();
    const changes = vi.fn();
    output.onPlaybackChange(changes);
    expect(output.canPlayback()).toBe(true);
    output.attach("a", track("a"));
    expect(output.canPlayback()).toBe(false);
    await output.resume();
    expect(output.canPlayback()).toBe(true);
    expect(changes).toHaveBeenCalled();
  });

  it("uses an injected shared context (M5 R13: one 48 kHz context) and never closes it", () => {
    vi.stubGlobal("MediaStream", FakeMediaStream);
    const ctx = fakeContext();
    const shared = vi.fn(() => ctx as unknown as AudioContext);
    const output = createWebAudioOutput({
      analysers: false,
      sharedContext: shared,
      createElement: () => ({ muted: false, srcObject: null, play: vi.fn(async () => {}) }) as unknown as HTMLAudioElement,
    });
    output.attach("a", track("a"));
    expect(shared).toHaveBeenCalled();
    expect(ctx.createGain).toBeDefined();
    output.dispose();
    expect(ctx.close).not.toHaveBeenCalled();
  });

  it("closes the context on dispose", () => {
    const { ctx, output } = setup();
    output.attach("a", track("a"));
    output.dispose();
    expect(ctx.close).toHaveBeenCalled();
  });
});

 it("routes voice gains to the injected master destination (TD-028)", () => {
  vi.stubGlobal("MediaStream", FakeMediaStream);
  const ctx = fakeContext();
  const master = { id: "master" } as unknown as AudioNode;
  const output = createWebAudioOutput({
    analysers: false,
    sharedContext: () => ctx as unknown as AudioContext,
    destination: () => master,
    createElement: () => ({ play: async () => {} }) as unknown as HTMLAudioElement,
  });
  output.attach("a", track("a"));
  expect(ctx.gains[0]).toHaveProperty("connect");
  expect((ctx.gains[0] as unknown as { connect: ReturnType<typeof vi.fn> }).connect).toHaveBeenCalledWith(master);
  output.dispose();
});
