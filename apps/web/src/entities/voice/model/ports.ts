import type { EncodedAudioRegistry } from "./encoded-audio";
import type { RemotePublication } from "./subscriptions";

/**
 * Ports of the voice session. The real adapters live in `../api` (LiveKit, the only importer of
 * `livekit-client`) and `../lib` (Web Audio, media devices, storage); tests use fakes, so no WebRTC is needed.
 */

/** Why the LiveKit connection ended (mapped from LiveKit `DisconnectReason` by the adapter). */
export type VoiceDisconnectReason =
  /** We called `disconnect()`. */
  | "client"
  /** The same identity joined from another tab or device (V1 spike E7): do not rejoin, like 4409. */
  | "duplicate_identity"
  /** Removed by the server (account deleted), room deleted, or rejected: do not rejoin. */
  | "removed"
  /** Anything else after LiveKit gave up its own reconnection: rejoin with a new token and backoff. */
  | "transient";

/** Outcome of turning the microphone on (`getUserMedia` through LiveKit). */
export type MicResult = "ok" | "denied" | "not_found" | "error";

export type ActiveSpeaker = { identity: string; level: number };

export type VoiceRoomEvents = {
  /** Remote publications appeared or changed (published, participant joined): reconcile them all. */
  publicationsChanged(): void;
  trackSubscribed(identity: string, sid: string, track: MediaStreamTrack): void;
  trackUnsubscribed(identity: string, sid: string): void;
  participantLeft(identity: string): void;
  /** Mic publication state (`true` = published and not muted) of a participant, local included. */
  micChanged(identity: string, on: boolean): void;
  /** The current speakers (LiveKit sends levels only for subscribed publishers and me, V1 spike E6). */
  activeSpeakers(speakers: readonly ActiveSpeaker[]): void;
  /** A full reconnect started (LiveKit `RoomEvent.Reconnecting`: a new server-side participant follows). */
  reconnecting(): void;
  reconnected(): void;
  disconnected(reason: VoiceDisconnectReason): void;
};

export type VoiceRoom = {
  /** `Room.connect(url, token, { autoSubscribe: false })`. Rejects on failure. */
  connect(url: string, token: string): Promise<void>;
  disconnect(): void;
  /**
   * Who may subscribe to my tracks (`setTrackSubscriptionPermissions(false, ids.map(allowAll))`, ruling R18):
   * an empty list allows nobody. Never "everyone". Synchronous: it is queued on the signal socket before any
   * later `setMicrophoneEnabled` (V1 spike §2).
   */
  setSubscriptionPermissions(allowed: readonly string[]): void;
  publications(): RemotePublication[];
  setSubscribed(sid: string, subscribed: boolean): void;
  /** `deviceId` `null` = the browser default. Never throws. */
  setMicrophoneEnabled(enabled: boolean, deviceId: string | null): Promise<MicResult>;
  switchInputDevice(deviceId: string | null): Promise<void>;
  /** M6 custom processed track; callers retain and stop the underlying MediaStreamTrack. */
  publishPerformTrack?(track: MediaStreamTrack): Promise<() => Promise<void>>;
  /** LiveKit `startAudio()` (inside a user gesture). */
  startAudio(): Promise<void>;
  /** Test-only levers for `window.__loftVoice` (installed outside production builds only); fakes may omit them. */
  debug?: VoiceRoomDebug;
};

/** The SFU's view of a remote publication (LiveKit `subscriptionStatus` / `permissionStatus`). */
export type PublicationStatus = { subscription: string; permission: string | null };

export type VoiceRoomDebug = {
  /**
   * Behave like a modified client towards `identity`: subscribe to its audio and keep wanting it, ignoring the
   * session's unsubscribes. Only the speaker's allow list (SFU-enforced, ruling R18) can then keep the bytes away.
   */
  forceSubscribe(identity: string): void;
  /** Status of `identity`'s audio publication, `null` if it has none. */
  publicationStatus(identity: string): PublicationStatus | null;
};

/** May be async: the browser adapter loads `livekit-client` lazily (its own chunk, fetched on the first join). */
export type CreateVoiceRoom = (events: VoiceRoomEvents, encodedAudio: EncodedAudioRegistry) => VoiceRoom | Promise<VoiceRoom>;

/** Remote audio playback: one shared AudioContext, a GainNode per participant (`../lib/web-audio-output.ts`). */
export type AudioOutput = {
  /** Routes the original MediaStreamTrack (kept, never wrapped: M6 may need encoded insertable streams). */
  attach(identity: string, track: MediaStreamTrack): void;
  detach(identity: string): void;
  setGain(identity: string, gain: number): void;
  /** False while the browser blocks playback (AudioContext suspended until a user gesture). */
  canPlayback(): boolean;
  onPlaybackChange(listener: () => void): () => void;
  resume(): Promise<void>;
  /** RMS (0..1) of the received audio of `identity`, `null` if not attached or analysers are off (test hook). */
  rms(identity: string): number | null;
  dispose(): void;
};

export type InputDevice = { deviceId: string; label: string };

export type MicPermissionResult = "granted" | "denied" | "unavailable";

export type InputDevices = {
  /** False without `navigator.mediaDevices` (insecure context): the mic is `unavailable`. */
  available(): boolean;
  /** Audio inputs; labels are empty until mic permission was granted. Never prompts. */
  list(): Promise<InputDevice[]>;
  onChange(listener: () => void): () => void;
  /** Asks for the mic permission (the browser prompt) and releases the track at once: nothing is published. */
  requestPermission(): Promise<MicPermissionResult>;
};

/** `localStorage`-like; every call may throw (private mode, blocked storage). */
export type KeyValueStorage = Pick<Storage, "getItem" | "setItem" | "removeItem">;

export type VoiceToken = { token: string; url: string };

/** Positions and my id, read from the world store without React (`WorldState` fits structurally). */
export type PositionSnapshot = {
  selfUserId: string | null;
  positions: Readonly<Record<string, { x: number; y: number }>>;
};
export type PositionSource = {
  getState(): PositionSnapshot;
  subscribe(listener: (state: PositionSnapshot, previous: PositionSnapshot) => void): () => void;
};
