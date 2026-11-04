import { type ClientMessage, Facing } from "@loft/protocol";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { createWorld } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";

import { createMapController } from "./map-controller";
import { loadTestMap as loadMap } from "./testing/maps";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

const hall = await loadMap("hall-1f");
const b = (seq: number) => ({ seq, floorId: "1" });

let t = 0;
beforeEach(() => {
  t = 10_000;
});

function setup(self = { x: 112, y: 144 }) {
  const sent: ClientMessage[] = [];
  const world = createWorld({ now: () => t, schedule: () => () => {} });
  world.connected((message) => sent.push(message));
  world.receive(
    m.snapshot({
      seq: 1,
      selfUserId: "me",
      presences: [
        { userId: "me", ...self },
        { userId: "sol", x: 240, y: 176 },
      ],
    }),
  );
  const notices: string[] = [];
  const controller = createMapController({ world, map: hall, now: () => t, onDoor: (target) => notices.push(target) });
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
    expect(controller.selfView()).toMatchObject({ x: 112, y: 144, moving: false });
    frames(20, { dx: 1, dy: 0 });
    expect(controller.selfView().x).toBeGreaterThan(112 + 30);
    expect(moves().length).toBeGreaterThan(3);
    expect(moves().map((mv) => mv.inputSeq)).toEqual(moves().map((_, i) => i + 1));
    frames(10);
    expect(moves().at(-1)?.moving).toBe(false);
  });

  it("snaps to a PositionCorrection and keeps predicting from there; corrections at or below the barrier are ignored", () => {
    const { world, controller, frames, moves } = setup();
    frames(10, { dx: 1, dy: 0 });
    const lastSent = moves().at(-1)!.inputSeq;
    world.receive(m.correction(100, 140, lastSent, Facing.LEFT));
    expect(controller.selfView()).toMatchObject({ x: 100, y: 140, facing: Facing.LEFT });

    // A late correction of an input sent before the barrier changes nothing.
    world.receive(m.correction(50, 50, lastSent - 1));
    controller.frame(16, { dx: 0, dy: 0 });
    expect(controller.selfView()).toMatchObject({ x: 100, y: 140 });

    frames(10, { dx: 0, dy: 1 });
    expect(controller.selfView().y).toBeGreaterThan(140);
    expect(moves().at(-1)!.inputSeq).toBeGreaterThan(lastSent);
  });

  it("ignores the server's lagging echo of its own position", () => {
    const { world, controller, frames } = setup();
    frames(10, { dx: 1, dy: 0 });
    const x = controller.selfView().x;
    world.receive(m.positions(b(2), [{ userId: "me", x: 112, y: 144, facing: Facing.RIGHT, moving: true }]));
    expect(controller.selfView().x).toBe(x);
  });

  it("re-reads the position after a fresh snapshot (resync or floor change)", () => {
    const { world, controller } = setup();
    world.receive(m.snapshot({ seq: 9, selfUserId: "me", presences: [{ userId: "me", x: 48, y: 112 }] }));
    expect(controller.selfView()).toMatchObject({ x: 48, y: 112 });
  });
});

describe("map controller: click/tap to move", () => {
  it("walks a path to the clicked cell and stops there", () => {
    const { controller, frames } = setup();
    controller.clickAt({ x: 20, y: 140 });
    frames(120);
    expect(controller.selfView()).toMatchObject({ x: 16, y: 144, moving: false });
  });

  it("keys cancel the path", () => {
    const { controller, frames } = setup();
    controller.clickAt({ x: 20, y: 140 });
    frames(5);
    frames(5, { dx: 0, dy: -1 });
    frames(60);
    expect(controller.selfView().x).toBeGreaterThan(16);
  });
});

