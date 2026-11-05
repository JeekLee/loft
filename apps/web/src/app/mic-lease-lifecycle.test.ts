import { describe, expect, it } from "vitest";

import { createVoiceSession, type VoiceRoom } from "@/entities/voice";
import { createWorld } from "@/entities/world";
import { createTalkbackHold } from "@/features/talkback";

const flush = async () => {
  for (let i = 0; i < 20; i++) await Promise.resolve();
};
async function setup() {
  let finish!: () => void;
  let defer = true;
  let enabled = false;
  const room: VoiceRoom = {
    connect: async () => {},
    disconnect: () => {},
    setSubscriptionPermissions: () => {},
    publications: () => [],
    setSubscribed: () => {},
    setMicrophoneEnabled: async (on) => {
      if (on && defer) {
        defer = false;
        await new Promise<void>((resolve) => {
          finish = resolve;
        });
      }
      enabled = on;
      return "ok";
    },
    switchInputDevice: async () => {},
    startAudio: async () => {},
  };
  const voice = createVoiceSession({
    positions: createWorld({ now: () => 0 }).store,
    createRoom: () => room,
    fetchToken: async () => ({ token: "token", url: "wss://test" }),
    audio: {
      attach: () => {},
      detach: () => {},
      setGain: () => {},
      canPlayback: () => true,
      onPlaybackChange: () => () => {},
      resume: async () => {},
      rms: () => null,
      dispose: () => {},
    },
    devices: {
      available: () => true,
      list: async () => [],
      onChange: () => () => {},
      requestPermission: async () => "granted",
    },
    storage: null,
    onUnauthorized: () => {},
    schedule: () => () => {},
    random: () => 0.5,
  });
  voice.worldJoined("me");
  await flush();
  const errors: string[] = [];
  const controller = () =>
    createTalkbackHold({
      acquire: () => voice.acquireMicLease("talkback"),
      send: () => {},
      feedback: (result, phase) => errors.push(`${phase}:${result}`),
    });
  return { voice, controller, complete: () => finish(), enabled: () => enabled, errors };
}

describe("two controllers sharing the persistent real voice session", () => {
  it("delayed permission across item replacement cannot turn off the newer held microphone", async () => {
    const s = await setup();
    const oldItem = s.controller();
    const newItem = s.controller();
    oldItem.press();
    await flush();
    oldItem.release();
    newItem.press();
    s.complete();
    await oldItem.settled();
    await newItem.settled();
    expect(s.enabled()).toBe(true);
    expect(s.voice.store.getState().mic).toBe("on");
    newItem.release();
    await newItem.settled();
    expect(s.enabled()).toBe(false);
    expect(s.errors).toEqual([]);
    s.voice.dispose();
  });
  it("stage teardown with delayed permission cannot restore over a newer perform suspension", async () => {
    const s = await setup();
    const oldStage = s.controller();
    oldStage.press();
    await flush();
    oldStage.release();
    const nextOwner = s.voice.acquireMicLease("perform", "suspend");
    s.complete();
    await oldStage.settled();
    const lease = await nextOwner;
    expect(lease.result).toBe("on");
    expect(s.enabled()).toBe(false);
    await lease.release();
    expect(s.enabled()).toBe(false);
    expect(s.errors).toEqual([]);
    s.voice.dispose();
  });
});
