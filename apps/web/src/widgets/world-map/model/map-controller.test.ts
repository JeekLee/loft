import { type ClientMessage, Facing, create, ServerMessageSchema } from "@loft/protocol";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { createWorld } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";

import { routePersonClick } from "./person-hit";
import { canInteract } from "./interaction";
import { createMapController } from "./map-controller";
import { loadTestMap as loadMap } from "./testing/maps";
import { createWalkModel } from "./walk";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

const hall = await loadMap("hall-1f");
const floor2 = await loadMap("floor-template");
const b = (seq: number) => ({ seq, floorId: "1" });

let t = 0;
beforeEach(() => {
  t = 10_000;
});

function setup(self = { x: 144, y: 144 }, map = hall, studios = true) {
  const sent: ClientMessage[] = [];
  const world = createWorld({ now: () => t, schedule: () => () => {} });
  world.connected((message) => sent.push(message));
  world.receive(
    m.snapshot({
      seq: 1,
      selfUserId: "me",
      presences: [
        { userId: "me", ...self },
        { userId: "sol", x: 272, y: 176 },
      ],
    }),
  );
  const notices: string[] = [];
  const controller = createMapController({ world, map, studios, now: () => t, onDoor: (target) => notices.push(target), onWindow: (kind) => notices.push(kind) });
  const frames = (n: number, dir = { dx: 0, dy: 0 }) => {
    for (let i = 0; i < n; i++) {
      t += 16;
      controller.frame(16, dir);
    }
  };
  const moves = () => sent.filter((s) => s.body.case === "move").map((s) => s.body.value as { x: number; y: number; moving: boolean; inputSeq: number });
  const cases = () => sent.map((s) => s.body.case);
  return { world, controller, sent, frames, moves, cases, notices };
}

describe("map controller: self prediction", () => {
  it("starts at the snapshot position and walks with the keys, sending numbered Moves", () => {
    const { controller, frames, moves } = setup();
    expect(controller.selfView()).toMatchObject({ x: 144, y: 144, moving: false });
    frames(20, { dx: 1, dy: 0 });
    expect(controller.selfView().x).toBeGreaterThan(144 + 30);
    expect(moves().length).toBeGreaterThan(3);
    expect(moves().map((mv) => mv.inputSeq)).toEqual(moves().map((_, i) => i + 1));
    frames(10);
    expect(moves().at(-1)?.moving).toBe(false);
  });

  it("snaps to a PositionCorrection and keeps predicting from there; corrections at or below the barrier are ignored", () => {
    const { world, controller, frames, moves } = setup();
    frames(10, { dx: 1, dy: 0 });
    const lastSent = moves().at(-1)!.inputSeq;
    world.receive(m.correction(132, 140, lastSent, Facing.LEFT));
    expect(controller.selfView()).toMatchObject({ x: 132, y: 140, facing: Facing.LEFT });

    // A late correction of an input sent before the barrier changes nothing.
    world.receive(m.correction(82, 50, lastSent - 1));
    controller.frame(16, { dx: 0, dy: 0 });
    expect(controller.selfView()).toMatchObject({ x: 132, y: 140 });

    frames(10, { dx: 0, dy: 1 });
    expect(controller.selfView().y).toBeGreaterThan(140);
    expect(moves().at(-1)!.inputSeq).toBeGreaterThan(lastSent);
  });

  it("ignores the server's lagging echo of its own position", () => {
    const { world, controller, frames } = setup();
    frames(10, { dx: 1, dy: 0 });
    const x = controller.selfView().x;
    world.receive(m.positions(b(2), [{ userId: "me", x: 144, y: 144, facing: Facing.RIGHT, moving: true }]));
    expect(controller.selfView().x).toBe(x);
  });

  it("re-reads the position after a fresh snapshot (resync or floor change)", () => {
    const { world, controller } = setup();
    world.receive(m.snapshot({ seq: 9, selfUserId: "me", presences: [{ userId: "me", x: 80, y: 112 }] }));
    expect(controller.selfView()).toMatchObject({ x: 80, y: 112 });
  });
});

describe("map controller: click/tap to move", () => {
  it("walks a path to the clicked cell and stops there", () => {
    const { controller, frames } = setup();
    controller.clickAt({ x: 52, y: 140 });
    frames(120);
    expect(controller.selfView()).toMatchObject({ x: 48, y: 144, moving: false });
  });

  it("keys cancel the path", () => {
    const { controller, frames } = setup();
    controller.clickAt({ x: 52, y: 140 });
    frames(5);
    frames(5, { dx: 0, dy: -1 });
    frames(1);
    const afterKeys = controller.selfView();
    frames(60);
    // The path is gone: once the keys are released the avatar stays where the keys left it.
    expect(controller.selfView()).toMatchObject({ x: afterKeys.x, y: afterKeys.y, moving: false });
    expect(afterKeys.x).toBeGreaterThan(48);
  });
});

