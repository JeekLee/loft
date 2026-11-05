import { create, VoiceAudibleSetSchema } from "@loft/protocol";
import { describe, expect, it, vi } from "vitest";
import { createStore } from "zustand/vanilla";

import { ApiError } from "@/shared/api/http";

import type {
  ActiveSpeaker,
  AudioOutput,
  InputDevice,
  MicResult,
  PositionSnapshot,
  VoiceRoom,
  VoiceRoomEvents,
  VoiceToken,
} from "./ports";
import { mutedKey } from "./preferences";
import type { RemotePublication } from "./subscriptions";
import { createVoiceSession, type VoiceSessionOptions } from "./voice-session";

const ME = "me";

const audibleSet = (version: number, audible: string[], sameRoom: string[] = []) =>
  create(VoiceAudibleSetSchema, {
    version: BigInt(version),
    audibleParticipantIds: audible,
    allowedListenerIds: audible,
    sameRoomParticipantIds: sameRoom,
    fullGainRadiusPx: 64,
    enterRadiusPx: 160,
    leaveRadiusPx: 192,
  });

/** Manual timers on a fake clock. */
function fakeTimers() {
  let time = 0;
  let timers: { at: number; fn: () => void; id: number }[] = [];
  let nextId = 1;
  return {
    now: () => time,
    schedule(fn: () => void, ms: number) {
      const id = nextId++;
      timers.push({ at: time + ms, fn, id });
      return () => {
        timers = timers.filter((t) => t.id !== id);
      };
    },
    advance(ms: number) {
      const end = time + ms;
      for (;;) {
        const due = timers.filter((t) => t.at <= end).sort((a, b) => a.at - b.at)[0];
        if (!due) break;
        timers = timers.filter((t) => t !== due);
        time = due.at;
        due.fn();
      }
      time = end;
    },
    pending: () => timers.length,
  };
}

/** A fake LiveKit room: publications, permission history and a log of the calls in order. */
function fakeRoom(events: VoiceRoomEvents, control: RoomControl) {
  const state = {
    events,
    log: [] as string[],
    permissions: [] as string[][],
    pubs: [] as RemotePublication[],
    connectArgs: null as [string, string] | null,
  };
  const methods = {
    async connect(url: string, token: string) {
      state.log.push("connect");
      state.connectArgs = [url, token];
      if (control.connectError) throw control.connectError;
      await control.connectGate;
    },
    disconnect: vi.fn(() => void state.log.push("disconnect")),
    setSubscriptionPermissions(allowed: readonly string[]) {
      state.log.push(`permissions:${[...allowed].sort().join(",")}`);
      state.permissions.push([...allowed].sort());
    },
    publications: (): RemotePublication[] => state.pubs.map((p) => ({ ...p })),
    setSubscribed(sid: string, subscribed: boolean) {
      const pub = state.pubs.find((p) => p.sid === sid);
      if (pub) pub.subscribed = subscribed;
      state.log.push(`${subscribed ? "sub" : "unsub"}:${sid}`);
    },
    setMicrophoneEnabled: vi.fn(async (enabled: boolean, deviceId: string | null): Promise<MicResult> => {
      state.log.push(`mic:${enabled}:${deviceId ?? "default"}`);
      if (!enabled) return "ok";
      return control.micResults.shift() ?? "ok";
    }),
    switchInputDevice: vi.fn(async (deviceId: string | null) => {
      state.log.push(`switch:${deviceId ?? "default"}`);
    }),
    startAudio: vi.fn(async () => {}),
    /** Test helper: a remote participant publishes a track. */
    publish(identity: string, kind: RemotePublication["kind"] = "audio") {
      state.pubs.push({ identity, sid: `${identity}-${kind}`, kind, subscribed: false });
      events.publicationsChanged();
    },
    /** Test helper: LiveKit delivered the subscribed track. */
    deliver(identity: string) {
      events.trackSubscribed(identity, `${identity}-audio`, { id: `track-${identity}` } as MediaStreamTrack);
    },
    subscribedIds: (): string[] =>
      state.pubs
        .filter((p) => p.subscribed)
        .map((p) => p.identity)
        .sort(),
  } satisfies VoiceRoom & Record<string, unknown>;
  return Object.assign(state, methods);
}

type RoomControl = { connectError: Error | null; connectGate: Promise<void>; micResults: MicResult[] };

function fakeAudio() {
  const listeners = new Set<() => void>();
  const state = {
    attached: new Map<string, MediaStreamTrack>(),
    gains: new Map<string, number>(),
    playback: true,
  };
  const methods = {
    attach: (identity: string, track: MediaStreamTrack) => void state.attached.set(identity, track),
    detach: (identity: string) => {
      state.attached.delete(identity);
      state.gains.delete(identity);
    },
    setGain: (identity: string, gain: number) => void state.gains.set(identity, gain),
    canPlayback: () => state.playback,
    onPlaybackChange: (listener: () => void) => {
      listeners.add(listener);
      return () => void listeners.delete(listener);
    },
    resume: vi.fn(async () => {
      state.playback = true;
      listeners.forEach((l) => l());
    }),
    rms: (identity: string) => (state.attached.has(identity) ? 0.5 : null),
    dispose: vi.fn(),
    block() {
      state.playback = false;
      listeners.forEach((l) => l());
    },
  } satisfies AudioOutput & Record<string, unknown>;
  return Object.assign(state, methods);
}

