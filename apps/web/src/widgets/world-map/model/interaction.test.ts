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
    // Lower down, the booth seat 58 (272,208) is the nearest.
    expect(availableInteraction(hall, { x: 272, y: 190 }, none)).toEqual({ kind: "seat", seatId: "58" });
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

  it("anchors the open prompt at the top centre of the door or the elevator's door in reach; none for seats", () => {
    const top = (target: string) => {
      const r = hall.doors.find((d) => d.target === target)!.rect;
      return { x: r.x + r.width / 2, y: r.y };
    };
    expect(promptAnchor(hall, { x: 64, y: 112 }, none)).toEqual(top("elevator"));
    expect(promptAnchor(hall, { x: 112, y: 112 }, none)).toEqual(top("public-studio:1"));
    expect(promptAnchor(hall, { x: 176, y: 144 }, none)).toBeNull();
    // Seated: E stands up; no door prompt.
    expect(promptAnchor(hall, { x: 64, y: 112 }, { occupied: new Set(), seatedOn: "52" })).toBeNull();
  });

  it("keeps the door prompt when a nearer seat is what E would do (review W9 M6)", () => {
    const area = hall.elevators[0]!;
    const feet = { x: area.x + area.width / 2, y: area.y + area.height + ELEVATOR_MARGIN_PX - 4 };
    const seatNextToLift = { ...hall.seats[0]!, x: feet.x, y: feet.y + 2 };
    const map = { ...hall, seats: [seatNextToLift] };
    expect(availableInteraction(map, feet, none)?.kind).toBe("seat");
    const lift = hall.doors.find((d) => d.target === "elevator")!.rect;
    expect(promptAnchor(map, feet, none)).toEqual({ x: lift.x + lift.width / 2, y: lift.y });
  });

  it("offers the elevator in front of it and a 'not yet' door at studio doors (hall public studios too)", () => {
    expect(availableInteraction(hall, { x: 64, y: 112 }, none)).toEqual({ kind: "elevator" });
    expect(availableInteraction(hall, { x: 112, y: 112 }, none)).toEqual({ kind: "door", target: "public-studio:1" });
    expect(availableInteraction(floor2, { x: 240, y: 112 }, none)).toEqual({ kind: "door", target: "studio:2" });
    expect(availableInteraction(hall, { x: 176, y: 112 }, none)).toBeNull();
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
    expect(promptAnchor(studio, feet, none)).toEqual({ x: r.x + r.width / 2, y: r.y });
  });

  it("a click on the glass door is the exit; it walks to the exit cell", () => {
    const r = exit().rect;
    expect(hitTarget(studio, { x: r.x + 16, y: r.y - 10 })).toEqual({ kind: "door", target: "exit" });
    const cells = approachCells(studio, createWalkModel(studio), { kind: "door", target: "exit" });
    expect(cells).toEqual([{ cx: 6, cy: 2 }]);
  });
});
