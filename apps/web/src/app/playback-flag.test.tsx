// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { cleanup, render } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { type PlaybackSession, usePlayback } from "@/entities/playback";

import { Providers } from "./providers";

vi.mock("@/shared/config/features", () => ({
  features: {
    voice: false,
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

describe("playback session", () => {

  it("an idle session (nothing loads until a song plays) with the test hook outside production", () => {
    const { playback } = renderProviders();
    expect(playback()).not.toBeNull();
    expect(playback()?.store.getState()).toMatchObject({ channelId: null, player: "idle" });
    expect(document.querySelector('script[src*="soundcloud"]')).toBeNull();
    const hook = (window as { __loftPlayback?: { channelId(): string | null; positionMs(): number | null } }).__loftPlayback;
    expect(hook?.channelId()).toBeNull();
    expect(hook?.positionMs()).toBeNull();
  });
});