function fakeDevices(initial: InputDevice[] = [{ deviceId: "default", label: "" }]) {
  const listeners = new Set<() => void>();
  const devices = {
    list: initial,
    isAvailable: true,
    /** What the browser answers to the permission prompt; granting reveals labels. */
    permission: "granted" as "granted" | "denied" | "unavailable",
    available: () => devices.isAvailable,
    requestPermission: vi.fn(async () => {
      if (devices.permission === "granted")
        devices.list = devices.list.map((d, i) => ({ ...d, label: d.label || `Mic ${i}` }));
      return devices.permission;
    }),
    async listDevices() {
      return devices.list;
    },
    onChange: (listener: () => void) => {
      listeners.add(listener);
      return () => void listeners.delete(listener);
    },
    change(next: InputDevice[]) {
      devices.list = next;
      listeners.forEach((l) => l());
    },
  };
  return devices;
}

function memoryStorage() {
  const data = new Map<string, string>();
  return {
    data,
    getItem: (key: string) => data.get(key) ?? null,
    setItem: (key: string, value: string) => void data.set(key, value),
    removeItem: (key: string) => void data.delete(key),
  };
}

const flush = async () => {
  for (let i = 0; i < 10; i++) await Promise.resolve();
};

function setup(overrides: Partial<VoiceSessionOptions> = {}, seed: Record<string, string> = {}) {
  const timers = fakeTimers();
  const control: RoomControl = { connectError: null, connectGate: Promise.resolve(), micResults: [] };
  const rooms: ReturnType<typeof fakeRoom>[] = [];
  const audio = fakeAudio();
  const devices = fakeDevices();
  const storage = memoryStorage();
  for (const [key, value] of Object.entries(seed)) storage.data.set(key, value);
  const positions = createStore<PositionSnapshot>()(() => ({ selfUserId: ME, positions: {} }));
  const tokens: (VoiceToken | Error)[] = [];
  const fetchToken = vi.fn(async () => {
    const next = tokens.shift() ?? { token: `t${fetchToken.mock.calls.length}`, url: "wss://lk.test" };
    if (next instanceof Error) throw next;
    return next;
  });
  const onUnauthorized = vi.fn();
  const voice = createVoiceSession({
    createRoom: (events) => {
      const room = fakeRoom(events, control);
      rooms.push(room);
      return room;
    },
    fetchToken,
    audio,
    devices: {
      available: devices.available,
      list: () => devices.listDevices(),
      onChange: devices.onChange,
      requestPermission: () => devices.requestPermission(),
    },
    storage,
    positions,
    onUnauthorized,
    schedule: timers.schedule,
    random: () => 1,
    ...overrides,
  });
  const room = () => {
    const last = rooms.at(-1);
    if (!last) throw new Error("no room yet");
    return last;
  };
  /** Joined the world and connected to LiveKit. */
  const joined = async () => {
    voice.worldJoined(ME);
    await flush();
    return room();
  };
  return {
    voice,
    timers,
    control,
    rooms,
    room,
    audio,
    devices,
    storage,
    positions,
    tokens,
    fetchToken,
    onUnauthorized,
    joined,
  };
}

describe("voice session: connection lifecycle", () => {
  it("does nothing before the world join", async () => {
    const { voice, fetchToken, rooms } = setup();
    await flush();
    expect(fetchToken).not.toHaveBeenCalled();
    expect(rooms).toHaveLength(0);
    expect(voice.store.getState().status).toBe("off");
  });

  it("joins after the world join: token, connect, and allows nobody before anything else", async () => {
    const { voice, joined, fetchToken } = setup();
    const room = await joined();
    expect(fetchToken).toHaveBeenCalledTimes(1);
    expect(room.connectArgs).toEqual(["wss://lk.test", "t1"]);
    // Allowed nobody before connect (stored, sent on Connected) and again right after.
    expect(room.log).toEqual(["permissions:", "connect", "permissions:"]);
    expect(voice.store.getState().status).toBe("connected");
    expect(voice.store.getState().mic).toBe("off");
    expect(room.setMicrophoneEnabled).not.toHaveBeenCalled();
  });

  it("joins once per world session (a resync or a second joined signal does not reconnect)", async () => {
    const { voice, joined, fetchToken } = setup();
    await joined();
    voice.worldJoined(ME);
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(1);
  });

  it("leave() disconnects and stops; a later join connects again", async () => {
    const { voice, joined, fetchToken, rooms } = setup();
    const room = await joined();
    voice.leave();
    expect(room.disconnect).toHaveBeenCalled();
    expect(voice.store.getState().status).toBe("off");
    room.events.disconnected("client");
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(1);
    voice.worldJoined(ME);
    await flush();
    expect(rooms).toHaveLength(2);
  });

  it("leave() while the token is being fetched creates no room", async () => {
    let release: (token: VoiceToken) => void = () => {};
    const { voice, rooms } = setup({ fetchToken: () => new Promise<VoiceToken>((resolve) => (release = resolve)) });
    voice.worldJoined(ME);
    voice.leave();
    release({ token: "t", url: "wss://lk.test" });
    await flush();
    expect(rooms).toHaveLength(0);
    expect(voice.store.getState().status).toBe("off");
  });

  it("leave() while connecting disconnects the room it was connecting", async () => {
    const { voice, control, rooms } = setup();
    let open: () => void = () => {};
    control.connectGate = new Promise<void>((resolve) => (open = resolve));
    voice.worldJoined(ME);
    await flush();
    voice.leave();
    open();
    await flush();
    expect(rooms[0]?.disconnect).toHaveBeenCalled();
    expect(voice.store.getState().status).toBe("off");
  });

  it("a duplicate identity (another tab) is not rejoined until the next world join", async () => {
    const { voice, joined, timers, fetchToken, rooms } = setup();
    const room = await joined();
    room.events.disconnected("duplicate_identity");
    expect(voice.store.getState().status).toBe("replaced");
    timers.advance(60_000);
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(1);
    voice.worldJoined(ME);
    await flush();
    expect(rooms).toHaveLength(2);
  });

  it("a removed participant (account deleted) is not rejoined", async () => {
    const { voice, joined, timers, fetchToken } = setup();
    const room = await joined();
    room.events.disconnected("removed");
    timers.advance(60_000);
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(1);
    expect(voice.store.getState().status).toBe("off");
  });

  it("rejoins with a new token after LiveKit gives up (transient), with backoff", async () => {
    const { voice, joined, timers, fetchToken, rooms } = setup();
    const room = await joined();
    room.events.disconnected("transient");
    expect(voice.store.getState().status).toBe("connecting");
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(1);
    timers.advance(500);
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(2);
    expect(rooms).toHaveLength(2);
    expect(rooms[1]?.log.slice(0, 3)).toEqual(["permissions:", "connect", "permissions:"]);
  });

  it("dispose() disconnects and releases audio", async () => {
    const { voice, joined, audio } = setup();
    const room = await joined();
    voice.dispose();
    expect(room.disconnect).toHaveBeenCalled();
    expect(audio.dispose).toHaveBeenCalled();
  });
});

