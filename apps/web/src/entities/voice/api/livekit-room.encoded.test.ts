import { EventEmitter } from "node:events";
import { EngineEvent } from "livekit-client";
import { beforeEach, expect, it, vi } from "vitest";
import { stubChromiumCapabilities } from "@/shared/lib/browser-support.fixture";

import { clientEnv } from "@/shared/config/client-env";

import { createEncodedAudioRegistry } from "../model/encoded-audio";
import type { VoiceRoomEvents } from "../model/ports";
import { createLiveKitRoom } from "./livekit-room";

beforeEach(stubChromiumCapabilities);

const sdk = vi.hoisted(() => ({ rooms: [] as FakeRoom[] }));
type FakeRoom = {
  options: object;
  engine: EventEmitter;
  connect: ReturnType<typeof vi.fn>;
  localParticipant: { trackPublications: Map<string, unknown>; getTrackPublication: ReturnType<typeof vi.fn>; publishTrack: ReturnType<typeof vi.fn>; unpublishTrack: ReturnType<typeof vi.fn> };
  remoteParticipants: Map<string, unknown>;
  listeners: Map<string, (...args: unknown[]) => void>;
};
vi.mock("livekit-client", async (original) => {
  const actual = await original<typeof import("livekit-client")>();
  return { ...actual, Room: class {
    engine = new EventEmitter();
    listeners = new Map();
    localParticipant = { trackPublications: new Map(), getTrackPublication: vi.fn<() => { track: MediaStreamTrack } | undefined>(() => undefined), publishTrack: vi.fn(async () => {}), unpublishTrack: vi.fn(async () => {}) };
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
  const pipelines = registry.createScope();
  vi.spyOn(registry, "createScope").mockReturnValue(pipelines);
  const attach = vi.spyOn(pipelines, "attachSender");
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
  const pipelines = registry.createScope();
  vi.spyOn(registry, "createScope").mockReturnValue(pipelines);
  const sender = vi.spyOn(pipelines, "attachSender").mockImplementation(() => {});
  const receiver = vi.spyOn(pipelines, "attachReceiver").mockImplementation(() => {});
  const release = vi.spyOn(pipelines, "releaseReceiver");
  const releaseSender = vi.spyOn(pipelines, "releaseSender");
  const disconnect = vi.spyOn(pipelines, "disconnect");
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

it("stale room cleanup cannot stop replacement room pipelines or shared hooks", async () => {
  vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: true });
  vi.stubGlobal("RTCEncodedAudioFrame", class {
    data: ArrayBuffer;
    constructor(original: RTCEncodedAudioFrame) { this.data = original.data.slice(0); }
  });
  const endpoint = () => {
    let input!: ReadableStreamDefaultController<RTCEncodedAudioFrame>;
    const output: RTCEncodedAudioFrame[] = [];
    return {
      createEncodedStreams: vi.fn(() => ({
        readable: new ReadableStream<RTCEncodedAudioFrame>({ start: (controller) => { input = controller; } }),
        writable: new WritableStream<RTCEncodedAudioFrame>({ write: (frame) => { output.push(frame); } }),
      })),
      output,
      push: (value: number) => input.enqueue({ data: new Uint8Array([value]).buffer } as RTCEncodedAudioFrame),
    };
  };
  const registry = createEncodedAudioRegistry();
  const senderHook = vi.fn((frame: RTCEncodedAudioFrame) => {
    const bytes = new Uint8Array(frame.data);
    bytes[0] = bytes[0]! + 1;
  });
  const receiverHook = vi.fn();
  registry.setSenderTransform("perform", senderHook);
  registry.setReceiverTap("alice", "perform", receiverHook);
  const a = createLiveKitRoom(events(), {} as AudioContext, registry);
  const sdkA = sdk.rooms.at(-1)!;
  let resolveA!: () => void;
  sdkA.connect.mockImplementationOnce(() => new Promise<void>((resolve) => { resolveA = resolve; }));
  const pendingA = a.connect("ws://test", "a");
  // A already has endpoints when its pending connection becomes stale.
  const oldSender = endpoint();
  sdkA.listeners.get("localTrackPublished")?.({ trackName: "perform", track: { sender: oldSender } });
  const b = createLiveKitRoom(events(), {} as AudioContext, registry);
  const sdkB = sdk.rooms.at(-1)!;
  await b.connect("ws://test", "b");
  const sender = endpoint();
  const receiver = endpoint();
  const local = { trackName: "perform", track: { sender } };
  const track = { kind: "audio", receiver, mediaStreamTrack: {} };
  const publication = { trackName: "perform", trackSid: "sid" };
  const participant = { identity: "alice" };
  sdkB.listeners.get("localTrackPublished")?.(local);
  sdkB.listeners.get("trackSubscribed")?.(track, publication, participant);
  sender.push(1);
  receiver.push(2);
  await vi.waitFor(() => expect(sender.output.length + receiver.output.length).toBe(2));
  // Mirrors the session's generation-guard cleanup when A's old connect finally resolves.
  resolveA();
  await pendingA;
  a.disconnect();
  // Also exercise a delayed Disconnected event from that old SDK instance.
  sdkA.listeners.get("disconnected")?.();
  sender.push(3);
  receiver.push(4);
  await vi.waitFor(() => expect(sender.output.length + receiver.output.length).toBe(4));
  expect(senderHook).toHaveBeenCalledTimes(2);
  expect(receiverHook).toHaveBeenCalledTimes(2);
  expect(new Uint8Array(sender.output[1]!.data)[0]).toBe(4);
  expect(new Uint8Array(receiver.output[1]!.data)[0]).toBe(4);
  sdkB.listeners.get("localTrackPublished")?.(local);
  sdkB.listeners.get("trackSubscribed")?.(track, publication, participant);
  expect(sender.createEncodedStreams).toHaveBeenCalledOnce();
  expect(receiver.createEncodedStreams).toHaveBeenCalledOnce();
  b.disconnect();
  registry.dispose();
});

it("publishes mono perform without DTX/RED and unpublishes exactly once without stopping caller's track", async () => {
  vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: true });
  const room = createLiveKitRoom(events(), {} as AudioContext);
  const track = { stop: vi.fn() } as unknown as MediaStreamTrack;
  const cleanup = await room.publishPerformTrack!(track);
  const local = sdk.rooms.at(-1)!.localParticipant;
  expect(local.publishTrack).toHaveBeenCalledWith(track, expect.objectContaining({ name: "perform", source: "microphone", dtx: false, red: false, forceStereo: false }));
  await cleanup(); await cleanup();
  expect(local.unpublishTrack).toHaveBeenCalledExactlyOnceWith(track, false);
  expect(track.stop).not.toHaveBeenCalled();
});