describe("map controller: interactions", () => {
  it("sits with E near a free seat, renders at the seat point, and E stands up", () => {
    const { world, controller, cases } = setup({ x: 304, y: 165 });
    expect(controller.hint()).toEqual({ kind: "seat", seatId: "53" });
    controller.interact();
    expect(cases().at(-1)).toBe("sit");
    world.receive(m.sit(b(2), "me", "53"));
    expect(controller.selfView()).toMatchObject({ x: 304, y: 141, seatId: "53", facing: Facing.UP });
    expect(controller.hint()).toEqual({ kind: "stand" });
    controller.interact();
    expect(cases().at(-1)).toBe("stand");
  });

  it("tapping the occupied seat stands up, replacing the removed HUD button", () => {
    const { world, controller, cases } = setup({ x: 304, y: 165 });
    world.receive(m.sit(b(2), "me", "53"));
    controller.clickAt({ x: 304, y: 144 });
    expect(cases().at(-1)).toBe("stand");
  });

  it("does not offer a seat someone else sits on", () => {
    const { world, controller } = setup({ x: 304, y: 165 });
    world.receive(m.sit(b(2), "sol", "53"));
    expect(controller.hint()).not.toEqual({ kind: "seat", seatId: "53" });
  });

  it("moving off a seat stands up locally (the server stands up on the Move)", () => {
    const { world, controller, frames, moves } = setup({ x: 304, y: 165 });
    controller.interact();
    world.receive(m.sit(b(2), "me", "53"));
    frames(3, { dx: 0, dy: 1 });
    expect(controller.selfView().seatId).toBe("");
    expect(controller.selfView().y).toBeGreaterThan(141);
    // Still on the stool: nothing reported yet (the server refuses a Move that ends inside furniture).
    expect(moves()).toEqual([]);
    frames(20, { dx: 0, dy: 1 });
    const walk = createWalkModel(hall);
    const first = moves()[0]!;
    expect(first).toMatchObject({ moving: true });
    expect(walk.insideCollision(first)).toBe(false);
    // The first Move is a valid stand-up move from the seat point; every later chord passes too.
    const sentPoints = [{ x: 304, y: 141 }, ...moves()];
    for (let i = 1; i < sentPoints.length; i++) expect(walk.canMove(sentPoints[i - 1]!, sentPoints[i]!)).toBe(true);
  });

  it("E right after stopping sits only after the final stop Move (M1)", () => {
    const { controller, frames, sent, cases } = setup({ x: 304, y: 176 });
    frames(2, { dx: 0, dy: -1 });
    controller.frame(16, { dx: 0, dy: 0 });
    controller.interact();
    expect(cases().at(-1)).not.toBe("sit");
    frames(10);
    const sitAt = cases().lastIndexOf("sit");
    expect(sitAt).toBeGreaterThan(-1);
    const lastMove = sent.slice(0, sitAt).filter((s) => s.body.case === "move").at(-1)!;
    expect((lastMove.body.value as { moving: boolean }).moving).toBe(false);
    expect(sent.slice(sitAt).some((s) => s.body.case === "move")).toBe(false);
  });

  it("opens the elevator at the elevator, and a studio door says not yet", () => {
    const { world, controller, notices } = setup({ x: 64, y: 112 });
    controller.interact();
    expect(world.store.getState().elevator.open).toBe(true);
    world.closeElevator();

    controller.clickAt({ x: 112, y: 80 });
    t += 16;
    controller.frame(16, { dx: 0, dy: 0 });
    for (let i = 0; i < 100; i++) {
      t += 16;
      controller.frame(16, { dx: 0, dy: 0 });
    }
    expect(notices).toEqual(["public-studio:1"]);
  });

  it("walking over door cells opens nothing (user decision: no walk-on triggers); E there does", () => {
    // Floor 2, row 3: the corridor in front of the studio doors (cells 4, 7, 10, 13); the elevator is reachable to the west (H3 plant removed).
    const { world, controller, frames, notices } = setup({ x: 176, y: 112 }, floor2);
    frames(120, { dx: 1, dy: 0 }); // east over studio:2, studio:3, studio:4
    frames(240, { dx: -1, dy: 0 }); // back west over every door to the left frame, standing on the elevator
    expect(notices).toEqual([]);
    expect(Math.floor(controller.selfView().x / 32)).toBe(1);
    controller.interact();
    expect(world.store.getState().elevator.open).toBe(true);

    // The elevator door (cells 1–2 of row 3), walked onto from the row below: no dialog until E.
    const lift = setup({ x: 48, y: 144 }, floor2);
    lift.frames(60, { dx: 0, dy: -1 });
    expect(Math.floor(lift.controller.selfView().y / 32)).toBe(3);
    expect(lift.world.store.getState().elevator.open).toBe(false);
    lift.controller.interact();
    expect(lift.world.store.getState().elevator.open).toBe(true);
    expect(notices).toEqual([]);
  });

  it("a click path that crosses door cells neither stops nor says 'not yet'; a click on the elevator opens it on arrival", () => {
    const { world, controller, frames, notices } = setup({ x: 496, y: 112 }, floor2);
    controller.clickAt({ x: 176, y: 112 }); // west along the corridor, over studio:4, studio:3, studio:2
    frames(300);
    expect(controller.selfView()).toMatchObject({ x: 176, y: 112 });
    expect(notices).toEqual([]);

    controller.clickAt({ x: 64, y: 112 }); // the elevator door
    frames(200);
    expect(world.store.getState().elevator.open).toBe(true);
    expect(notices).toEqual([]);
  });

  it("prompts at a door or the elevator in reach and hides the prompt out of reach", () => {
    const { controller, frames } = setup({ x: 240, y: 112 }, { ...floor2, seats: [] });
    // On studio:2's door cell: the unified prompt follows the avatar.
    expect(controller.prompt()).toEqual({ x: 240, y: 112 });
    frames(30, { dx: 0, dy: 1 }); // a step down the corridor: out of reach
    expect(controller.prompt()).toBeNull();

    const atLift = setup({ x: 64, y: 112 }, floor2).controller;
    expect(atLift.prompt()).toEqual({ x: 64, y: 112 });

    // Seats use the same prompt renderer.
    const seat = hall.seats[0]!;
    const atSeat = setup({ x: seat.x, y: seat.y + 8 }).controller;
    expect(atSeat.hint()?.kind).toBe("seat");
    expect(atSeat.prompt()).toEqual({ x: seat.x, y: seat.y + 8 });
  });

  it("a click on a far seat walks there and sits on arrival; every Move chord passes the server check", () => {
    const { controller, frames, cases, moves } = setup();
    controller.clickAt({ x: 372, y: 150 });
    frames(200);
    expect(cases().at(-1)).toBe("sit");
    const walk = createWalkModel(hall);
    const points = [{ x: 144, y: 144 }, ...moves()];
    for (let i = 1; i < points.length; i++) expect(walk.canMove(points[i - 1]!, points[i]!), JSON.stringify(points[i])).toBe(true);
  });
});