describe("voice session: token failures", () => {
  it("401 hands over to the auth flow and does not retry", async () => {
    const { voice, tokens, onUnauthorized, timers, fetchToken } = setup();
    tokens.push(new ApiError(401, "COM-401"));
    voice.worldJoined(ME);
    await flush();
    expect(onUnauthorized).toHaveBeenCalledTimes(1);
    timers.advance(60_000);
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(1);
    expect(voice.store.getState().status).toBe("off");
  });

  it("403 (onboarding incomplete) re-checks the session and does not retry", async () => {
    const { voice, tokens, onUnauthorized, timers, fetchToken } = setup();
    tokens.push(new ApiError(403, "IDN-004"));
    voice.worldJoined(ME);
    await flush();
    timers.advance(60_000);
    await flush();
    expect(onUnauthorized).toHaveBeenCalledTimes(1);
    expect(fetchToken).toHaveBeenCalledTimes(1);
  });

  it("404 (voice off on this server) marks voice unavailable without retrying", async () => {
    const { voice, tokens, timers, fetchToken } = setup();
    tokens.push(new ApiError(404, "COM-404"));
    voice.worldJoined(ME);
    await flush();
    timers.advance(60_000);
    await flush();
    expect(voice.store.getState().status).toBe("unavailable");
    expect(fetchToken).toHaveBeenCalledTimes(1);
  });

  it("other failures retry with exponential backoff", async () => {
    const { voice, tokens, timers, fetchToken, rooms } = setup();
    tokens.push(new ApiError(500, null), new TypeError("network"), new ApiError(503, null));
    voice.worldJoined(ME);
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(1);
    timers.advance(499);
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(1);
    timers.advance(1);
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(2);
    timers.advance(1000);
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(3);
    timers.advance(2000);
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(4);
    expect(rooms).toHaveLength(1);
    expect(voice.store.getState().status).toBe("connected");
  });

  it("429 waits at least Retry-After", async () => {
    const { voice, tokens, timers, fetchToken } = setup();
    tokens.push(new ApiError(429, "COM-429", undefined, 7000));
    voice.worldJoined(ME);
    await flush();
    timers.advance(6999);
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(1);
    timers.advance(1);
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(2);
  });

  it("a failed adapter load (lazy livekit chunk) retries with backoff", async () => {
    let fail = true;
    const created: VoiceRoomEvents[] = [];
    const { voice, timers, fetchToken } = setup({
      createRoom: async (events) => {
        if (fail) throw new Error("Failed to fetch dynamically imported module");
        created.push(events);
        return fakeRoom(events, { connectError: null, connectGate: Promise.resolve(), micResults: [] });
      },
    });
    voice.worldJoined(ME);
    await flush();
    expect(voice.store.getState().status).toBe("connecting");
    fail = false;
    timers.advance(500);
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(2);
    expect(created).toHaveLength(1);
    expect(voice.store.getState().status).toBe("connected");
  });

  it("a failed LiveKit connect retries with a new token", async () => {
    const { voice, control, timers, fetchToken, rooms } = setup();
    control.connectError = new Error("could not establish signal connection");
    voice.worldJoined(ME);
    await flush();
    expect(rooms[0]?.disconnect).toHaveBeenCalled();
    control.connectError = null;
    timers.advance(500);
    await flush();
    expect(fetchToken).toHaveBeenCalledTimes(2);
    expect(voice.store.getState().status).toBe("connected");
  });
});

