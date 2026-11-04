import { describe, expect, it, vi } from "vitest";

import type { WebAudioOutputOptions } from "./web-audio-output";

const seen = vi.hoisted(() => ({ options: null as WebAudioOutputOptions | null, context: { kind: "shared-48k" } }));

vi.mock("@/shared/lib/audio", () => ({ sharedAudio: { context: () => seen.context } }));
vi.mock("./web-audio-output", () => ({
  createWebAudioOutput: (options: WebAudioOutputOptions) => {
    seen.options = options;
    return { onPlaybackChange: () => () => {}, canPlayback: () => true };
  },
}));
vi.mock("../model/voice-session", () => ({ createVoiceSession: () => ({}) }));

describe("createBrowserVoice", () => {
  it("plays voice in the app's shared 48 kHz AudioContext, the one playback uses (M5 R13)", async () => {
    const { createBrowserVoice } = await import("./browser-voice");
    createBrowserVoice({ positions: {} as never, onUnauthorized: () => {}, debug: false, random: Math.random });
    expect(seen.options?.sharedContext?.()).toBe(seen.context);
  });
});