it("removes the ordinary microphone publication before publishing perform (one remote output per identity)", async () => {
  vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: true });
  const room = createLiveKitRoom(events(), {} as AudioContext);
  const local = sdk.rooms.at(-1)!.localParticipant;
  const microphone = {} as MediaStreamTrack;
  local.getTrackPublication.mockReturnValue({ track: microphone });
  const cleanup = await room.publishPerformTrack!({} as MediaStreamTrack);
  expect(local.unpublishTrack).toHaveBeenCalledWith(microphone, true);
  expect(local.unpublishTrack.mock.invocationCallOrder[0]).toBeLessThan(local.publishTrack.mock.invocationCallOrder[0]!);
  await cleanup();
});

it("awaits concurrent unpublish and permits retry after rejection", async () => {
  vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: true });
  const room = createLiveKitRoom(events(), {} as AudioContext);
  const local = sdk.rooms.at(-1)!.localParticipant;
  const cleanup = await room.publishPerformTrack!({} as MediaStreamTrack);
  let reject!: (error: Error) => void;
  local.unpublishTrack.mockImplementationOnce(() => new Promise<void>((_resolve, fail) => { reject = fail; }));
  const first = cleanup(), second = cleanup();
  let finished = false; void second.then(() => { finished = true; }, () => {});
  await Promise.resolve(); expect(finished).toBe(false); expect(local.unpublishTrack).toHaveBeenCalledOnce();
  reject(new Error("unpublish rejected"));
  await expect(first).rejects.toThrow("unpublish rejected"); await expect(second).rejects.toThrow("unpublish rejected");
  await cleanup(); await cleanup(); expect(local.unpublishTrack).toHaveBeenCalledTimes(2);
});

it.each(["RTCRtpSender", "RTCRtpReceiver"])("missing %s legacy API keeps ordinary voice connect free of the per-PC flag", async (api) => {
  vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: true });
  vi.stubGlobal(api, { prototype: {} });
  vi.stubGlobal("RTCRtpScriptTransform", function () {});
  const registry = createEncodedAudioRegistry();
  const pipelines = registry.createScope();
  vi.spyOn(registry, "createScope").mockReturnValue(pipelines);
  const sender = vi.spyOn(pipelines, "attachSender");
  const receiver = vi.spyOn(pipelines, "attachReceiver").mockImplementation(() => {});
  const room = createLiveKitRoom(events(), {} as AudioContext, registry);
  await room.connect("ws://test", "token");
  const sdkRoom = sdk.rooms.at(-1)!;
  expect(sdkRoom.connect).toHaveBeenCalledWith("ws://test", "token", { autoSubscribe: false });
  sdkRoom.listeners.get("localTrackPublished")?.({ trackName: "voice", track: { sender: {} } });
  sdkRoom.listeners.get("trackSubscribed")?.({ kind: "audio", receiver: {}, mediaStreamTrack: {} }, { trackName: "voice", trackSid: "sid" }, { identity: "other" });
  expect(sender).not.toHaveBeenCalled();
  if (api === "RTCRtpReceiver") expect(receiver).not.toHaveBeenCalled();
  else expect(receiver).toHaveBeenCalledOnce();
  room.disconnect();
});

