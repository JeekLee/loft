// @vitest-environment jsdom
import { EventEmitter } from "node:events";
import { LocalAudioTrack, LocalParticipant, Track, type RoomOptions } from "livekit-client";
import { beforeEach, expect, it, vi } from "vitest";
import type { VoiceRoomEvents } from "../model/ports";
import { createLiveKitRoom } from "./livekit-room";

const sdk = vi.hoisted(() => ({ participant: null as unknown as LocalParticipant, options: {} as RoomOptions }));
vi.mock("livekit-client", async original => {
  const actual = await original<typeof import("livekit-client")>();
  return { ...actual, Room: class {
    engine = new EventEmitter();
    localParticipant = sdk.participant;
    remoteParticipants = new Map();
    constructor(options: RoomOptions) { sdk.options = options; }
    on() { return this; }
  } };
});

class CaptureTrack extends EventTarget {
  kind = "audio";
  id = "capture";
  label = "Microphone";
  enabled = true;
  muted = false;
  readyState = "live";
  stop = vi.fn(() => { this.readyState = "ended"; });
  getConstraints = () => ({ deviceId: { exact: "usb" } });
  getSettings = () => ({ deviceId: "usb" });
}

beforeEach(() => {
  vi.stubGlobal("MediaStream", class {
    constructor(private tracks: CaptureTrack[]) {}
    getTracks() { return this.tracks; }
    getAudioTracks() { return this.tracks; }
  });
});

it("mute ends real SDK capture; unmute reacquires the selected device without publishing again, including fallback and denial", async () => {
  const capture = new CaptureTrack();
  const replacement = new CaptureTrack();
  const getUserMedia = vi.fn(async () => new MediaStream([new CaptureTrack() as unknown as MediaStreamTrack]));
  getUserMedia.mockResolvedValueOnce(new MediaStream([replacement as unknown as MediaStreamTrack]));
  vi.stubGlobal("navigator", { mediaDevices: { getUserMedia } });
  const track = new LocalAudioTrack(capture as unknown as MediaStreamTrack, capture.getConstraints(), false);
  track.source = Track.Source.Microphone;
  const publication = { audioTrack: track, track, unmute: () => track.unmute(), mute: () => track.mute() };
  // Keep the real LocalParticipant setMicrophoneEnabled/setTrackEnabled implementation;
  // the port fake supplies the already-published microphone, so no SFU is needed.
  const participant = Object.create(LocalParticipant.prototype) as LocalParticipant;
  Object.assign(participant, { getTrackPublication: vi.fn(() => publication), publishTrack: vi.fn(), log: { debug: vi.fn() } });
  sdk.participant = participant;
  const adapter = createLiveKitRoom({} as VoiceRoomEvents, {} as AudioContext);
  // LocalParticipant.publish in 2.23 sets this flag from publishDefaults for audio tracks.
  track.stopOnMute = sdk.options.publishDefaults!.stopMicTrackOnMute!;
  expect(track.stopOnMute).toBe(true);
  expect(await adapter.setMicrophoneEnabled(false, "usb")).toBe("ok");
  expect(capture.readyState).toBe("ended");
  expect(track.isMuted).toBe(true);
  expect(getUserMedia).not.toHaveBeenCalled();
  expect(await adapter.setMicrophoneEnabled(true, "selected-headset")).toBe("ok");
  expect(getUserMedia).toHaveBeenLastCalledWith({ audio: { deviceId: { exact: "selected-headset" } }, video: false });
  expect(track.mediaStreamTrack).toBe(replacement);
  expect(replacement.readyState).toBe("live");
  expect(track.isMuted).toBe(false);
  expect(await adapter.setMicrophoneEnabled(false, "selected-headset")).toBe("ok");
  getUserMedia.mockRejectedValueOnce(Object.assign(new Error("gone"), { name: "OverconstrainedError" }));
  expect(await adapter.setMicrophoneEnabled(true, "gone")).toBe("not_found");
  expect(await adapter.setMicrophoneEnabled(true, null)).toBe("ok");
  expect(getUserMedia).toHaveBeenLastCalledWith({ audio: { deviceId: { exact: "default" } }, video: false });
  await adapter.setMicrophoneEnabled(false, null);
  getUserMedia.mockRejectedValueOnce(Object.assign(new Error("denied"), { name: "NotAllowedError" }));
  expect(await adapter.setMicrophoneEnabled(true, null)).toBe("denied");
  expect(track.isMuted).toBe(true);
  expect(participant.publishTrack).not.toHaveBeenCalled();
  track.stop();
});

it("stop-on-mute leaves user-provided perform tracks owned by the sender", async () => {
  const capture = new CaptureTrack();
  const track = new LocalAudioTrack(capture as unknown as MediaStreamTrack, {}, true);
  track.source = Track.Source.Microphone;
  track.stopOnMute = true;
  await track.mute();
  expect(capture.readyState).toBe("live");
  expect(capture.stop).not.toHaveBeenCalled();
  await track.unmute();
  expect(track.mediaStreamTrack).toBe(capture);
  track.stop();
});
