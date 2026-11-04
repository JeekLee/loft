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