it("missing decoder keeps pass-through on every receiver when the legacy PC flag is set", async () => {
  vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: true });
  vi.stubGlobal("AudioDecoder", undefined);
  const registry = createEncodedAudioRegistry();
  const pipelines = registry.createScope();
  vi.spyOn(registry, "createScope").mockReturnValue(pipelines);
  const receiver = vi.spyOn(pipelines, "attachReceiver").mockImplementation(() => {});
  const room = createLiveKitRoom(events(), {} as AudioContext, registry);
  await room.connect("ws://test", "token");
  const sdkRoom = sdk.rooms.at(-1)!;
  expect(sdkRoom.connect).toHaveBeenCalledWith("ws://test", "token", { autoSubscribe: false, rtcConfig: { encodedInsertableStreams: true } });
  const endpoint = {};
  sdkRoom.listeners.get("trackSubscribed")?.({ kind: "audio", receiver: endpoint, mediaStreamTrack: {} }, { trackName: "voice", trackSid: "sid" }, { identity: "other" });
  expect(receiver).toHaveBeenCalledWith(endpoint, "other", "voice");
  room.disconnect();
});


it("prepares standard audio receivers at the native track event before LiveKit subscription routing", () => {
  vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: true });
  vi.stubGlobal("RTCRtpReceiver", { prototype: {} });
  vi.stubGlobal("RTCRtpScriptTransform", class {});
  const registry = createEncodedAudioRegistry(), scope = registry.createScope();
  vi.spyOn(registry, "createScope").mockReturnValue(scope);
  const prepare = vi.spyOn(scope, "prepareReceiver").mockImplementation(() => {});
  const route = vi.spyOn(scope, "attachReceiver").mockImplementation(() => {});
  const room = createLiveKitRoom(events(), {} as AudioContext, registry), sdkRoom = sdk.rooms.at(-1)!;
  const receiver = {};
  const downstream = vi.fn();
  const transport = { onTrack: downstream };
  sdkRoom.engine.emit(EngineEvent.TransportsCreated, {}, transport);
  transport.onTrack({ track: { kind: "audio" }, streams: [], receiver });
  expect(prepare).toHaveBeenCalledWith(receiver);
  sdkRoom.listeners.get("trackSubscribed")?.({ kind: "audio", receiver }, { trackName: "perform" }, { identity: "alice" });
  expect(route).toHaveBeenCalledWith(receiver, "alice", "perform");
  expect(prepare.mock.invocationCallOrder[0]).toBeLessThan(route.mock.invocationCallOrder[0]!);
  transport.onTrack({ track: { kind: "video" }, streams: [], receiver: {} });
  expect(prepare).toHaveBeenCalledOnce();
  expect(downstream).toHaveBeenCalledTimes(2);
  room.disconnect(); registry.dispose();
  expect(transport.onTrack).toBe(downstream);
});

 it("retires two transport generations on one engine and ignores a saved old callback", () => {
  vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: true });
  vi.stubGlobal("RTCRtpReceiver", { prototype: {} });
  vi.stubGlobal("RTCRtpScriptTransform", class {});
  const workers: { onerror?: () => void; terminate: ReturnType<typeof vi.fn> }[] = [];
  const ports: { close: ReturnType<typeof vi.fn> }[] = [];
  vi.stubGlobal("Worker", class { terminate = vi.fn(); constructor() { workers.push(this); } });
  vi.stubGlobal("MessageChannel", class {
    port1 = { close: vi.fn(), postMessage: vi.fn(), onmessage: null }; port2 = {};
    constructor() { ports.push(this.port1); }
  });
  const registry = createEncodedAudioRegistry(), scope = registry.createScope();
  const failed = vi.fn(); registry.setReceiverTap("p", "perform", vi.fn(), failed);
  vi.spyOn(registry, "createScope").mockReturnValue(scope);
  const retire = vi.spyOn(scope, "retireReceivers");
  const prepare = vi.spyOn(scope, "prepareReceiver");
  const room = createLiveKitRoom(events(), {} as AudioContext, registry), sdkRoom = sdk.rooms.at(-1)!;
  const original = vi.fn(), first = { onTrack: original }, second = { onTrack: vi.fn() };
  sdkRoom.engine.emit(EngineEvent.TransportsCreated, {}, first);
  const stale = first.onTrack;
  const oldReceiver = {};
  stale({ track: { kind: "audio" }, receiver: oldReceiver });
  scope.attachReceiver(oldReceiver, "p", "perform");
  const oldError = workers[0]!.onerror!;
  sdkRoom.engine.emit(EngineEvent.TransportsCreated, {}, second);
  expect(first.onTrack).toBe(original);
  expect(workers[0]!.terminate).toHaveBeenCalledOnce();
  expect(ports[0]!.close).toHaveBeenCalledOnce();
  expect(retire).toHaveBeenCalledTimes(2);
  stale({ track: { kind: "audio" }, receiver: {} });
  expect(prepare).toHaveBeenCalledOnce();
  const newReceiver = {};
  second.onTrack({ track: { kind: "audio" }, receiver: newReceiver });
  scope.attachReceiver(newReceiver, "p", "perform"); oldError();
  expect(failed).not.toHaveBeenCalled();
  expect(workers[1]!.terminate).not.toHaveBeenCalled();
  expect(prepare).toHaveBeenCalledTimes(2);
  room.disconnect(); registry.dispose();
});
