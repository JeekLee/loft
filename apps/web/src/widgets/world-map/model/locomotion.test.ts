import { Facing } from "@loft/protocol";
import { describe, expect, it } from "vitest";

import { facingFor, SPEED_PX_PER_S, stepAlongPath, stepWithKeys } from "./locomotion";
import { createWalkModel, type WalkModel } from "./walk";

const openWalk = createWalkModel({ tile: 32, columns: 6, rows: 6, widthPx: 192, heightPx: 192, collision: [] });
const check = (w: WalkModel) => (a: { x: number; y: number }, b: { x: number; y: number }) => w.canMove(a, b);
const open = check(openWalk);
const start = { x: 48, y: 48, facing: Facing.DOWN, moving: false };

describe("keyboard movement", () => {
  it("walks 4 tiles per second", () => {
    expect(SPEED_PX_PER_S).toBe(128);
    const next = stepWithKeys(open, start, { dx: 1, dy: 0 }, 250);
    expect(next).toEqual({ x: 80, y: 48, facing: Facing.RIGHT, moving: true });
  });

  it("normalises diagonals and faces the horizontal direction", () => {
    const next = stepWithKeys(open, start, { dx: -1, dy: 1 }, 250);
    expect(Math.hypot(next.x - 48, next.y - 48)).toBeCloseTo(32);
    expect(next.facing).toBe(Facing.LEFT);
    expect(facingFor(0, -1, Facing.DOWN)).toBe(Facing.UP);
    expect(facingFor(0, 0, Facing.LEFT)).toBe(Facing.LEFT);
  });

  it("slides along a wall and stops (but turns) when fully blocked", () => {
    const wall = createWalkModel({
      tile: 32,
      columns: 6,
      rows: 6,
      widthPx: 192,
      heightPx: 192,
      collision: [{ x: 64, y: 0, width: 32, height: 192 }],
    });
    const atWall = { x: 60, y: 48, facing: Facing.DOWN, moving: false };
    const slid = stepWithKeys(check(wall), atWall, { dx: 1, dy: 1 }, 100);
    expect(slid.x).toBe(60);
    expect(slid.y).toBeGreaterThan(48);
    const stuck = stepWithKeys(check(wall), atWall, { dx: 1, dy: 0 }, 100);
    expect(stuck).toEqual({ x: 60, y: 48, facing: Facing.RIGHT, moving: false });
  });

  it("caps a long frame (tab asleep) at 250 ms", () => {
    expect(stepWithKeys(open, start, { dx: 1, dy: 0 }, 5000).x).toBeCloseTo(48 + 32);
  });

  it("standing still is not moving", () => {
    expect(stepWithKeys(open, { ...start, moving: true }, { dx: 0, dy: 0 }, 16).moving).toBe(false);
  });
});

describe("path following", () => {
  it("follows waypoints at walking speed and consumes them", () => {
    const first = stepAlongPath(open, start, [{ x: 80, y: 48 }, { x: 80, y: 112 }], 125);
    // 16 px then 32 px budget: 32 to the first waypoint, 16 down the second leg.
    const { state, rest } = stepAlongPath(open, first.state, first.rest, 250);
    expect(state).toMatchObject({ x: 80, y: 64, facing: Facing.DOWN, moving: true });
    expect(rest).toEqual([{ x: 80, y: 112 }]);
  });

  it("stops at the end", () => {
    const { state, rest } = stepAlongPath(open, start, [{ x: 56, y: 48 }], 1000);
    expect(state).toMatchObject({ x: 56, y: 48, moving: false });
    expect(rest).toEqual([]);
  });

  it("drops the path when a leg is blocked", () => {
    const wall = createWalkModel({
      tile: 32,
      columns: 6,
      rows: 6,
      widthPx: 192,
      heightPx: 192,
      collision: [{ x: 64, y: 0, width: 32, height: 192 }],
    });
    const { state, rest } = stepAlongPath(check(wall), start, [{ x: 112, y: 48 }], 100);
    expect(rest).toEqual([]);
    expect(state.moving).toBe(false);
    expect(state.x).toBe(48);
  });
});
