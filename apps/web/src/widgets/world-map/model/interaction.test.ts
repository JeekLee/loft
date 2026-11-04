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
const none = { occupied: new Set<string>(), seatedOn: null };

describe("interaction proximity (server rules R25)", () => {
  it("uses the server's reach: 48 px to a seat point, elevator area grown by 32 px", () => {
    expect(SEAT_REACH_PX).toBe(48);
    expect(ELEVATOR_MARGIN_PX).toBe(32);
  });

  it("offers the nearest free seat within reach", () => {
    // Bar stool seat 52 at (240,137); standing in the cell below it, near its top edge.
    expect(availableInteraction(hall, { x: 240, y: 165 }, none)).toEqual({ kind: "seat", seatId: "52" });
    // Lower down, the booth seat 58 (240,208) is the nearest.
    expect(availableInteraction(hall, { x: 240, y: 190 }, none)).toEqual({ kind: "seat", seatId: "58" });
  });

  it("skips seats someone else sits on", () => {
    const taken = { occupied: new Set(["52"]), seatedOn: null };
    // The next nearest free seat: stool 53 (272,137).
    expect(availableInteraction(hall, { x: 240, y: 165 }, taken)).toEqual({ kind: "seat", seatId: "53" });
  });

  it("offers standing up while seated", () => {
    expect(availableInteraction(hall, { x: 240, y: 144 }, { occupied: new Set(["52"]), seatedOn: "52" })).toEqual({
      kind: "stand",
    });
  });

  it("anchors the open prompt at the top centre of the door or the elevator's door; none for seats", () => {
    const top = (target: string) => {
      const r = hall.doors.find((d) => d.target === target)!.rect;
      return { x: r.x + r.width / 2, y: r.y };
    };
    expect(promptAnchor(hall, { x: 32, y: 112 }, { kind: "elevator" })).toEqual(top("elevator"));
    expect(promptAnchor(hall, { x: 80, y: 112 }, { kind: "door", target: "public-studio:1" })).toEqual(top("public-studio:1"));
    expect(promptAnchor(hall, { x: 80, y: 112 }, { kind: "seat", seatId: "52" })).toBeNull();
    expect(promptAnchor(hall, { x: 80, y: 112 }, { kind: "stand" })).toBeNull();
    expect(promptAnchor(hall, { x: 80, y: 112 }, null)).toBeNull();
  });

  it("offers the elevator in front of it and a 'not yet' door at studio doors (hall public studios too)", () => {
    expect(availableInteraction(hall, { x: 32, y: 112 }, none)).toEqual({ kind: "elevator" });
    expect(availableInteraction(hall, { x: 80, y: 112 }, none)).toEqual({ kind: "door", target: "public-studio:1" });
    expect(availableInteraction(floor2, { x: 208, y: 112 }, none)).toEqual({ kind: "door", target: "studio:2" });
    expect(availableInteraction(hall, { x: 144, y: 112 }, none)).toBeNull();
  });

  it("hit-tests clicks on seats, the elevator and doors (sprite area included)", () => {
    expect(hitTarget(hall, { x: 238, y: 150 })).toEqual({ kind: "seat", seatId: "52" });
    expect(hitTarget(hall, { x: 30, y: 60 })).toEqual({ kind: "elevator" });
    expect(hitTarget(hall, { x: 80, y: 80 })).toEqual({ kind: "door", target: "public-studio:1" });
    expect(hitTarget(hall, { x: 144, y: 112 })).toBeNull();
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
