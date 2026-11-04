import { describe, expect, it } from "vitest";
import { createStore } from "zustand/vanilla";

import { createSpeakingRings, ringStyle, type SpeakingState } from "./speaking-rings";

const state = (over: Partial<SpeakingState> = {}): SpeakingState => ({ participants: {}, subscribed: [], ...over });

describe("ringStyle", () => {
  it("is nothing while silent; grows and brightens with the level (clamped)", () => {
    expect(ringStyle({ speaking: false, level: 0.9 })).toBeNull();
    const quiet = ringStyle({ speaking: true, level: 0 })!;
    const loud = ringStyle({ speaking: true, level: 1 })!;
    expect(quiet.scale).toBe(1);
    expect(loud.scale).toBeGreaterThan(quiet.scale);
    expect(loud.alpha).toBeGreaterThan(quiet.alpha);
    expect(ringStyle({ speaking: true, level: 7 })).toEqual(loud);
    expect(ringStyle({ speaking: true, level: -1 })).toEqual(quiet);
  });
});

describe("createSpeakingRings", () => {
  it("follows the voice store by subscription: me and people I hear only (R10)", () => {
    const store = createStore<SpeakingState>()(() => state());
    const rings = createSpeakingRings(store, () => "me");
    expect(rings.ring("me")).toBeNull();
    store.setState({
      subscribed: ["sol"],
      participants: {
        me: { speaking: true, level: 0.5 },
        sol: { speaking: true, level: 0.2 },
        far: { speaking: true, level: 0.8 },
      },
    });
    expect(rings.ring("me")).toEqual(ringStyle({ speaking: true, level: 0.5 }));
    expect(rings.ring("sol")).toEqual(ringStyle({ speaking: true, level: 0.2 }));
    // A speaking flag for someone I am not subscribed to never draws (defence in depth; the store already hides it).
    expect(rings.ring("far")).toBeNull();
    store.setState({ subscribed: [] });
    expect(rings.ring("sol")).toBeNull();
  });

  it("stops following after dispose; no store means no rings", () => {
    const store = createStore<SpeakingState>()(() => state());
    const rings = createSpeakingRings(store, () => "me");
    rings.dispose();
    store.setState({ participants: { me: { speaking: true, level: 1 } } });
    expect(rings.ring("me")).toBeNull();
    expect(createSpeakingRings(null, () => "me").ring("me")).toBeNull();
  });
});
