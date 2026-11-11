import type { ServerMessage } from "@loft/protocol";
import { describe, expect, it, vi } from "vitest";

import type { Voice } from "@/entities/voice";
import { createWorld } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";
import { recordClientEvent } from "@/shared/lib/telemetry";

import { bindVoiceSession } from "./voice-binding";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

function fakeVoice() {
  return {
    worldJoined: vi.fn(),
    worldOffline: vi.fn(),
    floorChanged: vi.fn(),
    receiveAudibleSet: vi.fn(),
    leave: vi.fn(),
  } satisfies Partial<Voice>;
}

const audibleSet = (floorId = "1", worldId?: string): ServerMessage =>
  m.audibleSet(3, ["u2"], worldId ? { floorId, worldId } : { floorId });

function setup() {
  const world = createWorld({ now: () => 0 });
  const handlers = new Set<(message: ServerMessage) => void>();
  const client = {
    onMessage: (handler: (message: ServerMessage) => void) => {
      handlers.add(handler);
      return () => void handlers.delete(handler);
    },
  };
  const voice = fakeVoice();
  const unbind = bindVoiceSession(voice as unknown as Voice, world, client);
  /** What the socket delivers: the world first (bindWorldSession binds first), then the voice binding. */
  const deliver = (message: ServerMessage) => {
    world.receive(message);
    handlers.forEach((h) => h(message));
  };
  const join = () => {
    world.connected(() => {});
    deliver(m.snapshot({ seq: 5, selfUserId: "u1", presences: [{ userId: "u1", displayName: "루나", tag: "0427" }] }));
  };
  return { world, voice, deliver, join, unbind, handlers };
}

