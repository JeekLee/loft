// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { cleanup, render } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { type PlaybackSession, usePlayback } from "@/entities/playback";

import { Providers } from "./providers";

const flags = vi.hoisted(() => ({ playback: false }));
vi.mock("@/shared/config/features", () => ({
  features: {
    studios: true,
    voice: false,
    get playback() {
      return flags.playback;
    },
  },
}));

afterEach(() => {
  cleanup();
  delete (window as { __loftPlayback?: unknown }).__loftPlayback;
});

function renderProviders() {
  let seen: PlaybackSession | null | undefined;
  function Probe() {
    seen = usePlayback();
    return null;
  }
  vi.spyOn(globalThis, "fetch").mockResolvedValue(new Response(null, { status: 401 }));
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <Providers queryClient={queryClient} createRealtimeClient={null}>
      <Probe />
    </Providers>,
  );
  return { playback: () => seen };
}

describe("VITE_FEATURE_PLAYBACK (ruling R16)", () => {
  it("off: no playback session, no SoundCloud script, no test hook", () => {
    flags.playback = false;
    const { playback } = renderProviders();
    expect(playback()).toBeNull();
    expect(document.querySelector('script[src*="soundcloud"]')).toBeNull();
    expect("__loftPlayback" in window).toBe(false);
  });

  it("on: an idle session (nothing loads until a song plays) with the test hook outside production", () => {
    flags.playback = true;
    const { playback } = renderProviders();
    expect(playback()).not.toBeNull();
    expect(playback()?.store.getState()).toMatchObject({ channelId: null, player: "idle" });
    expect(document.querySelector('script[src*="soundcloud"]')).toBeNull();
    const hook = (window as { __loftPlayback?: { channelId(): string | null; positionMs(): number | null } }).__loftPlayback;
    expect(hook?.channelId()).toBeNull();
    expect(hook?.positionMs()).toBeNull();
  });
});
