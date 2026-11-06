import { describe, expect, it } from "vitest";

import {
  approachCells,
  availableInteraction,
  canInteract,
  ELEVATOR_MARGIN_PX,
  hitTarget,
  promptAnchor,
  SEAT_REACH_PX,
} from "./interaction";
import { loadTestMap as loadMap } from "./testing/maps";
import { createWalkModel } from "./walk";

const hall = await loadMap("hall-1f");
const floor2 = await loadMap("floor-template");
const studio = await loadMap("studio");
const none = { occupied: new Set<string>(), seatedOn: null };

describe("interaction proximity (server rules R25)", () => {
  it("uses the server's reach: 48 px to a seat point, elevator area grown by 32 px", () => {
    expect(SEAT_REACH_PX).toBe(48);
    expect(ELEVATOR_MARGIN_PX).toBe(32);
  });

  it("offers the nearest free seat within reach", () => {
    // Bar stool seat 52 at (272,137); standing in the cell below it, near its top edge.
    expect(availableInteraction(hall, { x: 272, y: 165 }, none)).toEqual({ kind: "seat", seatId: "52" });
    // H3: the lower carpet has no sofa seats and is outside bar-stool reach.
    expect(availableInteraction(hall, { x: 272, y: 190 }, none)).toBeNull();
  });

  it("skips seats someone else sits on", () => {
    const taken = { occupied: new Set(["52"]), seatedOn: null };
    // The next nearest free seat: stool 53 (304,137).
    expect(availableInteraction(hall, { x: 272, y: 165 }, taken)).toEqual({ kind: "seat", seatId: "53" });
  });

  it("offers standing up while seated", () => {
    expect(availableInteraction(hall, { x: 272, y: 144 }, { occupied: new Set(["52"]), seatedOn: "52" })).toEqual({
      kind: "stand",
    });
  });

  it("uses one prompt under the avatar for seats, standing, doors and elevators", () => {
    for (const feet of [{ x: 64, y: 112 }, { x: 112, y: 112 }, { x: 272, y: 165 }]) {
      expect(promptAnchor(hall, feet, none)).toEqual({ x: feet.x, y: feet.y });
    }
    expect(promptAnchor(hall, { x: 176, y: 112 }, none)).toEqual({ x: 176, y: 112 });
    expect(promptAnchor(hall, { x: 272, y: 137 }, { ...none, seatedOn: "52" }))
      .toEqual({ x: 272, y: 137 });
  });

  it("hides the seat prompt outside reach and preserves E priority next to a door", () => {
    const seat = { ...hall.seats[0]!, x: 64, y: 114 };
    const seatOnly = { ...hall, seats: [seat], doors: [], elevators: [] };
    expect(promptAnchor(seatOnly, { x: 64, y: 162 }, none)).not.toBeNull();
    expect(promptAnchor(seatOnly, { x: 64, y: 163 }, none)).toBeNull();
    const lift = hall.elevators[0]!;
    expect(availableInteraction({ ...hall, seats: [seat] }, { x: lift.x + lift.width / 2, y: lift.y + lift.height / 2 }, none)?.kind).toBe("elevator");
    const feet = { x: 64, y: 140 };
    const nearby = { ...hall, seats: [{ ...seat, y: 141 }] };
    expect(availableInteraction(nearby, feet, none)?.kind).toBe("seat");
    expect(promptAnchor(nearby, feet, none)).toEqual({ x: 64, y: 140 });
  });

  it("offers the elevator in front of it and a 'not yet' door at studio doors (hall public studios too)", () => {
    expect(availableInteraction(hall, { x: 64, y: 112 }, none)).toEqual({ kind: "elevator" });
    expect(availableInteraction(hall, { x: 112, y: 112 }, none)).toEqual({ kind: "door", target: "public-studio:1" });
    expect(availableInteraction(floor2, { x: 240, y: 112 }, none)).toEqual({ kind: "door", target: "studio:2" });
    expect(availableInteraction(hall, { x: 176, y: 112 }, none)).toEqual({ kind: "board" });
  });

  it("hit-tests clicks on seats, the elevator and doors (sprite area included)", () => {
    expect(hitTarget(hall, { x: 270, y: 150 })).toEqual({ kind: "seat", seatId: "52" });
    expect(hitTarget(hall, { x: 62, y: 60 })).toEqual({ kind: "elevator" });
    expect(hitTarget(hall, { x: 112, y: 80 })).toEqual({ kind: "door", target: "public-studio:1" });
    expect(hitTarget(hall, { x: 176, y: 112 })).toBeNull();
  });

  it("walks to an approach cell from which the target is in reach", () => {
    const walk = createWalkModel(hall);
    for (const target of [
      { kind: "seat", seatId: "52" } as const,
      { kind: "elevator" } as const,
      { kind: "door", target: "public-studio:2" } as const,
    ]) {
      const cells = approachCells(hall, walk, target);
      expect(cells.length, JSON.stringify(target)).toBeGreaterThan(0);
      for (const c of cells) {
        expect(walk.isBlocked(c.cx, c.cy)).toBe(false);
        expect(canInteract(hall, walk.centreOf(c.cx, c.cy), target, none)).toBe(true);
      }
    }
  });
});