describe("map controller: remote avatars", () => {
  it("interpolates other people 100 ms behind and draws seated people at their seat", () => {
    const { world, controller } = setup();
    expect(controller.remoteView("sol")).toMatchObject({ x: 272, y: 176 });
    t += 50;
    world.receive(m.positions(b(2), [{ userId: "sol", x: 282, y: 176, facing: Facing.RIGHT, moving: true }]));
    t += 50;
    world.receive(m.positions(b(3), [{ userId: "sol", x: 292, y: 176, facing: Facing.RIGHT, moving: true }]));
    t += 25;
    expect(controller.remoteView("sol")?.x).toBeCloseTo(277);

    world.receive(m.sit(b(4), "sol", "52"));
    expect(controller.remoteView("sol")).toMatchObject({ x: 272, y: 141, seatId: "52" });
  });

  it("forgets people who left", () => {
    const { world, controller } = setup();
    world.receive(m.left(b(2), "sol"));
    expect(controller.remoteView("sol")).toBeNull();
  });
});

describe("map controller: studio booth (M4)", () => {
  it("never walks into the closed booth (the server treats it as blocked until M6)", async () => {
    const studio = await loadMap("studio");
    // Spawn cell (6,3); the booth covers columns 7-8.
    const { controller, frames } = setup({ x: 208, y: 144 }, studio);
    frames(60, { dx: 1, dy: 0 });
    expect(controller.selfView().x).toBeLessThan(224);
    controller.clickAt({ x: 256, y: 144 });
    frames(120);
    expect(controller.selfView().x).toBeLessThan(224);
  });
});