describe("voice session: enforcement (rulings R18, R19)", () => {
  it("allows and subscribes exactly the audible set", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    room.publish("a");
    room.publish("b");
    room.publish("c");
    voice.receiveAudibleSet(audibleSet(5, ["a", "b"]));
    expect(room.permissions.at(-1)).toEqual(["a", "b"]);
    expect(room.subscribedIds()).toEqual(["a", "b"]);

    voice.receiveAudibleSet(audibleSet(7, ["b", "c"]));
    expect(room.permissions.at(-1)).toEqual(["b", "c"]);
    expect(room.subscribedIds()).toEqual(["b", "c"]);
  });

  it("drops versions that are not newer", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    room.publish("a");
    room.publish("b");
    voice.receiveAudibleSet(audibleSet(5, ["a"]));
    voice.receiveAudibleSet(audibleSet(5, ["b"]));
    voice.receiveAudibleSet(audibleSet(3, ["b"]));
    expect(room.permissions.at(-1)).toEqual(["a"]);
    expect(room.subscribedIds()).toEqual(["a"]);
  });

  it("holds a set that arrives while connecting and applies it once connected", async () => {
    const { voice, control, rooms } = setup();
    let open: () => void = () => {};
    control.connectGate = new Promise<void>((resolve) => (open = resolve));
    voice.worldJoined(ME);
    await flush();
    voice.receiveAudibleSet(audibleSet(2, ["a"]));
    const room = rooms[0]!;
    expect(room.permissions.at(-1)).toEqual([]);
    open();
    await flush();
    expect(room.log.slice(0, 3)).toEqual(["permissions:", "connect", "permissions:a"]);
  });

  it("subscribes a newly published track of someone in the set, never one of someone outside", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    voice.receiveAudibleSet(audibleSet(1, ["a"]));
    room.publish("a");
    room.publish("z");
    expect(room.subscribedIds()).toEqual(["a"]);
  });

  it("never subscribes video", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    voice.receiveAudibleSet(audibleSet(1, ["a"]));
    room.publish("a", "video");
    expect(room.subscribedIds()).toEqual([]);
  });

  it("drops a track delivered for someone outside the set (race) without playing it", async () => {
    const { voice, joined, audio } = setup();
    const room = await joined();
    room.publish("z");
    room.pubs[0]!.subscribed = true;
    voice.receiveAudibleSet(audibleSet(1, ["a"]));
    room.deliver("z");
    expect(audio.attached.has("z")).toBe(false);
    expect(room.subscribedIds()).toEqual([]);
  });

  it("fails closed when the world socket drops, and reopens only on a fresh set after the re-join", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    room.publish("a");
    voice.receiveAudibleSet(audibleSet(9, ["a"]));
    expect(room.subscribedIds()).toEqual(["a"]);

    voice.worldOffline();
    expect(room.permissions.at(-1)).toEqual([]);
    expect(room.subscribedIds()).toEqual([]);

    // Re-join: version back to 0, still closed until the first set.
    voice.worldJoined(ME);
    expect(room.permissions.at(-1)).toEqual([]);
    expect(room.subscribedIds()).toEqual([]);
    voice.receiveAudibleSet(audibleSet(4, ["a"]));
    expect(room.permissions.at(-1)).toEqual(["a"]);
    expect(room.subscribedIds()).toEqual(["a"]);
  });

  it("fails closed on a floor change and resets the version", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    room.publish("a");
    voice.receiveAudibleSet(audibleSet(9, ["a"]));
    voice.floorChanged();
    expect(room.permissions.at(-1)).toEqual([]);
    expect(room.subscribedIds()).toEqual([]);
    voice.receiveAudibleSet(audibleSet(2, ["a"]));
    expect(room.subscribedIds()).toEqual(["a"]);
  });

  it("fails closed during a LiveKit full reconnect and re-applies the current set after it", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    room.publish("a");
    voice.receiveAudibleSet(audibleSet(3, ["a"]));
    room.events.reconnecting();
    expect(room.log.at(-2)).toBe("permissions:");
    expect(room.subscribedIds()).toEqual([]);
    expect(voice.store.getState().status).toBe("reconnecting");
    // LiveKit unwinds remote participants on a full reconnect; they come back as new publications.
    room.pubs = [];
    room.publish("a");
    expect(room.subscribedIds()).toEqual([]);
    room.events.reconnected();
    expect(room.permissions.at(-1)).toEqual(["a"]);
    expect(room.subscribedIds()).toEqual(["a"]);
    expect(voice.store.getState().status).toBe("connected");
  });

  it("stays closed after a LiveKit reconnect when the world socket dropped meanwhile", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    room.publish("a");
    voice.receiveAudibleSet(audibleSet(3, ["a"]));
    room.events.reconnecting();
    voice.worldOffline();
    room.events.reconnected();
    expect(room.permissions.at(-1)).toEqual([]);
    expect(room.subscribedIds()).toEqual([]);
  });

  it("allows nobody before the mic is published", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    await voice.enableMic();
    const mic = room.log.indexOf("mic:true:default");
    expect(mic).toBeGreaterThan(room.log.lastIndexOf("permissions:"));
  });

  it("detaches audio and forgets a participant who leaves", async () => {
    const { voice, joined, audio } = setup();
    const room = await joined();
    room.publish("a");
    voice.receiveAudibleSet(audibleSet(1, ["a"]));
    room.deliver("a");
    expect(audio.attached.has("a")).toBe(true);
    room.events.trackUnsubscribed("a", "a-audio");
    expect(audio.attached.has("a")).toBe(false);
    room.deliver("a");
    room.events.participantLeft("a");
    expect(audio.attached.has("a")).toBe(false);
    expect(voice.store.getState().participants.a).toBeUndefined();
  });

  it("exposes subscribed ids in the store", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    room.publish("a");
    room.publish("b");
    voice.receiveAudibleSet(audibleSet(1, ["b", "a"]));
    expect(voice.store.getState().subscribed).toEqual(["a", "b"]);
  });
});

