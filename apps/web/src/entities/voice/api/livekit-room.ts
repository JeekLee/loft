import {
  DisconnectReason,
  EngineEvent,
  MediaDeviceFailure,
  type Participant,
  type LocalTrackPublication,
  RemoteParticipant,
  type RemoteTrack,
  type RemoteTrackPublication,
  Room,
  RoomEvent,
  Track,
  type TrackPublication,
} from "livekit-client";

import { detectBrowserSupport } from "@/shared/lib/browser-support";
import { clientEnv, IS_PRODUCTION_BUILD } from "@/shared/config/client-env";

import { createEncodedAudioRegistry, type EncodedAudioEndpoint } from "../model/encoded-audio";
import { receiverPath, earlyReceiverEnabled } from "../model/receiver-path";
import type { MicResult, VoiceDisconnectReason, VoiceRoom, VoiceRoomEvents } from "../model/ports";
import type { RemotePublication } from "../model/subscriptions";

/**
 * The only `livekit-client` user (lint: `no-restricted-imports` outside `src/entities/voice`). A thin mapping of
 * LiveKit's `Room` onto the `VoiceRoom` port; every decision (what to allow, subscribe, retry) is in
 * `model/voice-session.ts`, which the tests drive with a fake room.
 *
 * Audio is not attached here: the session routes `track.mediaStreamTrack` through its own Web Audio graph, so
 * LiveKit creates no `<audio>` elements and the raw track stays reachable (plan S1 note: M6 may need encoded
 * insertable streams). With perform enabled every RTP endpoint has a pass-through transform (KI-019);
 * session hooks can then stamp or copy audio frames without taking over the pipeline.
 */

const NO_REJOIN: ReadonlySet<DisconnectReason> = new Set([
  DisconnectReason.PARTICIPANT_REMOVED,
  DisconnectReason.ROOM_DELETED,
  DisconnectReason.USER_REJECTED,
  DisconnectReason.USER_UNAVAILABLE,
]);

export function toDisconnectReason(reason: DisconnectReason | undefined): VoiceDisconnectReason {
  if (reason === DisconnectReason.CLIENT_INITIATED) return "client";
  if (reason === DisconnectReason.DUPLICATE_IDENTITY) return "duplicate_identity";
  if (reason !== undefined && NO_REJOIN.has(reason)) return "removed";
  return "transient";
}

export function toMicResult(error: unknown): MicResult {
  switch (MediaDeviceFailure.getFailure(error)) {
    case MediaDeviceFailure.PermissionDenied:
      return "denied";
    case MediaDeviceFailure.NotFound:
      return "not_found";
    default:
      // OverconstrainedError: the exact deviceId we asked for does not exist (any more).
      return error instanceof Error && error.name === "OverconstrainedError" ? "not_found" : "error";
  }
}

const kindOf = (publication: TrackPublication): RemotePublication["kind"] =>
  publication.kind === Track.Kind.Audio ? "audio" : publication.kind === Track.Kind.Video ? "video" : "other";

const isMicOn = (participant: Participant) => {
  const mic = participant.getTrackPublication(Track.Source.Microphone);
  return mic !== undefined && !mic.isMuted;
};

