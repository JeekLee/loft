import type { VoiceAudibleSet } from "@loft/protocol";
import type { StoreApi } from "zustand/vanilla";

import { isApiError } from "@/shared/api/http";
import { nextReconnectDelay } from "@/shared/api/realtime";
import { recordClientEvent } from "@/shared/lib/telemetry";

import { type AudibleSet, createAudibleSetTracker } from "./audible-set";
import { createEncodedAudioRegistry, type EncodedAudioHooks } from "./encoded-audio";
import { distanceGain } from "./gain";
import { suspendPerformMicrophone } from "./perform-microphone";
import type {
  ActiveSpeaker,
  AudioOutput,
  CreateVoiceRoom,
  InputDevices,
  KeyValueStorage,
  MicPermissionResult,
  PositionSource,
  PublicationStatus,
  VoiceDisconnectReason,
  VoiceRoom,
  VoiceToken,
} from "./ports";
import { createVoicePreferences } from "./preferences";
import { reconcileSubscriptions } from "./subscriptions";
import { createMicLeases, type MicLease, type MicLeaseMode, MicLeaseRestoreError } from "./mic-leases";
import { createVoiceStore, idleParticipant, type MicState, type VoiceParticipant, type VoiceState } from "./voice-store";

/** Gain refresh period: ~10 Hz from the 20 Hz world positions (plan V6). */
export const GAIN_INTERVAL_MS = 100;

export type VoiceSessionOptions = {
  createRoom: CreateVoiceRoom;
  /** `POST /api/voice/token`; rejects with `ApiError` (or a network error). */
  fetchToken: () => Promise<VoiceToken>;
  audio: AudioOutput;
  devices: InputDevices;
  storage: KeyValueStorage | null;
  positions: PositionSource;
  /** A 401/403 from the token endpoint: re-check the session (the existing auth flow takes over). */
  onUnauthorized: () => void;
  /** Runs `fn` after `ms`; returns a cancel function. */
  schedule: (fn: () => void, ms: number) => () => void;
  random: () => number;
};

/** What `window.__loftVoice` shows in non-production builds (V9 e2e). */
export type VoiceDebugView = {
  status(): VoiceState["status"];
  mic(): MicState;
  subscribedIds(): string[];
  /** Who may subscribe to my tracks right now (`[]` = nobody: closed). */
  allowedIds(): string[];
  /** Last applied `VoiceAudibleSet.version` (decimal string). */
  version(): string;
  /** RMS (0..1) of the audio received from `identity`, `null` when not playing. */
  rms(identity: string): number | null;
  rmsAll(): Record<string, number>;
  gains(): Record<string, number>;
  /** Hostile-client lever (e2e only): subscribe to `identity` and ignore the session's unsubscribes. */
  forceSubscribe(identity: string): void;
  /** LiveKit's `subscriptionStatus` / `permissionStatus` of `identity`'s audio (`null` = no publication). */
  publicationStatus(identity: string): PublicationStatus | null;
};

export type Voice = {
  readonly store: StoreApi<VoiceState>;
  readonly encodedAudio: EncodedAudioHooks;
  publishPerformTrack(track: MediaStreamTrack): Promise<() => Promise<void>>;
  suspendMicrophoneForPerform(): { ready: Promise<unknown>; restore(): Promise<void> };
  /** Replace participant output gain before ducking; null restores distance gain. Personal mute still wins. */
  setGainOverride(identity: string, gain: number | null): void;
  /** Multiply received voice gains; null restores unity. */
  setDucking(factor: number | null): void;
  /** The world join succeeded (JoinWorld → Snapshot): reset the version, fail closed, connect if not connected. */
  worldJoined(selfUserId: string): void;
  /** The world socket dropped: fail closed (R19) and keep LiveKit (the re-join brings a fresh set). */
  worldOffline(): void;
  /** FloorChanged: reset the version and fail closed until the new floor's set. */
  floorChanged(): void;
  receiveAudibleSet(message: VoiceAudibleSet): void;
  /** Leave the voice room (world left, 4409, logout, account deleted). A later `worldJoined` connects again. */
  leave(): void;
  /** Turns the mic on (asks for permission the first time). Resolves to the resulting state. */
  enableMic(): Promise<MicState>;
  /** Newest lease owns capture/suspension; last release restores the user baseline; default perform mode is suspend. */
  acquireMicLease(owner: "talkback" | "perform", mode?: MicLeaseMode): Promise<MicLease>;
  disableMic(): Promise<void>;
  /** `null` = browser default. Persisted; switches a live mic. */
  selectInputDevice(deviceId: string | null): Promise<void>;
  /** Lists the audio inputs again (settings: works without a LiveKit connection). */
  refreshInputDevices(): Promise<void>;
  /**
   * Settings "권한 허용": the browser's mic prompt without turning the mic on (the track is released at once), then
   * the device list again (names appear once granted). A refusal shows as mic `denied`; a grant clears it to `off`.
   */
  requestMicPermission(): Promise<MicPermissionResult>;
  /** Personal mute (this browser, my user id): gain 0 and unsubscribed. */
  setMuted(identity: string, muted: boolean): void;
  /** Inside a user gesture ("소리 켜기"): resume playback. */
  startAudio(): Promise<void>;
  debugView(): VoiceDebugView;
  dispose(): void;
};