describe("voice session: distance gain", () => {
  it("sets each attached participant's gain from the world positions at ~10 Hz", async () => {
    const { voice, joined, audio, positions, timers } = setup();
    const room = await joined();
    room.publish("a");
    room.publish("b");
    voice.receiveAudibleSet(audibleSet(1, ["a", "b"], ["b"]));
    positions.setState({ positions: { me: { x: 0, y: 0 }, a: { x: 128, y: 0 }, b: { x: 900, y: 0 } } });
    room.deliver("a");
    room.deliver("b");
    expect(audio.gains.get("a")).toBeCloseTo(0.5);
    expect(audio.gains.get("b")).toBe(1);

    positions.setState({ positions: { me: { x: 0, y: 0 }, a: { x: 0, y: 160 }, b: { x: 900, y: 0 } } });
    // Not on every store change: on the next 100 ms tick.
    expect(audio.gains.get("a")).toBeCloseTo(0.5);
    timers.advance(100);
    expect(audio.gains.get("a")).toBeCloseTo(0.25);
  });

  it("sets the gain again when a participant's track is replaced (new chain starts silent)", async () => {
    const { voice, joined, audio, positions } = setup();
    const room = await joined();
    room.publish("a");
    voice.receiveAudibleSet(audibleSet(1, ["a"]));
    positions.setState({ positions: { me: { x: 0, y: 0 }, a: { x: 10, y: 0 } } });
    room.deliver("a");
    audio.gains.set("a", 0);
    room.deliver("a");
    expect(audio.gains.get("a")).toBe(1);
  });

  it("is 0 without a known position", async () => {
    const { voice, joined, audio, positions } = setup();
    const room = await joined();
    room.publish("a");
    voice.receiveAudibleSet(audibleSet(1, ["a"]));
    positions.setState({ positions: { me: { x: 0, y: 0 } } });
    room.deliver("a");
    expect(audio.gains.get("a")).toBe(0);
  });
});

describe("voice session: personal mute", () => {
  it("mutes: gain 0, unsubscribed, persisted per my user id; unmute subscribes again", async () => {
    const { voice, joined, storage, audio, positions } = setup();
    const room = await joined();
    positions.setState({ positions: { me: { x: 0, y: 0 }, a: { x: 10, y: 0 } } });
    room.publish("a");
    voice.receiveAudibleSet(audibleSet(1, ["a"]));
    room.deliver("a");
    expect(audio.gains.get("a")).toBe(1);

    voice.setMuted("a", true);
    expect(room.subscribedIds()).toEqual([]);
    expect(storage.data.get(mutedKey(ME))).toBe('["a"]');
    expect(voice.store.getState().muted).toEqual({ a: true });
    // Muting is about what I hear: the muted person may still hear me (the allow list stays S).
    expect(room.permissions.at(-1)).toEqual(["a"]);

    voice.setMuted("a", false);
    expect(room.subscribedIds()).toEqual(["a"]);
    expect(storage.data.has(mutedKey(ME))).toBe(false);
  });

  it("restores the mutes of the user who joins", async () => {
    const { voice, joined, storage } = setup();
    storage.data.set(mutedKey(ME), '["a"]');
    storage.data.set(mutedKey("other"), '["b"]');
    const room = await joined();
    expect(voice.store.getState().muted).toEqual({ a: true });
    room.publish("a");
    room.publish("b");
    voice.receiveAudibleSet(audibleSet(1, ["a", "b"]));
    expect(room.subscribedIds()).toEqual(["b"]);
  });

  it("keeps working when storage throws", async () => {
    const broken = {
      getItem: () => {
        throw new Error("blocked");
      },
      setItem: () => {
        throw new Error("blocked");
      },
      removeItem: () => {
        throw new Error("blocked");
      },
    };
    const { voice, joined } = setup({ storage: broken });
    const room = await joined();
    room.publish("a");
    voice.receiveAudibleSet(audibleSet(1, ["a"]));
    expect(() => voice.setMuted("a", true)).not.toThrow();
    expect(room.subscribedIds()).toEqual([]);
  });
});

describe("voice session: microphone", () => {
  it("is off on join and asks only when enabled", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    expect(voice.store.getState().mic).toBe("off");
    const pending = voice.enableMic();
    expect(voice.store.getState().mic).toBe("pending");
    expect(await pending).toBe("on");
    expect(room.setMicrophoneEnabled).toHaveBeenCalledWith(true, null);
    await voice.disableMic();
    expect(voice.store.getState().mic).toBe("off");
    expect(room.setMicrophoneEnabled).toHaveBeenLastCalledWith(false, null);
  });

  it("denial is a state, and listening keeps working", async () => {
    const { voice, joined, control } = setup();
    const room = await joined();
    room.publish("a");
    voice.receiveAudibleSet(audibleSet(1, ["a"]));
    control.micResults.push("denied");
    expect(await voice.enableMic()).toBe("denied");
    expect(voice.store.getState().mic).toBe("denied");
    expect(voice.store.getState().status).toBe("connected");
    expect(room.subscribedIds()).toEqual(["a"]);
    // Asking again is allowed (the user may have changed the browser setting).
    expect(await voice.enableMic()).toBe("on");
  });

  it("no device is unavailable; other failures are errors", async () => {
    const { voice, joined, control } = setup();
    await joined();
    control.micResults.push("not_found");
    expect(await voice.enableMic()).toBe("unavailable");
    control.micResults.push("error");
    expect(await voice.enableMic()).toBe("error");
  });

  it("is unavailable without media devices (insecure context)", async () => {
    const { voice, joined, devices } = setup();
    const room = await joined();
    devices.isAvailable = false;
    expect(await voice.enableMic()).toBe("unavailable");
    expect(room.setMicrophoneEnabled).not.toHaveBeenCalled();
  });

  it("does nothing while voice is not connected", async () => {
    const { voice } = setup();
    expect(await voice.enableMic()).toBe("off");
  });

  it("falls back to the default device when the saved one is gone", async () => {
    const { voice, joined, control, storage, devices } = setup({}, { "loft.voice.inputDevice": "gone-mic" });
    // Still listed, but getUserMedia cannot open it any more (unplugged between enumerate and open).
    devices.list = [
      { deviceId: "default", label: "" },
      { deviceId: "gone-mic", label: "USB" },
    ];
    const room = await joined();
    control.micResults.push("not_found");
    expect(await voice.enableMic()).toBe("on");
    expect(room.log.filter((l) => l.startsWith("mic:true"))).toEqual(["mic:true:gone-mic", "mic:true:default"]);
    expect(voice.store.getState().selectedInputId).toBeNull();
    expect(storage.data.has("loft.voice.inputDevice")).toBe(false);
  });

  it("turns off with a new LiveKit connection (R9: off on join)", async () => {
    const { voice, joined, timers } = setup();
    const room = await joined();
    await voice.enableMic();
    room.events.disconnected("transient");
    expect(voice.store.getState().mic).toBe("off");
    timers.advance(500);
    await flush();
    expect(voice.store.getState().mic).toBe("off");
  });
});