export function createLiveKitRoom(events: VoiceRoomEvents, audioContext: AudioContext, encodedAudio = createEncodedAudioRegistry()): VoiceRoom {
  const perform = clientEnv.features.perform;
  const capabilities = detectBrowserSupport(globalThis);
  const standard = perform && receiverPath() === "script-transform";
  const legacy = perform && capabilities.perform.encodedStreams && !standard;
  const pipelines = encodedAudio.createScope();
  const room = new Room({
    // Audio only; no video layers to adapt, and our own Web Audio graph does the mixing.
    adaptiveStream: false,
    dynacast: false,
    // SDK-owned voice capture ends on mute and is reacquired on unmute (LiveKit 2.23).
    publishDefaults: { stopMicTrackOnMute: true },
    // R41: the SDK borrows the app context; it must neither create nor close another one.
    // Tracks are never attached here, so only our custom voice graph produces output.
    webAudioMix: { audioContext },
    // Keep LiveKit's reconnection (signal resume, then full reconnect); the session rejoins after it gives up.
  });

  type TrackTransport = { onTrack?: (event: RTCTrackEvent) => void };
  let earlyEngine: Room["engine"] | undefined;
  const earlyTransports = new Map<TrackTransport, { original: TrackTransport["onTrack"]; wrapped: NonNullable<TrackTransport["onTrack"]> }>();
  let transportGeneration = 0;
  const wrapTransport = (transport: TrackTransport | undefined) => {
    if (!transport || earlyTransports.has(transport)) return;
    const original = transport.onTrack, generation = transportGeneration;
    const wrapped = (event: RTCTrackEvent) => {
      if (generation !== transportGeneration) return;
      // PCTransport calls this directly from the native PC's ontrack, even when
      // streams is empty. Room's higher-level MediaTrackAdded omits those events.
      if (event.track.kind === "audio") pipelines.prepareReceiver(event.receiver as EncodedAudioEndpoint);
      original?.(event);
    };
    earlyTransports.set(transport, { original, wrapped }); transport.onTrack = wrapped;
  };
  const prepareTransports = (publisher: TrackTransport, subscriber?: TrackTransport) => {
    transportGeneration++;
    for (const [transport, { original, wrapped }] of earlyTransports) if (transport.onTrack === wrapped) transport.onTrack = original;
    earlyTransports.clear(); pipelines.retireReceivers();
    wrapTransport(subscriber); wrapTransport(publisher); // single-PC mode receives on publisher
  };
  const unbindEarlyReceivers = () => {
    transportGeneration++;
    earlyEngine?.off(EngineEvent.TransportsCreated, prepareTransports); earlyEngine = undefined;
    for (const [transport, { original, wrapped }] of earlyTransports) if (transport.onTrack === wrapped) transport.onTrack = original;
    earlyTransports.clear();
  };
  const bindEarlyReceivers = () => {
    if (!standard || !earlyReceiverEnabled() || earlyEngine === room.engine) return;
    unbindEarlyReceivers(); earlyEngine = room.engine;
    earlyEngine.prependListener(EngineEvent.TransportsCreated, prepareTransports);
    const manager = earlyEngine.pcManager;
    if (manager) prepareTransports(manager.publisher, manager.subscriber);
  };
  bindEarlyReceivers();

  const publicationSenders = new WeakMap<LocalTrackPublication, EncodedAudioEndpoint>();
  const trackReceivers = new WeakMap<RemoteTrack, EncodedAudioEndpoint>();
  const senderOf = (publication: LocalTrackPublication) => publication.track?.sender as EncodedAudioEndpoint | undefined;
  const receiverOf = (track: RemoteTrack) => track.receiver as EncodedAudioEndpoint | undefined;
  const attachSender = (publication: LocalTrackPublication) => {
    const sender = senderOf(publication);
    if (legacy && sender) {
      publicationSenders.set(publication, sender);
      pipelines.attachSender(sender, publication.trackName);
    }
  };
  const attachReceiver = (track: RemoteTrack, publication: RemoteTrackPublication, identity: string) => {
    const receiver = receiverOf(track);
    if (perform && (legacy || receiverPath() !== null) && receiver) {
      trackReceivers.set(track, receiver);
      if (!standard || publication.trackName === "perform") pipelines.attachReceiver(receiver, identity, publication.trackName);
      else pipelines.releaseReceiver(receiver);
    }
  };
  const attachExisting = () => {
    if (!perform) return;
    for (const publication of room.localParticipant.trackPublications.values()) attachSender(publication);
    for (const participant of room.remoteParticipants.values()) {
      for (const publication of participant.trackPublications.values()) {
        if (publication.track) attachReceiver(publication.track, publication, participant.identity);
      }
    }
  };

  const micChanged = (participant: Participant) => events.micChanged(participant.identity, isMicOn(participant));

  /** Identities a test made this client subscribe to regardless of the session (`debug.forceSubscribe`). */
  const forced = new Set<string>();
  const audioOf = (identity: string) =>
    [...(room.remoteParticipants.get(identity)?.trackPublications.values() ?? [])].find((p) => p.kind === Track.Kind.Audio);
  const applyForced = () => {
    for (const identity of forced) {
      const publication = audioOf(identity);
      if (publication && !publication.isDesired) publication.setSubscribed(true);
    }
  };
  const publicationsChanged = () => {
    events.publicationsChanged();
    applyForced();
  };
  const remoteSnapshot = () => {
    for (const participant of room.remoteParticipants.values()) micChanged(participant);
    publicationsChanged();
  };

  room
    .on(RoomEvent.SignalConnected, bindEarlyReceivers)
    .on(RoomEvent.ParticipantConnected, (participant) => {
      micChanged(participant);
      publicationsChanged();
    })
    .on(RoomEvent.ParticipantDisconnected, (participant) => events.participantLeft(participant.identity))
    .on(RoomEvent.TrackPublished, (_publication, participant) => {
      micChanged(participant);
      publicationsChanged();
    })
    .on(RoomEvent.TrackUnpublished, (_publication, participant) => micChanged(participant))
    .on(RoomEvent.TrackMuted, (_publication, participant) => micChanged(participant))
    .on(RoomEvent.TrackUnmuted, (_publication, participant) => micChanged(participant))
    .on(RoomEvent.LocalTrackPublished, (publication) => {
      attachSender(publication);
      micChanged(room.localParticipant);
    })
    .on(RoomEvent.LocalTrackUnpublished, (publication) => {
      // LiveKit clears track.sender before emitting LocalTrackUnpublished.
      const sender = publicationSenders.get(publication);
      publicationSenders.delete(publication);
      if (perform && sender) pipelines.releaseSender(sender);
      micChanged(room.localParticipant);
    })
    .on(RoomEvent.TrackSubscribed, (track: RemoteTrack, publication: RemoteTrackPublication, participant: RemoteParticipant) => {
      attachReceiver(track, publication, participant.identity);
      if (track.kind !== Track.Kind.Audio) {
        publication.setSubscribed(false);
        return;
      }
      events.trackSubscribed(participant.identity, publication.trackSid, track.mediaStreamTrack);
    })
    .on(RoomEvent.TrackUnsubscribed, (track, publication, participant) => {
      const receiver = trackReceivers.get(track);
      trackReceivers.delete(track);
      if (perform && receiver) pipelines.releaseReceiver(receiver);
      events.trackUnsubscribed(participant.identity, publication.trackSid);
    })
    .on(RoomEvent.TrackSubscriptionPermissionChanged, () => events.publicationsChanged())
    .on(RoomEvent.ActiveSpeakersChanged, (speakers) =>
      events.activeSpeakers(speakers.map((p) => ({ identity: p.identity, level: p.audioLevel }))),
    )
    .on(RoomEvent.Reconnecting, () => events.reconnecting())
    .on(RoomEvent.Reconnected, () => {
      attachExisting();
      events.reconnected();
      remoteSnapshot();
    })
    .on(RoomEvent.Disconnected, (reason) => {
      unbindEarlyReceivers();
      if (perform) pipelines.disconnect();
      events.disconnected(toDisconnectReason(reason));
    });

  return {
    async connect(url, token) {
      bindEarlyReceivers();
      await room.connect(url, token, {
        autoSubscribe: false,
        // livekit-client 2.23.0 reads rtcConfig from RoomConnectOptions, not RoomOptions.
        // This PC-wide legacy option requires BOTH endpoints; standard/fallback voice must omit it (M13 R2).
        ...(legacy ? { rtcConfig: { encodedInsertableStreams: true } as RTCConfiguration } : {}),
      });
      attachExisting();
      micChanged(room.localParticipant);
      remoteSnapshot();
    },
    disconnect() {
      unbindEarlyReceivers();
      if (perform) pipelines.disconnect();
      void room.disconnect();
    },
    setSubscriptionPermissions(allowed) {
      room.localParticipant.setTrackSubscriptionPermissions(
        false,
        allowed.map((participantIdentity) => ({ participantIdentity, allowAll: true })),
      );
    },
    publications() {
      const list: RemotePublication[] = [];
      for (const participant of room.remoteParticipants.values()) {
        for (const publication of participant.trackPublications.values()) {
          list.push({
            identity: participant.identity,
            sid: publication.trackSid,
            kind: kindOf(publication),
            subscribed: publication.isDesired,
            permitted: publication.permissionStatus !== "not_allowed",
          });
        }
      }
      return list;
    },
    setSubscribed(sid, subscribed) {
      for (const participant of room.remoteParticipants.values()) {
        const publication = participant.trackPublications.get(sid);
        if (publication) {
          if (!subscribed && forced.has(participant.identity)) return;
          publication.setSubscribed(subscribed);
          return;
        }
      }
    },
    async setMicrophoneEnabled(enabled, deviceId) {
      try {
        const microphone = room.localParticipant.getTrackPublication(Track.Source.Microphone)?.audioTrack;
        // Existing publications ignore setMicrophoneEnabled's capture options. Updating a muted
        // track only stores the constraint; unmute then reacquires once, including default fallback.
        if (enabled && microphone?.isMuted) await microphone.setDeviceId({ exact: deviceId ?? "default" });
        await room.localParticipant.setMicrophoneEnabled(enabled, deviceId === null ? undefined : { deviceId: { exact: deviceId } });
        return "ok";
      } catch (error) {
        return toMicResult(error);
      }
    },
    async publishPerformTrack(track) {
      if (!perform) throw new Error("PRF-disabled");
      // The output adapter has one chain per identity. A muted mic publication must not
      // race the perform subscription and replace that chain with a silent track.
      const microphone = room.localParticipant.getTrackPublication(Track.Source.Microphone)?.track;
      if (microphone) await room.localParticipant.unpublishTrack(microphone, true);
      await room.localParticipant.publishTrack(track, {
        name: "perform", source: Track.Source.Microphone, dtx: false, red: false,
        forceStereo: false, audioPreset: { maxBitrate: 64000 },
      });
      let stopped = false, pending: Promise<void> | null = null;
      return () => {
        if (stopped) return Promise.resolve();
        pending ??= Promise.resolve().then(() => room.localParticipant.unpublishTrack(track, false)).then(() => {
          stopped = true;
        }).finally(() => { pending = null; });
        return pending;
      };
    },
    async switchInputDevice(deviceId) {
      try {
        await room.switchActiveDevice("audioinput", deviceId ?? "default");
      } catch {
        // The device vanished in between; the next devicechange falls back to the default.
      }
    },
    startAudio: () => room.startAudio(),
    // The e2e lever (V9 adversarial subscriber) is never in the production bundle: the constant folds and the bundler
    // drops this object (M3 final review M8; checked by grepping the built livekit-room chunk for forceSubscribe).
    debug: IS_PRODUCTION_BUILD
      ? undefined
      : {
          forceSubscribe(identity) {
            forced.add(identity);
            applyForced();
          },
          publicationStatus(identity) {
            const publication = audioOf(identity);
            return publication
              ? { subscription: publication.subscriptionStatus, permission: publication.permissionStatus ?? null }
              : null;
          },
        },
  };
}
