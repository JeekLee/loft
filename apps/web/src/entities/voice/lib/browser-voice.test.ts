import { describe, expect, it, vi } from "vitest";

import type { WebAudioOutputOptions } from "./web-audio-output";

const seen = vi.hoisted(() => ({ options: null as WebAudioOutputOptions | null, context: { kind: "shared-48k" },
  createRoom: null as ((events: never) => unknown) | null, sdkRoom: vi.fn(() => ({})) }));

vi.mock("@/shared/lib/audio", () => ({ sharedAudio: { context: () => seen.context } }));
vi.mock("./web-audio-output", () => ({
  createWebAudioOutput: (options: WebAudioOutputOptions) => {
    seen.options = options;
    return { onPlaybackChange: () => () => {}, canPlayback: () => true };
  },
}));
vi.mock("../model/voice-session", () => ({ createVoiceSession: (options: { createRoom: (events: never) => unknown }) => {
  seen.createRoom = options.createRoom;
  return {};
} }));
vi.mock("../api/livekit-room", () => ({ createLiveKitRoom: seen.sdkRoom }));

describe("createBrowserVoice", () => {
  it("plays voice in the app's shared 48 kHz AudioContext, the one playback uses (M5 R13)", async () => {
    const { createBrowserVoice } = await import("./browser-voice");
    createBrowserVoice({ positions: {} as never, onUnauthorized: () => {}, debug: false, random: Math.random });
    expect(seen.options?.sharedContext?.()).toBe(seen.context);
    const events = {} as never;
    await seen.createRoom?.(events);
    expect(seen.sdkRoom).toHaveBeenCalledWith(events, seen.context);
  });
});