describe("voice session: input devices", () => {
  it("lists devices, persists the selection and switches a live mic", async () => {
    const { voice, joined, devices, storage } = setup();
    devices.list = [
      { deviceId: "default", label: "" },
      { deviceId: "mic-2", label: "USB" },
    ];
    const room = await joined();
    await flush();
    expect(voice.store.getState().inputDevices.map((d) => d.deviceId)).toEqual(["default", "mic-2"]);
    await voice.enableMic();
    await voice.selectInputDevice("mic-2");
    expect(storage.data.get("loft.voice.inputDevice")).toBe("mic-2");
    expect(room.switchInputDevice).toHaveBeenCalledWith("mic-2");
  });

  it("falls back to the default when the selected device is unplugged", async () => {
    const { voice, joined, devices, storage } = setup();
    devices.list = [
      { deviceId: "default", label: "" },
      { deviceId: "mic-2", label: "USB" },
    ];
    const room = await joined();
    await voice.selectInputDevice("mic-2");
    await voice.enableMic();
    devices.change([{ deviceId: "default", label: "" }]);
    await flush();
    expect(voice.store.getState().selectedInputId).toBeNull();
    expect(storage.data.has("loft.voice.inputDevice")).toBe(false);
    expect(room.switchInputDevice).toHaveBeenLastCalledWith(null);
  });
});

describe("voice session: permission and devices outside the mic (settings, V7)", () => {
  it("refreshes the device list without a LiveKit connection", async () => {
    const { voice, devices } = setup();
    devices.list = [{ deviceId: "mic-2", label: "" }];
    await voice.refreshInputDevices();
    expect(voice.store.getState().inputDevices).toEqual([{ deviceId: "mic-2", label: "" }]);
  });

  it("asks for the mic permission without turning the mic on, then lists the named devices", async () => {
    const { voice, devices, rooms } = setup();
    expect(await voice.requestMicPermission()).toBe("granted");
    expect(devices.requestPermission).toHaveBeenCalledTimes(1);
    expect(voice.store.getState().inputDevices).toEqual([{ deviceId: "default", label: "Mic 0" }]);
    expect(voice.store.getState().mic).toBe("off");
    expect(rooms).toHaveLength(0);
  });

  it("a refusal marks the mic denied; a later grant clears it back to off", async () => {
    const { voice, devices } = setup();
    devices.permission = "denied";
    expect(await voice.requestMicPermission()).toBe("denied");
    expect(voice.store.getState().mic).toBe("denied");
    devices.permission = "granted";
    expect(await voice.requestMicPermission()).toBe("granted");
    expect(voice.store.getState().mic).toBe("off");
  });

  it("is unavailable without media devices", async () => {
    const { voice, devices } = setup();
    devices.isAvailable = false;
    expect(await voice.requestMicPermission()).toBe("unavailable");
    expect(devices.requestPermission).not.toHaveBeenCalled();
  });

  it("does not touch a live mic", async () => {
    const { voice, joined } = setup();
    await joined();
    await voice.enableMic();
    expect(await voice.requestMicPermission()).toBe("granted");
    expect(voice.store.getState().mic).toBe("on");
  });
});

describe("voice session: speaking and mic state", () => {
  it("keeps speaking + level only for me and the people I am subscribed to (R10)", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    room.publish("a");
    room.publish("z");
    voice.receiveAudibleSet(audibleSet(1, ["a"]));
    const speakers: ActiveSpeaker[] = [
      { identity: ME, level: 0.4 },
      { identity: "a", level: 0.7 },
      { identity: "z", level: 0.9 },
    ];
    room.events.activeSpeakers(speakers);
    const { participants } = voice.store.getState();
    expect(participants[ME]).toMatchObject({ speaking: true, level: 0.4 });
    expect(participants.a).toMatchObject({ speaking: true, level: 0.7 });
    expect(participants.z?.speaking ?? false).toBe(false);

    room.events.activeSpeakers([{ identity: "a", level: 0.2 }]);
    expect(voice.store.getState().participants[ME]).toMatchObject({ speaking: false, level: 0 });
  });

  it("stops showing someone as speaking when they leave the set", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    room.publish("a");
    voice.receiveAudibleSet(audibleSet(1, ["a"]));
    room.events.activeSpeakers([{ identity: "a", level: 0.7 }]);
    voice.receiveAudibleSet(audibleSet(2, []));
    expect(voice.store.getState().participants.a).toMatchObject({ speaking: false, level: 0 });
  });

  it("tracks mic on/off per participant", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    room.events.micChanged("a", true);
    room.events.micChanged(ME, true);
    expect(voice.store.getState().participants.a?.micOn).toBe(true);
    room.events.micChanged("a", false);
    expect(voice.store.getState().participants.a?.micOn).toBe(false);
  });
});

