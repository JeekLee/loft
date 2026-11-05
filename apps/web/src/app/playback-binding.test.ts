import {
  create,
  PlaybackSource,
  PlaybackStateSchema,
  type ServerMessage,
  ServerMessageSchema,
} from "@loft/protocol";
import { describe, expect, it, vi } from "vitest";

import type { PlaybackSession } from "@/entities/playback";
import { createWorld } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";
import { recordClientEvent } from "@/shared/lib/telemetry";

import { bindPlaybackSession, createPlaybackRequester } from "./playback-binding";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

function fakePlayback() {
  return {
    setChannel: vi.fn(),
    receive: vi.fn(),
    worldJoined: vi.fn(),
    visibilityChanged: vi.fn(),
    clockOffsetChanged: vi.fn(),
  } satisfies Partial<PlaybackSession>;
}

/** `ServerMessage.playback_state` (P1, 90), direct (seq 0). */
const playbackStateMessage = (wire: Parameters<typeof create<typeof PlaybackStateSchema>>[1]): ServerMessage =>
  create(ServerMessageSchema, { seq: 0n, body: { case: "playbackState", value: create(PlaybackStateSchema, wire) } });

function setup() {
  const world = createWorld({ now: () => 0 });
  const handlers = new Set<(message: ServerMessage) => void>();
  const offsetHandlers = new Set<(offsetMs: number) => void>();
  const client = {
    onMessage: (handler: (message: ServerMessage) => void) => {
      handlers.add(handler);
      return () => void handlers.delete(handler);
    },
    onClockOffset: (handler: (offsetMs: number) => void) => {
      offsetHandlers.add(handler);
      return () => void offsetHandlers.delete(handler);
    },
  };
  const playback = fakePlayback();
  const visibility = { visible: true, listeners: new Set<() => void>() };
  const doc = {
    get visibilityState() {
      return visibility.visible ? ("visible" as const) : ("hidden" as const);
    },
    addEventListener: (_: "visibilitychange", l: () => void) => void visibility.listeners.add(l),
    removeEventListener: (_: "visibilitychange", l: () => void) => void visibility.listeners.delete(l),
  };
  const unbind = bindPlaybackSession(playback as unknown as PlaybackSession, world, client, doc);
  /** The world first (bindWorldSession binds first), then the playback binding. */
  const deliver = (message: ServerMessage) => {
    world.receive(message);
    handlers.forEach((h) => h(message));
  };
  const join = (floorId = "1") => {
    world.connected(() => {});
    deliver(m.snapshot({ seq: 5, selfUserId: "u1", presences: [], floorId }));
  };
  const setVisible = (visible: boolean) => {
    visibility.visible = visible;
    visibility.listeners.forEach((l) => l());
  };
  const offset = (ms: number) => offsetHandlers.forEach((h) => h(ms));
  return { world, playback, deliver, join, unbind, handlers, setVisible, visibility, offset };
}

describe("bindPlaybackSession", () => {
  it("floor 1 is the hall channel, and a (re)join asks for the state after the channel is set", () => {
    const { playback, join } = setup();
    expect(playback.setChannel).toHaveBeenLastCalledWith(null);
    join();
    expect(playback.setChannel).toHaveBeenLastCalledWith("hall");
    expect(playback.worldJoined).toHaveBeenCalledTimes(1);
    expect(playback.setChannel.mock.invocationCallOrder.at(-1)!).toBeLessThan(
      playback.worldJoined.mock.invocationCallOrder[0]!,
    );
  });

  it("asks again after a reconnect", () => {
    const { world, playback, join } = setup();
    join();
    world.disconnected();
    join();
    expect(playback.worldJoined).toHaveBeenCalledTimes(2);
  });

  it("a studio room is its channel; the 2nd-floor hallway has none", () => {
    const { playback, join, deliver } = setup();
    join();
    deliver(m.floorChanged("1", { floorId: "2", selfUserId: "u1", presences: [] }));
    expect(playback.setChannel).toHaveBeenLastCalledWith(null);
    deliver(m.studioEntered({ selfUserId: "u1", presences: [], studio: { studioId: "public-1", floorId: "2" } }));
    expect(playback.setChannel).toHaveBeenLastCalledWith("studio:public-1");
  });

  it("passes PlaybackState on, converted", () => {
    const { playback, join, deliver } = setup();
    join();
    deliver(
      playbackStateMessage({
        channelId: "hall",
        version: 3n,
        nowPlaying: {
          item: {
            itemId: "i1",
            source: PlaybackSource.UPLOAD,
            sourceRef: "u1",
            title: "곡",
            durationMs: 1000,
            thumbnailUrl: "",
            addedByUserId: "a",
            addedByName: "b",
            perform: false,
            lyrics: 1,
            hasCover: false,
          },
          startedAtServerMs: 10n,
          delayMs: 500,
        },
        upcoming: [],
        listenerDelayMs: 500,
      }),
    );
    expect(playback.receive).toHaveBeenCalledWith(
      expect.objectContaining({ channelId: "hall", version: 3n, nowPlaying: expect.objectContaining({ startedAtServerMs: 10 }) }),
    );
  });

  it("a visible tab is passed on (state request + drift check); hidden too", () => {
    const { playback, setVisible } = setup();
    setVisible(false);
    setVisible(true);
    expect(playback.visibilityChanged.mock.calls).toEqual([[false], [true]]);
  });

  it("unbinding stops playback and every listener", () => {
    const { playback, unbind, handlers, visibility } = setup();
    unbind();
    expect(playback.setChannel).toHaveBeenLastCalledWith(null);
    expect(handlers.size).toBe(0);
    expect(visibility.listeners.size).toBe(0);
  });
});

describe("createPlaybackRequester", () => {
  it("sends nothing without a socket", () => {
    const requester = createPlaybackRequester();
    requester.request();
    expect(recordClientEvent).toHaveBeenCalledWith("playback_request_dropped", { reason: "no socket" });
  });

  it("sends RequestPlayback on the attached socket; detach stops it", () => {
    const send = vi.fn();
    const requester = createPlaybackRequester();
    const detach = requester.attach({ send });
    requester.request();
    expect(send).toHaveBeenCalledWith(expect.objectContaining({ body: expect.objectContaining({ case: "requestPlayback" }) }));
    detach();
    requester.request();
    expect(send).toHaveBeenCalledTimes(1);
  });

  it("tells the session about a new clock offset on the next task (after the connection store has it), ruling R38", () => {
    vi.useFakeTimers();
    try {
      const { playback, offset, unbind } = setup();
      offset(-188);
      offset(-3);
      expect(playback.clockOffsetChanged).not.toHaveBeenCalled();
      vi.advanceTimersByTime(0);
      expect(playback.clockOffsetChanged).toHaveBeenCalledTimes(1);
      offset(0);
      unbind();
      vi.advanceTimersByTime(0);
      expect(playback.clockOffsetChanged).toHaveBeenCalledTimes(1);
    } finally {
      vi.useRealTimers();
    }
  });
});