const stageStudio = await loadMap("studio");
describe("stage authoritative moves through the real world store", () => {
  const stageMove = (x: number, y: number, facing = Facing.LEFT) => create(ServerMessageSchema, {
    body: { case: "stageMove", value: { x, y, facing } },
  });

  it("snaps a stationary performer into the booth and returns it even when the input barrier cannot change", () => {
    const { world, controller, frames, moves } = setup({ x: 208, y: 112 }, stageStudio);
    world.receive(stageMove(240, 144));
    expect(controller.selfView()).toMatchObject({ x: 240, y: 144, facing: Facing.LEFT, moving: false });
    frames(30);
    expect(moves()).toHaveLength(0);
    world.receive(stageMove(208, 112, Facing.DOWN));
    expect(controller.selfView()).toMatchObject({ x: 208, y: 112, facing: Facing.DOWN, moving: false });
    frames(30);
    expect(moves()).toHaveLength(0);
  });

  it("drops a pending path and old corrections but accepts corrections for later inputs", () => {
    const { world, controller, frames, moves } = setup();
    frames(10, { dx: 1, dy: 0 });
    const corrected = moves().at(-1)!.inputSeq;
    world.receive(m.correction(144, 144, corrected));
    controller.clickAt({ x: 48, y: 144 });
    frames(3);
    const oldLast = world.store.getState().input.lastSent;
    world.receive(stageMove(240, 144));
    expect(world.store.getState().input.barrier).toBe(oldLast);
    expect(controller.selfView()).toMatchObject({ x: 240, y: 144, moving: false });
    const count = moves().length;
    frames(60);
    expect(controller.selfView()).toMatchObject({ x: 240, y: 144, moving: false });
    expect(moves()).toHaveLength(count);
    world.receive(m.correction(48, 144, oldLast));
    expect(controller.selfView().x).toBe(240);
    world.receive(stageMove(144, 144));
    frames(10, { dx: 1, dy: 0 });
    const newLast = moves().at(-1)!.inputSeq;
    expect(newLast).toBeGreaterThan(oldLast);
    world.receive(m.correction(152, 144, newLast));
    expect(controller.selfView()).toMatchObject({ x: 152, y: 144 });
  });
});

describe("client-only board/computer windows", () => {
  it("E opens the board without a socket interaction", () => {
    const s = setup({ x: 176, y: 112 });
    s.controller.interact();
    expect(s.notices).toEqual(["board"]);
    expect(s.cases()).toEqual(["joinWorld"]);
    s.controller.dispose();
  });
  it("click walks into board reach and opens exactly once", () => {
    const s = setup({ x: 176, y: 176 });
    s.controller.clickAt({ x: 176, y: 40 });
    expect(s.notices).toEqual([]);
    s.frames(150);
    expect(s.notices).toEqual(["board"]);
    expect(s.cases().every((kind) => kind === "move" || kind === "joinWorld")).toBe(true);
    s.controller.dispose();
  });
});

it("studios off removes computer prompts, E and click interactions while retaining the board", () => {
  const rect = { x: 128, y: 128, width: 32, height: 32 };
  const map = { ...hall, computers: [rect], boards: [], seats: [], doors: [], elevators: [] };
  const { controller, notices, frames } = setup({ x: 144, y: 144 }, map, false);
  expect(controller.hint()).toBeNull();
  controller.interact(); controller.clickAt({ x: 144, y: 144 }); frames(10);
  expect(notices).toEqual([]);
  controller.dispose();
  const board = setup({ x: 144, y: 144 }, { ...map, computers: [], boards: [rect] }, false);
  expect(board.controller.hint()).toEqual({ kind: "board" });
  board.controller.interact(); expect(board.notices).toEqual(["board"]);
  board.controller.dispose();
});

it("a free seat under an avatar starts the reachable sit path from afar", () => {
  const { controller, frames, cases } = setup();
  const seat = hall.seats[0]!;
  const target = { kind: "seat", seatId: seat.id } as const;
  expect(canInteract(hall, controller.selfView(), target, { occupied: new Set(), seatedOn: null })).toBe(false);
  expect(controller.interactionAt(seat)).toEqual(target);
  const onPerson = vi.fn(), walk = vi.fn(point => controller.clickAt(point));
  routePersonClick({ controller, enabled: true, selfUserId: "me", point: seat,
    avatars: [{ userId: "other", bounds: { x: seat.x - 10, y: seat.y - 10, width: 20, height: 30 } }], onPerson, walk });
  expect(walk).toHaveBeenCalledExactlyOnceWith(seat);
  expect(onPerson).not.toHaveBeenCalled();
  frames(300);
  expect(cases()).toContain("sit");
  controller.dispose();
});

it("friends OFF approaches an occupied seat from afar without sitting", () => {
  const { world, controller, frames, moves, cases } = setup();
  const seat = hall.seats[0]!;
  world.receive(m.sit(b(2), "sol", seat.id));
  const before = controller.selfView();
  const onPerson = vi.fn();
  routePersonClick({ controller, enabled: false, selfUserId: "me", point: seat,
    avatars: [{ userId: "sol", bounds: { x: seat.x - 10, y: seat.y - 10, width: 20, height: 30 } }],
    onPerson, walk: point => controller.clickAt(point) });
  frames(300);
  expect(onPerson).not.toHaveBeenCalled();
  expect(moves().some(move => move.moving)).toBe(true);
  const after = controller.selfView();
  expect(Math.hypot(after.x - seat.x, after.y - seat.y))
    .toBeLessThan(Math.hypot(before.x - seat.x, before.y - seat.y));
  expect(cases()).not.toContain("sit");
  controller.dispose();
});
