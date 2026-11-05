import { sharedAudio } from "@/shared/lib/audio";

import { fetchVoiceToken } from "../api/voice-token";
import type { CreateVoiceRoom, PositionSource } from "../model/ports";
import { createVoiceSession, type Voice, type VoiceDebugView } from "../model/voice-session";
import { createBrowserInputDevices } from "./media-devices";
import { createWebAudioOutput } from "./web-audio-output";

export type BrowserVoiceOptions = {
  positions: PositionSource;
  onUnauthorized: () => void;
  /** Analysers for `window.__loftVoice` (non-production builds only). */
  debug: boolean;
  random: () => number;
};

const browserStorage = () => {
  try {
    return globalThis.localStorage ?? null;
  } catch {
    return null;
  }
};

const defaultSchedule = (fn: () => void, ms: number) => {
  const handle = setTimeout(fn, ms);
  return () => clearTimeout(handle);
};

/** `livekit-client` in its own chunk, loaded on the first voice join: with the flag off it is never fetched. */
const createLazyLiveKitRoom: CreateVoiceRoom = async (events, encodedAudio) =>
  (await import("../api/livekit-room")).createLiveKitRoom(events, sharedAudio.context(), encodedAudio);

/** The voice session with the real adapters (LiveKit, Web Audio, `navigator.mediaDevices`, `localStorage`). */
export function createBrowserVoice(options: BrowserVoiceOptions): Voice {
  return createVoiceSession({
    createRoom: createLazyLiveKitRoom,
    fetchToken: fetchVoiceToken,
    // M5 R13: one 48 kHz AudioContext for the whole app (voice and playback).
    audio: createWebAudioOutput({ analysers: options.debug, sharedContext: () => sharedAudio.context(), destination: () => sharedAudio.master() }),
    devices: createBrowserInputDevices(),
    storage: browserStorage(),
    positions: options.positions,
    onUnauthorized: options.onUnauthorized,
    random: options.random,
    schedule: defaultSchedule,
  });
}

type VoiceDebugWindow = { __loftVoice?: VoiceDebugView };

/**
 * `window.__loftVoice` for the voice e2e (V9): subscribed ids, the allow list, the applied version and the
 * received RMS per participant. The composition root installs it only outside production builds. Returns the
 * uninstall function (a disposed session is not kept reachable).
 */
export function installVoiceDebugHook(voice: Voice): () => void {
  const w = window as unknown as VoiceDebugWindow;
  const view = voice.debugView();
  w.__loftVoice = view;
  return () => {
    if (w.__loftVoice === view) delete w.__loftVoice;
  };
}
