import { create, NeonSign, ServerMessageSchema } from "@loft/protocol";
import { afterEach, expect, it, vi } from "vitest";
import { worldMessages as m } from "@/shared/api/mocks";
import { createWorld } from "./world";

const flags = vi.hoisted(() => ({ studioNeon: true }));
vi.mock("@/shared/config/features", () => ({ features: flags }));
afterEach(() => { flags.studioNeon = true; });
const neon = (seq: number, sign = NeonSign.LIVE, floorId = "1") => create(ServerMessageSchema, {
  seq: BigInt(seq), scope: { worldId: "loft", floorId },
  body: { case: "studioNeonChanged", value: { neon: { studioId: "public-1", sign } } },
});
function setup() {
  const world = createWorld({ now: () => 0 });
  const sent: string[] = [];
  world.connected(m => { if (m.body.case) sent.push(m.body.case); });
  const snapshot = m.snapshot({ seq: 5, selfUserId: "me", presences: [] });
  if (snapshot.body.case === "snapshot") snapshot.body.value.neons = [{ $typeName: "loft.v1.StudioNeon", studioId: "public-1", sign: NeonSign.LISTEN }];
  world.receive(snapshot);
  return { world, sent, state: () => world.store.getState() };
}
it("replaces floor neons from snapshots and applies LISTEN → LIVE → OFF", () => {
  const { world, state } = setup();
  expect(state().neons).toEqual({ "public-1": NeonSign.LISTEN });
  world.receive(neon(6));
  expect(state().neons).toEqual({ "public-1": NeonSign.LIVE });
  world.receive(neon(7, NeonSign.OFF));
  expect(state().neons).toEqual({});
  world.dispose();
});
it("uses the floor baseline, rejects other floors, and resyncs on a gap", () => {
  const { world, sent, state } = setup();
  world.receive(neon(5));
  world.receive(neon(6, NeonSign.LIVE, "2"));
  expect(state().neons).toEqual({ "public-1": NeonSign.LISTEN });
  world.receive(neon(7));
  expect(state().status).toBe("resyncing");
  expect(sent).toContain("requestSnapshot");
  world.receive(neon(6));
  expect(state().neons).toEqual({ "public-1": NeonSign.LISTEN });
  world.receive(m.snapshot({ seq: 8, selfUserId: "me", presences: [] }));
  expect(state().neons).toEqual({});
  world.dispose();
});
it("clears signs on changing floor and ignores snapshots and pushes when disabled", () => {
  const { world, state } = setup();
  world.receive(m.snapshot({ seq: 1, selfUserId: "me", floorId: "2", presences: [] }));
  expect(state().neons).toEqual({});
  world.dispose();
  flags.studioNeon = false;
  const off = setup();
  off.world.receive(neon(6));
  expect(off.state().seq).toBe(6n);
  expect(off.state().neons).toEqual({});
  off.world.dispose();
});

it("room snapshots clear floor signs even if a malformed room snapshot includes neons", () => {
  const { world, state } = setup();
  const room = m.studioEntered({ studio: { studioId: "room", floorId: "1", slot: 1 }, seq: 1, selfUserId: "me", presences: [] });
  if (room.body.case === "studioEntered" && room.body.value.snapshot) room.body.value.snapshot.neons = [{ $typeName: "loft.v1.StudioNeon", studioId: "room", sign: NeonSign.LIVE }];
  world.receive(room);
  expect(state().studio?.studioId).toBe("room");
  expect(state().neons).toEqual({});
  world.dispose();
});
it("ignores unsequenced neon messages and resyncs on reversal", () => {
  const { world, state, sent } = setup();
  world.receive(neon(0));
  expect(state().neons).toEqual({ "public-1": NeonSign.LISTEN });
  world.receive(neon(6));
  world.receive(neon(6, NeonSign.OFF));
  expect(state().status).toBe("resyncing");
  expect(state().neons).toEqual({ "public-1": NeonSign.LIVE });
  expect(sent).toContain("requestSnapshot");
  world.dispose();
});