/** Final token failures: re-check the viewer. A CSRF 403 (`COM-403`) only gets here after `fetchVoiceToken` retried it once. */
const NO_RETRY_STATUSES = new Set([401, 403]);

/**
 * The voice session (M3 V6): one LiveKit connection bound to the world session, enforcing rulings R18/R19.
 *
 * - **Permissions use field 7; subscriptions use field 2** of the latest `VoiceAudibleSet` (M6 asymmetric hearing).
 *   `setSubscriptionPermissions([])` (nobody) is set before connecting and again right after, before any mic
 *   publish. Empty allowed lists stay empty (R10); personal mutes only affect subscriptions.
 * - **Fail closed** (R19): on world socket loss, after every (re)join or floor change until the first set, and during
 *   a LiveKit full reconnect, nobody is allowed and nothing is subscribed. After a full reconnect the current set is
 *   applied again if the world socket stayed up meanwhile (it is still the authority's latest word; the server only
 *   re-sends on change). A world drop forgets it.
 * - LiveKit reconnects by itself; when it gives up (`transient`) the session rejoins with a new token and backoff.
 *   A duplicate identity (another tab) or a server removal is not retried.
 */
export function createVoiceSession(options: VoiceSessionOptions): Voice {
  const { createRoom, fetchToken, audio, devices, positions, onUnauthorized, schedule, random } = options;
  const store = createVoiceStore();
  const { getState, setState } = store;
  const prefs = createVoicePreferences(options.storage);
  const tracker = createAudibleSetTracker();
  const encodedAudio = createEncodedAudioRegistry();
  const gainOverrides = new Map<string, number>();
  let ducking = 1;

  let selfUserId: string | null = null;
  let microphoneOwnerEpoch = 0;
  /** Bumped by every connect attempt and by leave: async steps of an older attempt stop. */
  let generation = 0;
  let room: VoiceRoom | null = null;
  let connected = false;
  /** Latest applied set; `null` = closed (fail closed until a fresh one). */
  let current: AudibleSet | null = null;
  /** True during a LiveKit full reconnect: closed regardless of `current`. */
  let livekitRestarting = false;
  let allowed: string[] = [];
  let attempt = 0;
  let cancelRetry: (() => void) | null = null;
  let cancelGainTick: (() => void) | null = null;
  let gainsDirty = false;
  const gains = new Map<string, number>();
  const attached = new Set<string>();

  setState({ selectedInputId: prefs.inputDevice(), canPlaybackAudio: audio.canPlayback() });

  const offPlayback = audio.onPlaybackChange(() => setState({ canPlaybackAudio: audio.canPlayback() }));
  const offDevices = devices.onChange(() => void refreshDevices());
  const offPositions = positions.subscribe((state, previous) => {
    if (state.positions !== previous.positions) gainsDirty = true;
  });

  // ---- participants (speaking, mic) ----

  const updateParticipant = (identity: string, patch: Partial<VoiceParticipant>) => {
    const { participants } = getState();
    const previous = participants[identity] ?? idleParticipant();
    setState({ participants: { ...participants, [identity]: { ...previous, ...patch } } });
  };

  /** R10: speaking is shown only for me and people I am subscribed to. */
  const maySpeak = (identity: string) => identity === selfUserId || getState().subscribed.includes(identity);

  const silenceOthers = () => {
    const { participants } = getState();
    let changed = false;
    const next: Record<string, VoiceParticipant> = {};
    for (const [identity, p] of Object.entries(participants)) {
      if (p.speaking && !maySpeak(identity)) {
        next[identity] = { ...p, speaking: false, level: 0 };
        changed = true;
      } else next[identity] = p;
    }
    if (changed) setState({ participants: next });
  };

  const applySpeakers = (speakers: readonly ActiveSpeaker[]) => {
    const levels = new Map(speakers.filter((s) => maySpeak(s.identity)).map((s) => [s.identity, s.level]));
    const { participants } = getState();
    const next: Record<string, VoiceParticipant> = { ...participants };
    for (const [identity, p] of Object.entries(participants)) {
      if (p.speaking && !levels.has(identity)) next[identity] = { ...p, speaking: false, level: 0 };
    }
    for (const [identity, level] of levels) {
      next[identity] = { ...(participants[identity] ?? idleParticipant()), speaking: true, level };
    }
    setState({ participants: next });
  };

  // ---- enforcement ----

  const wanted = (): Set<string> => {
    if (current === null || livekitRestarting) return new Set();
    const { muted } = getState();
    return new Set([...current.audible].filter((id) => !muted[id]));
  };

  const syncSubscribedState = () => {
    if (room === null) {
      if (getState().subscribed.length > 0) setState({ subscribed: [] });
      return;
    }
    const subscribed = [...new Set(room.publications().filter((p) => p.subscribed && p.kind === "audio").map((p) => p.identity))].sort();
    const previous = getState().subscribed;
    if (subscribed.length !== previous.length || subscribed.some((id, i) => id !== previous[i])) setState({ subscribed });
  };

  const reconcile = () => {
    if (room === null) return;
    const want = wanted();
    for (const change of reconcileSubscriptions(room.publications(), want)) {
      room.setSubscribed(change.sid, change.subscribe);
      if (!change.subscribe) detach(change.identity);
    }
    for (const identity of [...attached]) if (!want.has(identity)) detach(identity);
    syncSubscribedState();
    silenceOthers();
    gainsDirty = true;
  };

  const setPermissions = (ids: string[]) => {
    allowed = [...ids].sort();
    room?.setSubscriptionPermissions(allowed);
  };

  /** Allow list and subscriptions from the current state (open with `current`, closed without). */
  const applyGate = () => {
    if (room !== null && connected) {
      setPermissions(current === null || livekitRestarting ? [] : [...current.allowed]);
    }
    reconcile();
  };

  const close = (reason: string) => {
    current = null;
    tracker.reset();
    recordClientEvent("voice_closed", { reason });
    applyGate();
  };

  // ---- audio ----

  function detach(identity: string) {
    if (!attached.delete(identity)) return;
    audio.detach(identity);
    gains.delete(identity);
  }

  const refreshGains = () => {
    gainsDirty = false;
    if (attached.size === 0) return;
    const { positions: map, selfUserId: me } = positions.getState();
    const self = me === null ? undefined : map[me];
    const radii = current?.radii ?? { fullGainRadiusPx: 0, leaveRadiusPx: 0 };
    const { muted } = getState();
    for (const identity of attached) {
      const other = map[identity];
      const distance = self && other ? Math.hypot(other.x - self.x, other.y - self.y) : null;
      const gain = muted[identity] ? 0 : (gainOverrides.get(identity) ?? distanceGain(distance, radii, current?.sameRoom.has(identity) ?? false)) * ducking;
      if (gains.get(identity) !== gain) {
        gains.set(identity, gain);
        audio.setGain(identity, gain);
      }
    }
  };

  const startGainTicks = () => {
    if (cancelGainTick !== null) return;
    const tick = () => {
      cancelGainTick = schedule(tick, GAIN_INTERVAL_MS);
      if (gainsDirty) refreshGains();
    };
    cancelGainTick = schedule(tick, GAIN_INTERVAL_MS);
  };
  const stopGainTicks = () => {
    cancelGainTick?.();
    cancelGainTick = null;
  };

  // ---- connection ----

  const resetRoomState = () => {
    micLeases.reset();
    for (const identity of [...attached]) detach(identity);
    room = null;
    connected = false;
    livekitRestarting = false;
    allowed = [];
    stopGainTicks();
    setState({ participants: {}, subscribed: [], mic: "off" });
  };

  const clearRetry = () => {
    cancelRetry?.();
    cancelRetry = null;
  };

  const scheduleRetry = (minDelayMs = 0) => {
    clearRetry();
    const delay = Math.max(minDelayMs, nextReconnectDelay(attempt, random));
    attempt += 1;
    setState({ status: "connecting" });
    recordClientEvent("voice_retry_scheduled", { attempt, delayMs: Math.round(delay) });
    cancelRetry = schedule(() => {
      cancelRetry = null;
      void connect();
    }, delay);
  };

  const roomEvents = (owner: number) => {
    const live = () => owner === generation && room !== null;
    return {
      publicationsChanged: () => {
        if (live()) reconcile();
      },
      trackSubscribed: (identity: string, sid: string, track: MediaStreamTrack) => {
        if (!live()) return;
        if (!wanted().has(identity)) {
          room?.setSubscribed(sid, false);
          syncSubscribedState();
          return;
        }
        attached.add(identity);
        // A new chain starts silent: forget the cached gain so the next refresh sets it.
        gains.delete(identity);
        audio.attach(identity, track);
        syncSubscribedState();
        refreshGains();
      },
      trackUnsubscribed: (identity: string) => {
        if (!live()) return;
        detach(identity);
        syncSubscribedState();
      },
      participantLeft: (identity: string) => {
        if (!live()) return;
        detach(identity);
        const { participants } = getState();
        if (identity in participants) {
          const next = { ...participants };
          delete next[identity];
          setState({ participants: next });
        }
        syncSubscribedState();
      },
      micChanged: (identity: string, on: boolean) => {
        if (live()) updateParticipant(identity, { micOn: on });
      },
      activeSpeakers: (speakers: readonly ActiveSpeaker[]) => {
        if (live()) applySpeakers(speakers);
      },
      reconnecting: () => {
        if (!live()) return;
        // A full reconnect creates a new server-side participant, which starts as "everyone allowed": store
        // "nobody" first so LiveKit sends it before republishing (V1 spike §5.4b, R19).
        livekitRestarting = true;
        setPermissions([]);
        reconcile();
        setState({ status: "reconnecting" });
        recordClientEvent("voice_reconnecting");
      },
      reconnected: () => {
        if (!live()) return;
        livekitRestarting = false;
        setState({ status: "connected" });
        recordClientEvent("voice_reconnected", { open: current !== null });
        applyGate();
      },
      disconnected: (reason: VoiceDisconnectReason) => {
        if (owner !== generation) return;
        recordClientEvent("voice_disconnected", { reason });
        resetRoomState();
        if (reason === "client") return;
        if (reason === "duplicate_identity") {
          setState({ status: "replaced" });
          return;
        }
        if (reason === "removed" || selfUserId === null) {
          setState({ status: "off" });
          return;
        }
        generation += 1;
        scheduleRetry();
      },
    };
  };

  async function connect(): Promise<void> {
    clearRetry();
    const owner = ++generation;
    setState({ status: "connecting" });
    let token: VoiceToken;
    try {
      token = await fetchToken();
    } catch (error) {
      if (owner !== generation) return;
      if (isApiError(error) && NO_RETRY_STATUSES.has(error.status)) {
        recordClientEvent("voice_token_rejected", { status: error.status, code: error.code });
        setState({ status: "off" });
        onUnauthorized();
        return;
      }
      if (isApiError(error, 404)) {
        recordClientEvent("voice_unavailable");
        setState({ status: "unavailable" });
        return;
      }
      recordClientEvent("voice_token_failed", { status: isApiError(error) ? error.status : null });
      scheduleRetry(isApiError(error) ? (error.retryAfterMs ?? 0) : 0);
      return;
    }
    if (owner !== generation) return;

    let next: VoiceRoom;
    try {
      next = await createRoom(roomEvents(owner), encodedAudio);
    } catch (error) {
      if (owner !== generation) return;
      recordClientEvent("voice_load_failed", { message: error instanceof Error ? error.message : String(error) });
      scheduleRetry();
      return;
    }
    if (owner !== generation) return;
    room = next;
    // Nobody may subscribe to me, stored before the connection exists (sent on Connected) ...
    setPermissions([]);
    try {
      await next.connect(token.url, token.token);
    } catch (error) {
      next.disconnect();
      if (owner !== generation) return;
      resetRoomState();
      recordClientEvent("voice_connect_failed", { message: error instanceof Error ? error.message : String(error) });
      scheduleRetry();
      return;
    }
    if (owner !== generation) {
      next.disconnect();
      return;
    }
    connected = true;
    attempt = 0;
    // ... and set again right after connecting, before anything can publish: nobody, or a set that came meanwhile.
    applyGate();
    setState({ status: "connected", mic: "off" });
    recordClientEvent("voice_connected");
    startGainTicks();
    void refreshDevices();
  }

  async function refreshDevices() {
    if (!devices.available()) return;
    let list;
    try {
      list = await devices.list();
    } catch {
      return;
    }
    setState({ inputDevices: list });
    const selected = getState().selectedInputId;
    if (selected !== null && !list.some((d) => d.deviceId === selected)) {
      recordClientEvent("voice_input_device_gone");
      prefs.setInputDevice(null);
      setState({ selectedInputId: null });
      if (getState().mic === "on" && room !== null) await room.switchInputDevice(null);
    }
  }

  const disconnectRoom = () => {
    generation += 1;
    clearRetry();
    const previous = room;
    resetRoomState();
    previous?.disconnect();
  };

  const enableMicImpl = async (): Promise<MicState> => {
    const r = room;
    if (r === null || !connected) return getState().mic;
    if (!devices.available()) {
      setState({ mic: "unavailable" });
      return "unavailable";
    }
    setState({ mic: "pending" });
    let deviceId = getState().selectedInputId;
    let result = await r.setMicrophoneEnabled(true, deviceId);
    if (result === "not_found" && deviceId !== null) {
      recordClientEvent("voice_input_device_gone");
      prefs.setInputDevice(null);
      setState({ selectedInputId: null });
      deviceId = null;
      result = await r.setMicrophoneEnabled(true, null);
    }
    if (room !== r) return getState().mic;
    const mic: MicState =
      result === "ok" ? "on" : result === "denied" ? "denied" : result === "not_found" ? "unavailable" : "error";
    recordClientEvent("voice_mic", { result });
    if (mic !== "on") await r.setMicrophoneEnabled(false, deviceId);
    if (room !== r) return getState().mic;
    setState({ mic });
    if (mic === "on") void refreshDevices();
    return mic;
  };
  const enableMic = async (): Promise<MicState> => {
    const owner = generation;
    try {
      return await enableMicImpl();
    } catch {
      if (owner !== generation) return getState().mic;
      recordClientEvent("voice_mic", { result: "error" });
      setState({ mic: "error" });
      return "error";
    }
  };
  const disableMic = async () => {
    const r = room;
    if (getState().mic === "on" || getState().mic === "pending") setState({ mic: "off" });
    if (r !== null) {
      const result = await r.setMicrophoneEnabled(false, getState().selectedInputId);
      if (result !== "ok")
        throw new MicLeaseRestoreError(
          result === "denied" ? "denied" : result === "not_found" ? "unavailable" : "error",
        );
    }
  };

  const micLeases = createMicLeases({ state: () => getState().mic, enable: enableMic, disable: disableMic });

  return {
    store,
    encodedAudio,
    async publishPerformTrack(track) {
      const target = room;
      if (!target?.publishPerformTrack || !connected) throw new Error("PRF-voice: room unavailable");
      const cleanup = await target.publishPerformTrack(track);
      if (room !== target) { await cleanup(); throw new Error("PRF-voice: room replaced"); }
      return cleanup;
    },
    suspendMicrophoneForPerform() {
      return suspendPerformMicrophone({ store, owner: () => selfUserId === null ? null : `${selfUserId}:${microphoneOwnerEpoch}`, set: async (enabled) => {
        const target = room;
        if (!target || !connected) throw new Error("PRF-microphone: unavailable");
        const result = await target.setMicrophoneEnabled(enabled, getState().selectedInputId);
        if (room !== target) throw new Error("PRF-microphone: room replaced");
        if (result !== "ok") throw new Error(`PRF-microphone: ${result}`);
        setState({ mic: enabled ? "on" : "off" });
      } });
    },
    setGainOverride(identity, gain) {
      if (gain === null) gainOverrides.delete(identity);
      else {
        if (!Number.isFinite(gain) || gain < 0 || gain > 1) throw new RangeError("PRF-voice: gain must be 0..1");
        gainOverrides.set(identity, gain);
      }
      refreshGains();
    },
    setDucking(factor) {
      if (factor !== null && (!Number.isFinite(factor) || factor < 0 || factor > 1)) throw new RangeError("PRF-voice: ducking must be 0..1");
      ducking = factor ?? 1;
      refreshGains();
    },
    worldJoined(userId) {
      if (selfUserId !== userId) {
        selfUserId = userId;
        const muted = Object.fromEntries([...prefs.muted(userId)].map((id) => [id, true as const]));
        setState({ muted });
      }
      close("joined");
      const { status } = getState();
      if (status === "off" || status === "replaced" || status === "unavailable") {
        attempt = 0;
        void connect();
      }
    },
    worldOffline() {
      close("world_offline");
    },
    floorChanged() {
      close("floor_changed");
    },
    receiveAudibleSet(message) {
      const accepted = tracker.accept(message);
      if (accepted === null) {
        recordClientEvent("voice_audible_set_stale", { version: String(message.version), last: String(tracker.lastApplied()) });
        return;
      }
      current = accepted;
      applyGate();
    },
    leave() {
      microphoneOwnerEpoch++;
      selfUserId = null;
      current = null;
      tracker.reset();
      disconnectRoom();
      setState({ status: "off" });
    },
    enableMic: () => micLeases.setUserEnabled(true),
    disableMic: async () => { await micLeases.setUserEnabled(false); },
    acquireMicLease: (owner, mode) => micLeases.acquire(owner, mode),
    async selectInputDevice(deviceId) {
      prefs.setInputDevice(deviceId);
      setState({ selectedInputId: deviceId });
      if (room !== null && getState().mic === "on") await room.switchInputDevice(deviceId);
    },
    refreshInputDevices: () => refreshDevices(),
    async requestMicPermission() {
      if (!devices.available()) return "unavailable";
      const result = await devices.requestPermission();
      const { mic } = getState();
      if (result === "denied" && (mic === "off" || mic === "error")) setState({ mic: "denied" });
      else if (result === "granted" && mic === "denied") setState({ mic: "off" });
      recordClientEvent("voice_mic_permission", { result });
      await refreshDevices();
      return result;
    },
    setMuted(identity, muted) {
      const next: Record<string, true> = { ...getState().muted };
      if (muted) next[identity] = true;
      else delete next[identity];
      setState({ muted: next });
      if (selfUserId !== null) prefs.setMuted(selfUserId, Object.keys(next));
      reconcile();
      refreshGains();
    },
    async startAudio() {
      await audio.resume();
      await room?.startAudio();
      setState({ canPlaybackAudio: audio.canPlayback() });
    },
    debugView() {
      return {
        status: () => getState().status,
        mic: () => getState().mic,
        subscribedIds: () => [...getState().subscribed],
        allowedIds: () => [...allowed],
        version: () => String(tracker.lastApplied()),
        rms: (identity) => audio.rms(identity),
        rmsAll: () => {
          const all: Record<string, number> = {};
          for (const identity of attached) {
            const value = audio.rms(identity);
            if (value !== null) all[identity] = value;
          }
          return all;
        },
        gains: () => Object.fromEntries(gains),
        forceSubscribe: (identity) => room?.debug?.forceSubscribe(identity),
        publicationStatus: (identity) => room?.debug?.publicationStatus(identity) ?? null,
      };
    },
    dispose() {
      microphoneOwnerEpoch++;
      selfUserId = null;
      current = null;
      disconnectRoom();
      offPlayback();
      offDevices();
      offPositions();
      encodedAudio.dispose();
      gainOverrides.clear();
      audio.dispose();
      setState({ status: "off" });
    },
  };
}
