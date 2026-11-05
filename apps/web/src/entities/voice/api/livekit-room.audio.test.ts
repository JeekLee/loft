// @vitest-environment jsdom
import { ConnectionState, LocalParticipant, Room } from "livekit-client";
import { expect, it, vi } from "vitest";

// eslint-disable-next-line boundaries/element-types -- Integration test exercises the real SDK and mp3 adapter together.
import { createAudioElementPlayer } from "@/features/playback-player";
import { sharedAudio } from "@/shared/lib/audio";

import { createWebAudioOutput } from "../lib/web-audio-output";
import type { VoiceRoomEvents } from "../model/ports";
import { createLiveKitRoom } from "./livekit-room";

it("the real SDK Room shares the sole 48 kHz context with voice and perform mp3, and disconnect leaves it running (R41)", async () => {
  const contexts: InstrumentedContext[] = [];
  const node = () => ({ connect: vi.fn((next: unknown) => next), disconnect: vi.fn() });
  class InstrumentedContext extends EventTarget {
    state = "running";
    destination = node();
    currentTime = 0;
    createGain = () => ({ ...node(), gain: { value: 1, setTargetAtTime: vi.fn() } });
    createAnalyser = () => node();
    createMediaElementSource = vi.fn(() => node());
    createMediaStreamSource = vi.fn(() => node());
    resume = vi.fn(async () => {});
    close = vi.fn(async () => { this.state = "closed"; });
    constructor(readonly options?: AudioContextOptions) { super(); contexts.push(this); }
  }
  vi.stubGlobal("AudioContext", InstrumentedContext);
  vi.stubGlobal("MediaStream", class { constructor(readonly tracks: MediaStreamTrack[]) {} });
  const element = () => ({ setAttribute: vi.fn(), addEventListener: vi.fn(), play: vi.fn(async () => {}), pause: vi.fn(),
    removeAttribute: vi.fn(), load: vi.fn(), paused: false }) as unknown as HTMLAudioElement;
  const voice = createWebAudioOutput({ analysers: false, sharedContext: () => sharedAudio.context(), destination: () => sharedAudio.master(), createElement: element });
  const mp3 = createAudioElementPlayer({ audio: sharedAudio, createElement: element });
  const performMp3 = createAudioElementPlayer({ audio: sharedAudio, output: "shared-context", createElement: element });
  voice.attach("remote", { id: "remote" } as MediaStreamTrack);
  voice.setGain("remote", 1);
  mp3.load("test.mp3", 0);
  mp3.play();
  expect(contexts[0]?.createMediaElementSource).not.toHaveBeenCalled();
  performMp3.load("perform.mp3", 0);
  performMp3.play();
  // Observe the real Room; only Web Audio/HTML media devices are instrumented, never the SDK constructor.
  const on = vi.spyOn(Room.prototype, "on");
  const participantContext = vi.spyOn(LocalParticipant.prototype, "setAudioContext");
  const disconnected = vi.fn();
  const adapter = await createLiveKitRoom({ publicationsChanged: vi.fn(), trackSubscribed: vi.fn(),
    trackUnsubscribed: vi.fn(), participantLeft: vi.fn(), micChanged: vi.fn(), activeSpeakers: vi.fn(),
    reconnecting: vi.fn(), reconnected: vi.fn(), disconnected } satisfies VoiceRoomEvents, sharedAudio.context());
  const room = on.mock.instances.find((instance) => instance instanceof Room)!;
  // SDK's public simulation puts it in the connected lifecycle without a network/SFU.
  await room.simulateParticipants({ publish: { audio: false, video: false }, participants: { count: 1 } });
  await adapter.startAudio();
  // Assert the real voice graph edge, not just context identity: source → voice gain → shared master.
  const sourceNode = contexts[0]!.createMediaStreamSource.mock.results[0]!.value;
  const voiceGain = sourceNode.connect.mock.calls[0]![0] as { connect: ReturnType<typeof vi.fn> };
  expect(voiceGain.connect).toHaveBeenCalledWith(sharedAudio.master());
  expect(voiceGain.connect).not.toHaveBeenCalledWith(contexts[0]!.destination);
  expect(contexts).toHaveLength(1);
  expect(contexts[0]?.options).toEqual({ sampleRate: 48_000 });
  expect(room.options.webAudioMix).toEqual({ audioContext: sharedAudio.context() });
  expect(participantContext).toHaveBeenLastCalledWith(sharedAudio.context());
  expect(contexts[0]?.createMediaStreamSource).toHaveBeenCalledTimes(1);
  expect(contexts[0]?.createMediaElementSource).toHaveBeenCalledTimes(1);
  adapter.disconnect();
  await vi.waitFor(() => expect(room.state).toBe(ConnectionState.Disconnected));
  expect(disconnected).toHaveBeenCalledWith("client");
  await adapter.startAudio();
  voice.dispose();
  mp3.dispose();
  performMp3.dispose();
  expect(contexts).toHaveLength(1);
  expect(contexts[0]?.close).not.toHaveBeenCalled();
  expect(sharedAudio.context().state).toBe("running");
});