describe("studio exit door (M4)", () => {
  const exit = () => studio.doors.find((d) => d.target === "exit")!;

  it("standing on the exit cell offers leaving, with the open prompt over it", () => {
    const r = exit().rect;
    const feet = { x: r.x + 16, y: r.y + 16 };
    expect(availableInteraction(studio, feet, none)).toEqual({ kind: "door", target: "exit" });
    expect(promptAnchor(studio, feet, none)).toEqual({ x: feet.x, y: feet.y });
  });

  it("a click on the glass door is the exit; it walks to the exit cell", () => {
    const r = exit().rect;
    expect(hitTarget(studio, { x: r.x + 16, y: r.y - 10 })).toEqual({ kind: "door", target: "exit" });
    const cells = approachCells(studio, createWalkModel(studio), { kind: "door", target: "exit" });
    expect(cells).toEqual([{ cx: 6, cy: 2 }]);
  });
});

describe("board and computer (R12)", () => {
  it("uses the half-open rect grown by 32, chooses the nearest kind and stands first", () => {
    const map = { ...hall, boards: [{ x: 160, y: 34, width: 32, height: 32 }], computers: [], seats: [], elevators: [] };
    expect(availableInteraction(map, { x: 176, y: 97 }, none)).toEqual({ kind: "board" });
    expect(availableInteraction(map, { x: 176, y: 98 }, none)).toBeNull();
    expect(availableInteraction(map, { x: 128, y: 50 }, none)).toEqual({ kind: "board" });
    expect(availableInteraction(map, { x: 127, y: 50 }, none)).toBeNull();
    expect(availableInteraction({ ...map, seats: [{ ...hall.seats[0]!, x: 176, y: 96 }] }, { x: 176, y: 97 }, none)?.kind).toBe("seat");
    expect(availableInteraction(map, { x: 176, y: 97 }, { ...none, seatedOn: "52" })).toEqual({ kind: "stand" });
  });
  it("hit-tests the board and laptop and finds walkable approaches", () => {
    for (const [map, point, kind] of [[hall, { x: 176, y: 40 }, "board"], [studio, { x: 126, y: 65 }, "computer"]] as const) {
      expect(hitTarget(map, point)).toEqual({ kind });
      const walk = createWalkModel(map);
      const cells = approachCells(map, walk, { kind });
      expect(cells.length).toBeGreaterThan(0);
      for (const cell of cells) expect(canInteract(map, walk.centreOf(cell.cx, cell.cy), { kind }, none)).toBe(true);
    }
  });
});