describe("voice session: autoplay", () => {
  it("mirrors whether audio can play and starts it on request", async () => {
    const { voice, joined, audio } = setup();
    const room = await joined();
    audio.block();
    expect(voice.store.getState().canPlaybackAudio).toBe(false);
    await voice.startAudio();
    expect(audio.resume).toHaveBeenCalled();
    expect(room.startAudio).toHaveBeenCalled();
    expect(voice.store.getState().canPlaybackAudio).toBe(true);
  });
});

describe("voice session: debug view (window.__loftVoice)", () => {
  it("reports subscribed ids, the allow list, the version and received RMS", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    room.publish("a");
    voice.receiveAudibleSet(audibleSet(4, ["a", "b"]));
    room.deliver("a");
    const view = voice.debugView();
    expect(view.subscribedIds()).toEqual(["a"]);
    expect(view.allowedIds()).toEqual(["a", "b"]);
    expect(view.version()).toBe("4");
    expect(view.rms("a")).toBe(0.5);
    expect(view.rms("b")).toBeNull();
    expect(view.rmsAll()).toEqual({ a: 0.5 });
  });
  it("hands the hostile-client levers to the room's debug port (e2e only) and tolerates a room without one", async () => {
    const { voice, joined } = setup();
    const room = await joined();
    const view = voice.debugView();
    expect(() => view.forceSubscribe("a")).not.toThrow();
    expect(view.publicationStatus("a")).toBeNull();
    const forceSubscribe = vi.fn();
    const status = { subscription: "unsubscribed", permission: "not_allowed" };
    Object.assign(room, { debug: { forceSubscribe, publicationStatus: vi.fn(() => status) } });
    view.forceSubscribe("a");
    expect(forceSubscribe).toHaveBeenCalledWith("a");
    expect(view.publicationStatus("a")).toEqual(status);
  });
});

it("applies gain overrides and ducking immediately, restores distance gain on null", async () => {
  const { voice, joined, audio } = setup();
  const room = await joined();
  room.publish("alice");
  room.publish("bob");
  voice.receiveAudibleSet(audibleSet(1, ["alice", "bob"], ["alice", "bob"]));
  room.deliver("alice");
  room.deliver("bob");
  expect(audio.gains.get("alice")).toBe(1);
  voice.setDucking(0.4);
  expect(audio.gains.get("alice")).toBe(0.4);
  voice.setGainOverride("alice", 0);
  expect(audio.gains.get("alice")).toBe(0);
  expect(audio.gains.get("bob")).toBe(0.4);
  voice.setGainOverride("alice", null);
  expect(audio.gains.get("alice")).toBe(0.4);
  voice.setDucking(null);
  expect(audio.gains.get("alice")).toBe(1);
  voice.setGainOverride("bob", 0.5);
  expect(audio.gains.get("bob")).toBe(0.5);
  voice.setMuted("bob", true);
  expect(audio.gains.has("bob")).toBe(false);
  voice.dispose();
});

it("uses field 7 for publisher permissions and field 2 for subscriptions, with no empty-list fallback", async () => {
  const { voice, joined } = setup();
  const room = await joined();
  room.publish("listener");
  room.publish("speaker");
  voice.receiveAudibleSet(
    create(VoiceAudibleSetSchema, {
      version: 1n,
      audibleParticipantIds: ["speaker"],
      allowedListenerIds: ["listener"],
    }),
  );
  expect(room.permissions.at(-1)).toEqual(["listener"]);
  expect(room.subscribedIds()).toEqual(["speaker"]);
  voice.receiveAudibleSet(
    create(VoiceAudibleSetSchema, {
      version: 2n,
      audibleParticipantIds: ["speaker"],
      allowedListenerIds: [],
    }),
  );
  expect(room.permissions.at(-1)).toEqual([]);
  expect(room.subscribedIds()).toEqual(["speaker"]);
  room.events.reconnecting();
  expect(room.permissions.at(-1)).toEqual([]);
  room.events.reconnected();
  expect(room.permissions.at(-1)).toEqual([]);
  expect(room.subscribedIds()).toEqual(["speaker"]);
  voice.dispose();
});

describe("persistent microphone leases (R23)", () => {
  it("keeps a new item hold on across delayed old permission and restores the original off baseline last", async () => {
    const s = setup();
    const r = await s.joined();
    let resolve!: (result: MicResult) => void;
    r.setMicrophoneEnabled.mockImplementationOnce(
      () =>
        new Promise<MicResult>((done) => {
          resolve = done;
        }),
    );
    const a = s.voice.acquireMicLease("talkback");
    await flush();
    const b = s.voice.acquireMicLease("talkback");
    resolve("ok");
    const first = await a;
    await first.release();
    const second = await b;
    expect(second.result).toBe("on");
    expect(s.voice.store.getState().mic).toBe("on");
    await second.release();
    expect(s.voice.store.getState().mic).toBe("off");
    s.voice.dispose();
  });
  it("carries an originally on baseline across talkback and perform suspension", async () => {
    const s = setup();
    await s.joined();
    await s.voice.enableMic();
    const talk = await s.voice.acquireMicLease("talkback");
    const perform = await s.voice.acquireMicLease("perform", "suspend");
    expect(s.voice.store.getState().mic).toBe("off");
    await talk.release();
    expect(s.voice.store.getState().mic).toBe("off");
    await perform.release();
    expect(s.voice.store.getState().mic).toBe("on");
    s.voice.dispose();
  });
  it("returns typed denial / rejection and explicitly rejects failed restoration", async () => {
    const s = setup();
    const r = await s.joined();
    s.control.micResults.push("denied");
    expect((await s.voice.acquireMicLease("talkback")).result).toBe("denied");
    r.setMicrophoneEnabled.mockRejectedValueOnce(new Error("device failed"));
    expect((await s.voice.acquireMicLease("talkback")).result).toBe("error");
    const lease = await s.voice.acquireMicLease("talkback");
    r.setMicrophoneEnabled.mockRejectedValueOnce(new Error("restore failed"));
    await expect(lease.release()).rejects.toThrow("restore");
    s.voice.dispose();
  });
  it("invalidates pending leases on session teardown instead of restoring into a new room", async () => {
    const s = setup();
    const r = await s.joined();
    let resolve!: (result: MicResult) => void;
    r.setMicrophoneEnabled.mockImplementationOnce(
      () =>
        new Promise<MicResult>((done) => {
          resolve = done;
        }),
    );
    const pending = s.voice.acquireMicLease("talkback");
    await flush();
    s.voice.leave();
    resolve("ok");
    const lease = await pending;
    expect(lease.result).toBe("unavailable");
    await s.joined();
    await lease.release();
    expect(s.voice.store.getState().mic).toBe("off");
    s.voice.dispose();
  });
});