describe("map controller: interactions", () => {
  it("sits with E near a free seat, renders at the seat point, and E stands up", () => {
    const { world, controller, cases } = setup({ x: 272, y: 165 });
    expect(controller.hint()).toEqual({ kind: "seat", seatId: "53" });
    controller.interact();
    expect(cases().at(-1)).toBe("sit");
    world.receive(m.sit(b(2), "me", "53"));
    expect(controller.selfView()).toMatchObject({ x: 272, y: 137, seatId: "53", facing: Facing.UP });
    expect(controller.hint()).toEqual({ kind: "stand" });
    controller.interact();
    expect(cases().at(-1)).toBe("stand");
  });

  it("does not offer a seat someone else sits on", () => {
    const { world, controller } = setup({ x: 272, y: 165 });
    world.receive(m.sit(b(2), "sol", "53"));
    expect(controller.hint()).not.toEqual({ kind: "seat", seatId: "53" });
  });

  it("moving off a seat stands up locally (the server stands up on the Move)", () => {
    const { world, controller, frames, moves } = setup({ x: 272, y: 165 });
    controller.interact();
    world.receive(m.sit(b(2), "me", "53"));
    frames(10, { dx: 0, dy: 1 });
    expect(controller.selfView().seatId).toBe("");
    expect(controller.selfView().y).toBeGreaterThan(137);
    expect(moves()[0]).toMatchObject({ moving: true });
  });

  it("opens the elevator at the elevator, and a studio door says not yet", () => {
    const { world, controller, notices } = setup({ x: 32, y: 112 });
    controller.interact();
    expect(world.store.getState().elevator.open).toBe(true);
    world.closeElevator();

    controller.clickAt({ x: 80, y: 80 });
    t += 16;
    controller.frame(16, { dx: 0, dy: 0 });
    for (let i = 0; i < 100; i++) {
      t += 16;
      controller.frame(16, { dx: 0, dy: 0 });
    }
    expect(notices).toEqual(["public-studio:1"]);
  });

  it("walking onto a door cell triggers it once (doors are walk-on triggers); placement on one does not", () => {
    const { world, controller, frames, notices } = setup({ x: 112, y: 144 });
    frames(30, { dx: 0, dy: -1 });
    expect(notices).toEqual(["public-studio:2"]);
    frames(30, { dx: 0, dy: -1 });
    expect(notices).toEqual(["public-studio:2"]);
    frames(30, { dx: 0, dy: 1 });
    frames(30, { dx: 0, dy: -1 });
    expect(notices).toEqual(["public-studio:2", "public-studio:2"]);

    world.receive(m.snapshot({ seq: 9, selfUserId: "me", presences: [{ userId: "me", x: 40, y: 112 }] }));
    controller.frame(16, { dx: 0, dy: 0 });
    expect(world.store.getState().elevator.open).toBe(false);
    frames(20, { dx: 1, dy: 0 });
    expect(world.store.getState().elevator.open).toBe(false);
    frames(30, { dx: -1, dy: 0 });
    expect(world.store.getState().elevator.open).toBe(true);
  });

  it("a click on a far seat walks there and sits on arrival", () => {
    const { controller, frames, cases } = setup();
    controller.clickAt({ x: 340, y: 150 });
    frames(200);
    expect(cases().at(-1)).toBe("sit");
  });
});

describe("map controller: remote avatars", () => {
  it("interpolates other people 100 ms behind and draws seated people at their seat", () => {
    const { world, controller } = setup();
    expect(controller.remoteView("sol")).toMatchObject({ x: 240, y: 176 });
    t += 50;
    world.receive(m.positions(b(2), [{ userId: "sol", x: 250, y: 176, facing: Facing.RIGHT, moving: true }]));
    t += 50;
    world.receive(m.positions(b(3), [{ userId: "sol", x: 260, y: 176, facing: Facing.RIGHT, moving: true }]));
    t += 25;
    expect(controller.remoteView("sol")?.x).toBeCloseTo(245);

    world.receive(m.sit(b(4), "sol", "52"));
    expect(controller.remoteView("sol")).toMatchObject({ x: 240, y: 137, seatId: "52" });
  });

  it("forgets people who left", () => {
    const { world, controller } = setup();
    world.receive(m.left(b(2), "sol"));
    expect(controller.remoteView("sol")).toBeNull();
  });
});