describe("bindVoiceSession", () => {
  it("starts voice when the world join succeeds, not before", () => {
    const { world, voice, join } = setup();
    world.connected(() => {});
    expect(voice.worldJoined).not.toHaveBeenCalled();
    join();
    expect(voice.worldJoined).toHaveBeenCalledWith("u1");
  });

  it("does not treat a resync Snapshot as a new join", () => {
    const { voice, join, deliver } = setup();
    join();
    deliver(m.joined({ seq: 9 }, { userId: "u3" }));
    deliver(m.snapshot({ seq: 20, selfUserId: "u1", presences: [] }));
    expect(voice.worldJoined).toHaveBeenCalledTimes(1);
    expect(voice.floorChanged).not.toHaveBeenCalled();
  });

  it("fails closed when the world socket drops and re-joins on the next Snapshot", () => {
    const { world, voice, join } = setup();
    join();
    world.disconnected();
    expect(voice.worldOffline).toHaveBeenCalledTimes(1);
    expect(voice.leave).not.toHaveBeenCalled();
    join();
    expect(voice.worldJoined).toHaveBeenCalledTimes(2);
  });

  it("tells voice about a floor change", () => {
    const { voice, join, deliver } = setup();
    join();
    deliver(m.floorChanged("1", { floorId: "2", selfUserId: "u1", presences: [] }));
    expect(voice.floorChanged).toHaveBeenCalledTimes(1);
  });

  it("passes audible sets of my current floor and world, drops others", () => {
    const { voice, join, deliver } = setup();
    deliver(audibleSet());
    expect(voice.receiveAudibleSet).not.toHaveBeenCalled();
    join();
    deliver(audibleSet());
    expect(voice.receiveAudibleSet).toHaveBeenCalledTimes(1);
    expect(voice.receiveAudibleSet.mock.calls[0]?.[0].version).toBe(3n);
    deliver(audibleSet("2"));
    deliver(audibleSet("1", "other"));
    expect(voice.receiveAudibleSet).toHaveBeenCalledTimes(1);
    expect(recordClientEvent).toHaveBeenCalledWith("voice_audible_set_out_of_scope", expect.anything());
  });

  describe("inside a studio (M4 room scope, I1)", () => {
    const studio = { studioId: "s-secret", name: "비밀 작업실", floorId: "2", slot: 2 };
    const roomSet = (version = 7) => m.audibleSet(version, ["u3"], { studioId: "s-secret", sameRoom: ["u3"] });
    const enter = (deliver: (message: ServerMessage) => void) =>
      deliver(
        m.studioEntered({
          studio,
          floorId: "2",
          seq: 3,
          selfUserId: "u1",
          presences: [{ userId: "u1" }, { userId: "u3" }],
        }),
      );
    const exit = (deliver: (message: ServerMessage) => void) =>
      deliver(m.studioExited("s-secret", { floorId: "2", seq: 8, selfUserId: "u1", presences: [{ userId: "u1" }] }));
    /** Joined on floor 2, where the studio's door is. */
    const onFloor2 = () => {
      const ctx = setup();
      ctx.world.connected(() => {});
      ctx.deliver(m.snapshot({ floorId: "2", seq: 5, selfUserId: "u1", presences: [{ userId: "u1" }] }));
      return ctx;
    };

    it("applies a room-scoped audible set inside the studio", () => {
      const { voice, deliver } = onFloor2();
      enter(deliver);
      deliver(roomSet());
      expect(voice.receiveAudibleSet).toHaveBeenCalledTimes(1);
      expect(voice.receiveAudibleSet.mock.calls[0]?.[0].sameRoomParticipantIds).toEqual(["u3"]);
    });

    it("drops the door floor's set inside the studio, and the room's set in the corridor", () => {
      const { voice, deliver } = onFloor2();
      deliver(roomSet());
      expect(voice.receiveAudibleSet).not.toHaveBeenCalled();
      enter(deliver);
      deliver(m.audibleSet(8, ["u2"], { floorId: "2" }));
      expect(voice.receiveAudibleSet).not.toHaveBeenCalled();
      deliver(m.audibleSet(9, ["u3"], { studioId: "other" }));
      expect(voice.receiveAudibleSet).not.toHaveBeenCalled();
      exit(deliver);
      deliver(roomSet(10));
      expect(voice.receiveAudibleSet).not.toHaveBeenCalled();
      deliver(m.audibleSet(11, ["u2"], { floorId: "2" }));
      expect(voice.receiveAudibleSet).toHaveBeenCalledTimes(1);
    });

    it("resets voice when entering and leaving the studio (the door's floor id does not change)", () => {
      const { voice, deliver } = onFloor2();
      enter(deliver);
      expect(voice.floorChanged).toHaveBeenCalledTimes(1);
      exit(deliver);
      expect(voice.floorChanged).toHaveBeenCalledTimes(2);
    });

    it("does not reset voice on a resync inside the same room", () => {
      const { voice, deliver } = onFloor2();
      enter(deliver);
      deliver(m.joined({ seq: 9, studioId: "s-secret" }, { userId: "u4" }));
      deliver(m.snapshot({ studio, floorId: "2", seq: 20, selfUserId: "u1", presences: [{ userId: "u1" }] }));
      expect(voice.floorChanged).toHaveBeenCalledTimes(1);
    });
  });

  it("leaves when the join is refused and when unbound (logout, delete, 4409, unmount)", () => {
    const { world, voice, deliver, unbind, handlers } = setup();
    world.connected(() => {});
    deliver(m.error("WLD-001"));
    expect(world.store.getState().status).toBe("rejected");
    expect(voice.leave).toHaveBeenCalledTimes(1);
    unbind();
    expect(voice.leave).toHaveBeenCalledTimes(2);
    expect(handlers.size).toBe(0);
  });
});

it("keeps the voice connection and hearing scope on a studio redesign", () => {
  const { world, voice, deliver, join, unbind } = setup();
  join();
  const studio = { studioId: "room", floorId: "2" };
  deliver(m.studioEntered({ studio, seq: 1, selfUserId: "u1", presences: [{ userId: "u1" }] }));
  vi.mocked(voice.floorChanged).mockClear();
  deliver(m.studioRedesigned({ studio: { ...studio, design: "live" }, seq: 20, selfUserId: "u1", presences: [{ userId: "u1" }] }));
  expect(world.store.getState().floor?.mapId).toBe("studio-live");
  expect(voice.worldJoined).toHaveBeenCalledTimes(1);
  expect(voice.floorChanged).not.toHaveBeenCalled();
  expect(voice.worldOffline).not.toHaveBeenCalled();
  expect(voice.leave).not.toHaveBeenCalled();
  unbind();
  world.dispose();
});