it("keeps user intent across permission already pending when a perform lease arrives", async () => {
  const s = setup();
  const r = await s.joined();
  let resolve!: (result: MicResult) => void;
  r.setMicrophoneEnabled.mockImplementationOnce(
    () =>
      new Promise<MicResult>((done) => {
        resolve = done;
      }),
  );
  const userEnable = s.voice.enableMic();
  const performing = s.voice.acquireMicLease("perform", "suspend");
  resolve("ok");
  await userEnable;
  const lease = await performing;
  expect(s.voice.store.getState().mic).toBe("off");
  await lease.release();
  expect(s.voice.store.getState().mic).toBe("on");
  s.voice.dispose();
});

it("does not report successful settlement when the device returns a typed restoration failure", async () => {
  const s = setup(); const room = await s.joined();
  const lease = await s.voice.acquireMicLease("talkback");
  room.setMicrophoneEnabled.mockResolvedValueOnce("error");
  await expect(lease.release()).rejects.toMatchObject({ result: "error" });
  await expect(lease.release()).rejects.toMatchObject({ result: "error" });
  s.voice.dispose();
});

it("finishes an old restoration before applying a newer owner and preserves the original off baseline", async () => {
  const s = setup(); const room = await s.joined();
  const first = await s.voice.acquireMicLease("talkback");
  let complete!: (result: MicResult) => void;
  room.setMicrophoneEnabled.mockImplementationOnce(() => new Promise<MicResult>((done) => { complete = done; }));
  const restoring = first.release(); await flush();
  const pending = s.voice.acquireMicLease("talkback");
  complete("ok"); await restoring; const next = await pending;
  expect(s.voice.store.getState().mic).toBe("on");
  await next.release(); expect(s.voice.store.getState().mic).toBe("off");
  s.voice.dispose();
});

it("restores an originally on mic exactly once when overlapping controllers release concurrently", async () => {
  const s = setup(); const room = await s.joined(); await s.voice.enableMic();
  const first = await s.voice.acquireMicLease("talkback");
  const second = await s.voice.acquireMicLease("perform", "suspend");
  const third = await s.voice.acquireMicLease("talkback");
  let complete!: (result: MicResult) => void;
  room.setMicrophoneEnabled.mockImplementationOnce(() => new Promise<MicResult>((done) => { complete = done; }));
  const releaseThird = third.release(); await flush();
  const releases = Promise.all([releaseThird, second.release(), first.release()]);
  complete("ok"); await releases;
  expect(s.voice.store.getState().mic).toBe("on");
  s.voice.dispose();
});

it("does not detach a replacement perform/voice track when the old publication unsubscribes late", async () => {
  const s = setup(); const r = await s.joined();
  r.publish("speaker"); s.voice.receiveAudibleSet(audibleSet(1, ["speaker"]));
  const oldVoice = { id: "old-voice" } as MediaStreamTrack;
  const perform = { id: "perform" } as MediaStreamTrack;
  r.events.trackSubscribed("speaker", "old-sid", oldVoice);
  r.events.trackSubscribed("speaker", "perform-sid", perform);
  expect(s.audio.attached.get("speaker")).toBe(perform);
  r.events.trackUnsubscribed("speaker", "old-sid");
  expect(s.audio.attached.get("speaker")).toBe(perform);
  r.events.trackUnsubscribed("speaker", "perform-sid");
  expect(s.audio.attached.has("speaker")).toBe(false);
  s.voice.dispose();
});

it("perform drain authorization survives source unpublication but closes on SFU permission revocation", async () => {
  const h = setup(), room = await h.joined();
  room.publish("singer"); h.voice.receiveAudibleSet(audibleSet(1, ["singer"]));
  expect(h.voice.store.getState().audible).toEqual(["singer"]);
  Object.assign(room.pubs[0]!, { permitted: false }); room.events.publicationsChanged();
  expect(h.voice.store.getState().audible).toEqual([]);
  Object.assign(room.pubs[0]!, { permitted: true }); room.events.publicationsChanged();
  expect(h.voice.store.getState().audible).toEqual(["singer"]);
  room.pubs.length = 0; room.events.publicationsChanged();
  expect(h.voice.store.getState().subscribed).toEqual([]);
  expect(h.voice.store.getState().audible).toEqual(["singer"]);
  h.voice.worldOffline(); expect(h.voice.store.getState().audible).toEqual([]);
  h.voice.dispose();
});
