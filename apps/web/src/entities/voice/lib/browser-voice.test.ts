import { describe, expect, it, vi } from "vitest";

import type { WebAudioOutputOptions } from "./web-audio-output";

const seen = vi.hoisted(() => ({ options: null as WebAudioOutputOptions | null, context: { kind: "shared-48k" }, master: { kind: "master" },
  createRoom: null as ((events: never, hooks: never) => unknown) | null, sdkRoom: vi.fn(() => ({})) }));

vi.mock("@/shared/lib/audio", () => ({ sharedAudio: { context: () => seen.context, master: () => seen.master } }));
vi.mock("./web-audio-output", () => ({
  createWebAudioOutput: (options: WebAudioOutputOptions) => {
    seen.options = options;
    return { onPlaybackChange: () => () => {}, canPlayback: () => true };
  },
}));
vi.mock("../model/voice-session", () => ({ createVoiceSession: (options: { createRoom: (events: never, hooks: never) => unknown }) => {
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
    const hooks = {} as never;
    expect(seen.options?.destination?.()).toBe(seen.master);
    await seen.createRoom?.(events, hooks);
    expect(seen.sdkRoom).toHaveBeenCalledWith(events, seen.context, hooks);
  });
});
