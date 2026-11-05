import { createStore, type StoreApi } from "zustand/vanilla";

import type { InputDevice } from "./ports";

export type VoiceStatus =
  /** Not connected (feature on but not in the world, or left). */
  | "off"
  /** Fetching a token or connecting to LiveKit (also between retries). */
  | "connecting"
  | "connected"
  /** LiveKit is doing a full reconnect. */
  | "reconnecting"
  /** Another tab or device took the voice connection (`DUPLICATE_IDENTITY`); not retried until the next join. */
  | "replaced"
  /** The token endpoint does not exist here (404, server flag off) or the server refused voice. */
  | "unavailable";

/** Ruling R9: off on join; permission is asked on the first `enableMic()`. */
export type MicState = "off" | "pending" | "on" | "denied" | "unavailable" | "error";

export type VoiceParticipant = {
  /** Speaking + level (0..1): only for me and people I am subscribed to (ruling R10). */
  speaking: boolean;
  level: number;
  /** Mic published and not muted (people tab). */
  micOn: boolean;
};

export type VoiceState = {
  status: VoiceStatus;
  mic: MicState;
  inputDevices: readonly InputDevice[];
  /** `null` = browser default. Persisted. */
  selectedInputId: string | null;
  /** False while the browser blocks playback: V7 shows "소리 켜기" and calls `startAudio()`. */
  canPlaybackAudio: boolean;
  participants: Readonly<Record<string, VoiceParticipant>>;
  /** Personal mute (this browser only, ruling R6), per my user id. */
  muted: Readonly<Record<string, true>>;
  /** Ids whose audio I am subscribed to right now. */
  subscribed: readonly string[];
  /** Authorized hearing identities, independent of publication lifetime (perform tail drain). */
  audible: readonly string[];
};

export const initialVoiceState = (): VoiceState => ({
  status: "off",
  mic: "off",
  inputDevices: [],
  selectedInputId: null,
  canPlaybackAudio: true,
  participants: {},
  muted: {},
  subscribed: [],
  audible: [],
});

export const createVoiceStore = (): StoreApi<VoiceState> => createStore<VoiceState>()(initialVoiceState);

export const idleParticipant = (): VoiceParticipant => ({ speaking: false, level: 0, micOn: false });
