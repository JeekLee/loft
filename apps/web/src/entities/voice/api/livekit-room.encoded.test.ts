import { expect, it, vi } from "vitest";

import { clientEnv } from "@/shared/config/client-env";

import { createEncodedAudioRegistry } from "../model/encoded-audio";
import type { VoiceRoomEvents } from "../model/ports";
import { createLiveKitRoom } from "./livekit-room";

const sdk = vi.hoisted(() => ({ rooms: [] as FakeRoom[] }));
type FakeRoom = {
  options: object;
  connect: ReturnType<typeof vi.fn>;
  localParticipant: { trackPublications: Map<string, unknown> };
  remoteParticipants: Map<string, unknown>;
  listeners: Map<string, (...args: unknown[]) => void>;
};
vi.mock("livekit-client", async (original) => {
  const actual = await original<typeof import("livekit-client")>();
  return { ...actual, Room: class {
    listeners = new Map();
    localParticipant = { trackPublications: new Map(), getTrackPublication: () => undefined };
    remoteParticipants = new Map();
    constructor(readonly options: FakeRoom["options"]) { sdk.rooms.push(this); }
    on(event: string, fn: (...args: unknown[]) => void) { this.listeners.set(event, fn); return this; }
    connect = vi.fn(async () => {});
    disconnect() { this.listeners.get("disconnected")?.(); }
  } };
});
const events = () => Object.fromEntries(["publicationsChanged", "trackSubscribed", "trackUnsubscribed", "participantLeft", "micChanged", "activeSpeakers", "reconnecting", "reconnected", "disconnected"].map((key) => [key, vi.fn()])) as unknown as VoiceRoomEvents;

it("flag off preserves Room options and never touches RTP endpoints", async () => {
  vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: false });
  const registry = createEncodedAudioRegistry();
  const attach = vi.spyOn(registry, "attachSender");
  const room = createLiveKitRoom(events(), {} as AudioContext, registry);
  const sdkRoom = sdk.rooms.at(-1)!;
  await room.connect("ws://test", "token");
  expect(sdkRoom.options).not.toHaveProperty("rtcConfig");
  expect(sdkRoom.connect).toHaveBeenCalledWith("ws://test", "token", { autoSubscribe: false });
  sdkRoom.listeners.get("localTrackPublished")?.({ trackName: "voice", track: { sender: {} } });
  expect(attach).not.toHaveBeenCalled();
  room.disconnect();
});

it("flag on installs on publish/subscribe/reconnect, releases routes and disconnects pipelines", async () => {
  vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: true });
  const registry = createEncodedAudioRegistry();
  const sender = vi.spyOn(registry, "attachSender").mockImplementation(() => {});
  const receiver = vi.spyOn(registry, "attachReceiver").mockImplementation(() => {});
  const release = vi.spyOn(registry, "releaseReceiver");
  const releaseSender = vi.spyOn(registry, "releaseSender");
  const disconnect = vi.spyOn(registry, "disconnect");
  const room = createLiveKitRoom(events(), {} as AudioContext, registry);
  const sdkRoom = sdk.rooms.at(-1)!;
  await room.connect("ws://test", "token");
  expect(sdkRoom.connect).toHaveBeenCalledWith("ws://test", "token", { autoSubscribe: false, rtcConfig: { encodedInsertableStreams: true } });
  const endpoint = { createEncodedStreams: vi.fn() };
  const local = { kind: "audio", trackName: "perform", track: { sender: endpoint } };
  const participant = { identity: "alice", getTrackPublication: () => undefined, trackPublications: new Map() };
  const remote = { kind: "audio", trackName: "perform", trackSid: "sid", track: { kind: "audio", receiver: endpoint, mediaStreamTrack: {} } };
  sdkRoom.listeners.get("localTrackPublished")?.(local);
  expect(sender).toHaveBeenCalledWith(endpoint, "perform");
  sdkRoom.listeners.get("trackSubscribed")?.(remote.track, remote, participant);
  expect(receiver).toHaveBeenCalledWith(endpoint, "alice", "perform");
  sdkRoom.localParticipant.trackPublications.set("local", local);
  participant.trackPublications.set("remote", remote);
  sdkRoom.remoteParticipants.set("alice", participant);
  sdkRoom.listeners.get("reconnected")?.();
  expect(sender).toHaveBeenCalledTimes(2);
  expect(receiver).toHaveBeenCalledTimes(2);
  sdkRoom.listeners.get("trackUnsubscribed")?.(remote.track, remote, participant);
  expect(release).toHaveBeenCalledWith(endpoint);
  local.track.sender = undefined as unknown as typeof endpoint;
  sdkRoom.listeners.get("localTrackUnpublished")?.(local);
  expect(releaseSender).toHaveBeenCalledWith(endpoint);
  room.disconnect();
  expect(disconnect).toHaveBeenCalled();
});
