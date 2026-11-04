import {
  ClientMessageSchema,
  create,
  Facing,
  type ServerMessage,
  StudioExitReason,
  StudioSlotState,
} from "@loft/protocol";
import { describe, expect, it } from "vitest";

import { createMockWorld, STUDIO_GRID } from "./world";

const vectors = import.meta.glob<string>("../../../../../../maps/conformance/studio.walk.json", {
  query: "?raw",
  import: "default",
  eager: true,
});

const self = { userId: "me", displayName: "루나", tag: "0427" };

function setup(options: Partial<Parameters<typeof createMockWorld>[0]> = {}) {
  const world = createMockWorld({ self, now: () => 0, random: () => 0.5, ...options });
  const out: ServerMessage[] = [];
  world.onSend((m) => out.push(m));
  const send = (body: Parameters<typeof create<typeof ClientMessageSchema>>[1]) =>
    world.handle(create(ClientMessageSchema, body));
  send({ body: { case: "joinWorld", value: {} } });
  out.length = 0;
  const move = (x: number, y: number) => send({ body: { case: "move", value: { x, y, facing: Facing.UP, moving: false, inputSeq: 1 } } });
  const enter = (studioId: string, password = "") => send({ body: { case: "enterStudio", value: { studioId, password } } });
  const errors = () => out.flatMap((m) => (m.body.case === "error" ? [m.body.value.code] : []));
  const rideTo2 = () => {
    send({ body: { case: "useElevator", value: { floorId: "2" } } });
    out.length = 0;
  };
  return { world, out, send, move, enter, errors, rideTo2 };
}

describe("mock world studios (M4)", () => {
  it("the studio grid is the conformance rows with the booth closed", () => {
    const rows = (JSON.parse(Object.values(vectors)[0]!) as { rows: string[] }).rows;
    expect(STUDIO_GRID).toHaveLength(rows.length);
    rows.forEach((row, cy) =>
      [...row].forEach((c, cx) => {
        const booth = cx >= 7 && cx <= 8 && cy >= 2 && cy <= 6;
        expect(STUDIO_GRID[cy]![cx]).toBe(booth ? "#" : c);
      }),
    );
  });

  it("floor 2 snapshots list its doors; the floor list has names, locks and head counts", () => {
    const { out, send, rideTo2 } = setup();
    send({ body: { case: "useElevator", value: { floorId: "2" } } });
    const changed = out.find((m) => m.body.case === "floorChanged");
    const slots = changed?.body.case === "floorChanged" ? changed.body.value.snapshot?.slots : [];
    expect(slots?.map((s) => [s.slot, s.state, s.name])).toEqual([
      [1, StudioSlotState.OCCUPIED, "솔의 방"],
      [2, StudioSlotState.LOCKED, "비밀 작업실"],
      [3, StudioSlotState.EMPTY, ""],
      [4, StudioSlotState.LOCKED, "루나의 작업실"],
    ]);
    rideTo2();
    send({ body: { case: "listFloors", value: {} } });
    const list = out.at(-1);
    expect(list?.body.case === "floorList" && list.body.value.floors.map((f) => f.slots.length)).toEqual([0, 4]);
  });

  it("enters a public studio from its door: own room Joined, then StudioEntered with the room snapshot", () => {
    const { out, move, enter } = setup();
    move(112, 112);
    out.length = 0;
    enter("public-1");
    // The floor's PresenceLeft goes to the floor (no longer the mover), like an elevator ride (R16).
    expect(out.map((m) => m.body.case)).toEqual(["presenceJoined", "studioEntered"]);
    const [joined, entered] = out;
    expect(joined?.scope).toMatchObject({ studioId: "public-1", floorId: "" });
    expect(entered?.seq).toBe(0n);
    expect(entered?.scope).toMatchObject({ studioId: "public-1", floorId: "" });
    const value = entered?.body.case === "studioEntered" ? entered.body.value : null;
    expect(value?.studio).toMatchObject({ studioId: "public-1", name: "공개 작업실 1" });
    expect(value?.snapshot?.floor?.mapId).toBe("studio");
    expect(value?.snapshot?.seq).toBe(joined?.seq);
  });

  it("refuses far doors, empty slots and a full room", () => {
    const { move, enter, errors, rideTo2 } = setup({ studioCapacity: 1 });
    move(368, 176);
    enter("public-1");
    expect(errors()).toEqual(["STU-006"]);
    enter("nope");
    expect(errors().at(-1)).toBe("STU-005");
    rideTo2();
    move(144, 112);
    enter("s-sol"); // bot-sol is inside: full at capacity 1
    expect(errors().at(-1)).toBe("STU-001");
  });

  it("locked: STU-002 without a password, STU-003 wrong, STU-004 after 5 failures; the owner walks in", () => {
    const { move, enter, errors, out, rideTo2 } = setup();
    rideTo2();
    move(240, 112);
    enter("s-secret");
    expect(errors()).toEqual(["STU-002"]);
    for (let i = 0; i < 5; i++) enter("s-secret", "0000");
    expect(errors().slice(1)).toEqual(["STU-003", "STU-003", "STU-003", "STU-003", "STU-003"]);
    enter("s-secret", "1234");
    expect(errors().at(-1)).toBe("STU-004");

    out.length = 0;
    move(432, 112);
    enter("s-mine");
    expect(out.at(-1)?.body.case).toBe("studioEntered");
  });

  it("the right password lets you in; leaving at the exit puts you before the door, facing down", () => {
    const { move, enter, out, send, errors, rideTo2 } = setup();
    rideTo2();
    move(240, 112);
    enter("s-secret", "1234");
    expect(out.at(-1)?.body.case).toBe("studioEntered");

    send({ body: { case: "sendChat", value: { text: "안녕" } } });
    expect(out.at(-1)?.scope).toMatchObject({ studioId: "s-secret", floorId: "" });

    move(80, 144);
    send({ body: { case: "leaveStudio", value: {} } });
    expect(errors().at(-1)).toBe("STU-006");
    move(208, 80);
    out.length = 0;
    send({ body: { case: "leaveStudio", value: {} } });
    const cases = out.map((m) => m.body.case);
    // The floor's own Joined, StudioExited (its snapshot covers that Joined), then the door's new head count.
    expect(cases).toEqual(["presenceJoined", "studioExited", "studioSlotUpdated"]);
    const exited = out.find((m) => m.body.case === "studioExited");
    const value = exited?.body.case === "studioExited" ? exited.body.value : null;
    expect(value?.reason).toBe(StudioExitReason.LEFT);
    expect(value?.snapshot?.floor?.floorId).toBe("2");
    expect(value?.snapshot?.presences.find((p) => p.userId === "me")).toMatchObject({ x: 240, y: 112, facing: Facing.DOWN });
    send({ body: { case: "leaveStudio", value: {} } });
    expect(errors().at(-1)).toBe("STU-007");
  });
});
