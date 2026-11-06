// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { cleanup, render } from "@testing-library/react";
import { beforeEach, afterEach, describe, expect, it, vi } from "vitest";
import { stubChromiumCapabilities } from "@/shared/lib/browser-support.fixture";

import { useVoice, type Voice } from "@/entities/voice";

import { Providers } from "./providers";

beforeEach(stubChromiumCapabilities);

const flags = vi.hoisted(() => ({ voice: false }));
vi.mock("@/shared/config/features", () => ({
  features: {
    studios: true,
    get voice() {
      return flags.voice;
    },
  },
}));

afterEach(() => {
  cleanup();
  delete (window as { __loftVoice?: unknown }).__loftVoice;
});

function renderProviders() {
  let seen: Voice | null | undefined;
  function Probe() {
    seen = useVoice();
    return null;
  }
  const fetchSpy = vi.spyOn(globalThis, "fetch").mockResolvedValue(new Response(null, { status: 401 }));
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <Providers queryClient={queryClient} createRealtimeClient={null}>
      <Probe />
    </Providers>,
  );
  const tokenFetches = () =>
    fetchSpy.mock.calls.filter(([input]) => String(input instanceof Request ? input.url : input).includes("/api/voice"));
  return { voice: () => seen, tokenFetches };
}

describe("VITE_FEATURE_VOICE (ruling R17)", () => {
  it("off: no voice session, no token fetch, no test hook", () => {
    flags.voice = false;
    const { voice, tokenFetches } = renderProviders();
    expect(voice()).toBeNull();
    expect(tokenFetches()).toEqual([]);
    expect("__loftVoice" in window).toBe(false);
  });

  it("on: a voice session that stays idle until the world join, with the test hook outside production", () => {
    flags.voice = true;
    const { voice, tokenFetches } = renderProviders();
    expect(voice()).not.toBeNull();
    expect(voice()?.store.getState().status).toBe("off");
    expect(tokenFetches()).toEqual([]);
    const hook = (window as { __loftVoice?: { subscribedIds(): string[] } }).__loftVoice;
    expect(hook?.subscribedIds()).toEqual([]);
  });
});

it("missing voice capability creates no LiveKit session even when voice is enabled", () => {
  flags.voice = true;
  vi.stubGlobal("RTCPeerConnection", undefined);
  const { voice, tokenFetches } = renderProviders();
  expect(voice()).toBeNull();
  expect(tokenFetches()).toEqual([]);
});
