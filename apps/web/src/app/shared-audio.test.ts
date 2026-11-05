import { describe, expect, it, vi } from "vitest";

import { sharedAudio } from "@/shared/lib/audio";

import { createBrowserPlayback } from "./playback-binding";

const seen = vi.hoisted(() => ({ audio: null as unknown }));

vi.mock("@/features/playback-player", () => {
  const player = () => ({ onEvent: () => () => {}, setVolume: () => {}, dispose: () => {}, stop: () => {} });
  return {
    createYouTubePlayer: player,
    createSoundCloudPlayer: player,
    createAudioElementPlayer: (options: { audio: unknown }) => {
      seen.audio = options.audio;
      return player();
    },
  };
});

describe("one AudioContext for the app (M5 R13, review I2)", () => {
  it("the mp3 adapter receives sharedAudio for its optional perform output", () => {
    const playback = createBrowserPlayback({ now: () => 0, clockOffset: () => null });
    expect(seen.audio).toBe(sharedAudio);
    playback.session.dispose();
  });
});
