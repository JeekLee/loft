/** Hermetic browser fixture: real SDK capture; only the SFU publication boundary is supplied. */
import { createLocalAudioTrack, LocalTrackPublication, Room, Track } from "livekit-client";
import { createLiveKitRoom } from "./livekit-room";
import type { VoiceRoomEvents } from "../model/ports";
import { clientEnv } from "@/shared/config/client-env";

export function createMicReleaseFixture() {
  if (!clientEnv.isDev) throw new Error("Test fixture is dev-only");
  let sdkRoom!: Room;
  const original = Room.prototype.on;
  // eslint-disable-next-line @typescript-eslint/no-this-alias -- Observe the real Room constructed by the adapter.
  Room.prototype.on = function (...args) { sdkRoom = this; return original.apply(this, args); };
  const noop = () => {};
  const events: VoiceRoomEvents = { micChanged: noop, publicationsChanged: noop, participantLeft: noop,
    activeSpeakers: noop, trackSubscribed: noop, trackUnsubscribed: noop, reconnecting: noop, reconnected: noop, disconnected: noop };
  let adapter: ReturnType<typeof createLiveKitRoom>;
  try { adapter = createLiveKitRoom(events, new AudioContext()); }
  finally { Room.prototype.on = original; }
  let publication: LocalTrackPublication | undefined;
  const captures: MediaStreamTrack[] = [];
  return {
    async enable() {
      if (!publication) {
        const track = await createLocalAudioTrack();
        track.source = Track.Source.Microphone;
        // Mirrors the SDK's publish step; capture, mute, restart and device constraints stay real.
        track.stopOnMute = sdkRoom.options.publishDefaults?.stopMicTrackOnMute ?? false;
        const info = { sid: "mic-fixture", name: "microphone", source: 2, type: 0, muted: false } as ConstructorParameters<typeof LocalTrackPublication>[1];
        publication = new LocalTrackPublication(Track.Kind.Audio, info, track);
        sdkRoom.localParticipant.trackPublications.set(publication.trackSid, publication);
        sdkRoom.localParticipant.audioTrackPublications.set(publication.trackSid, publication);
      } else {
        const result = await adapter.setMicrophoneEnabled(true, null);
        if (result !== "ok") throw new Error(result);
      }
      captures.push(publication.audioTrack!.mediaStreamTrack);
    },
    disable: () => adapter.setMicrophoneEnabled(false, null),
    states: () => captures.map(track => ({ id: track.id, readyState: track.readyState })),
  };
}
