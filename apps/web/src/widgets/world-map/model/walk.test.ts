import { describe, expect, it } from "vitest";

import { cellsOf, doorCellsOf, seatCellOf } from "./interaction";
import { loadTestMap as loadMap, testMapIds, walkVectorOf } from "./testing/maps";
import { createWalkModel } from "./walk";

describe("walk model vs maps/conformance loft-walk-v2 (R22, packages/art/README.md)", () => {
  it("covers every map", () => {
    expect(testMapIds()).toEqual([
      "floor-template", "hall-1f", "studio", "studio-listening", "studio-live", "studio-recording", "studio-vinyl",
    ]);
  });

  for (const mapId of testMapIds()) {
    it(`${mapId}: same collision, blocked cells, blocked steps and object cells as the vector`, async () => {
      const map = await loadMap(mapId);
      const walk = createWalkModel(map);
      const vector = walkVectorOf(mapId);
      expect(vector.model).toBe("loft-walk-v2");
      expect([map.columns, map.rows, map.tile]).toEqual([vector.width, vector.height, vector.tile]);
      expect(map.collision.map((r) => [r.x, r.y, r.x + r.width, r.y + r.height])).toEqual(vector.collision);

      const rows: string[] = [];
      const cells: [number, number][] = [];
      const steps: [[number, number], [number, number]][] = [];
      for (let y = 0; y < map.rows; y++) {
        let row = "";
        for (let x = 0; x < map.columns; x++) {
          const blocked = walk.isBlocked(x, y);
          row += blocked ? "#" : ".";
          if (blocked) cells.push([x, y]);
        }
        rows.push(row);
      }
      for (let y = 0; y < map.rows; y++) {
        for (let x = 0; x < map.columns; x++) {
          for (const [nx, ny] of [
            [x + 1, y],
            [x, y + 1],
          ] as const) {
            if (walk.isBlocked(x, y) || walk.isBlocked(nx, ny)) continue;
            if (walk.isStepBlocked(x, y, nx, ny)) steps.push([[x, y], [nx, ny]]);
          }
        }
      }
      expect(rows).toEqual(vector.rows);
      expect(cells).toEqual(vector.blockedCells);
      expect(steps).toEqual(vector.blockedSteps);
      // Outside the map is blocked.
      expect(walk.isBlocked(-1, 0)).toBe(true);
      expect(walk.isBlocked(map.columns, 0)).toBe(true);

      const asPairs = (list: { cx: number; cy: number }[]) => list.map((c) => [c.cx, c.cy]);
      expect(
        map.doors.map((d) => ({ target: d.target, ...(d.slot === null ? {} : { slot: d.slot }), cells: asPairs(doorCellsOf(map, d)) })),
      ).toEqual(vector.doorCells);
      expect(
        asPairs(map.spawns.flatMap((r) => cellsOf(map, r))).sort((a, b) => a[0]! - b[0]! || a[1]! - b[1]!),
      ).toEqual([...vector.spawnCells].sort((a, b) => a[0] - b[0] || a[1] - b[1]));
      expect(
        map.seats.map((s) => {
          const c = seatCellOf(map, s);
          return { cell: [c.cx, c.cy], point: [s.x, s.y], facing: s.facing, ...(s.group ? { group: s.group } : {}) };
        }),
      ).toEqual(vector.seatCells);
    });
  }
});

describe("move check = the server's MovementValidator (same vectors as MovementValidatorTest.java)", () => {
  // TestFloorMaps.hall(): 10×8 tiles, seat "7" at (112,144) on the solid block over cell (3,4).
  const hall = {
    tile: 32,
    columns: 10,
    rows: 8,
    widthPx: 320,
    heightPx: 256,
    collision: [
      { x: 160, y: 0, width: 32, height: 224 },
      { x: 96, y: 128, width: 32, height: 32 },
      { x: 248, y: 0, width: 8, height: 96 },
      { x: 288, y: 192, width: 32, height: 32 },
      { x: 256, y: 224, width: 32, height: 32 },
    ],
    seats: [{ x: 112, y: 144 }],
  };
  const walk = createWalkModel(hall);
  const check = (fx: number, fy: number, tx: number, ty: number) => walk.canMove({ x: fx, y: fy }, { x: tx, y: ty });

  it("accepts open moves including diagonal", () => {
    expect(check(48, 48, 48, 198)).toBe(true);
    expect(check(48, 48, 140, 100)).toBe(true);
  });

  it("rejects a blocked target and a path through a wall", () => {
    expect(check(144, 48, 176, 48)).toBe(false);
    expect(check(150, 48, 200, 48)).toBe(false);
  });

  it("rejects crossing a thin wall between two walkable cells", () => {
    expect(check(240, 48, 272, 48)).toBe(false);
    expect(check(240, 112, 272, 112)).toBe(true);
  });

  it("needs both orthogonal routes free for a diagonal", () => {
    expect(check(272, 208, 304, 240)).toBe(false);
    expect(check(48, 48, 140, 140)).toBe(false);
    expect(check(16, 16, 48, 48)).toBe(true);
    expect(check(240, 112, 272, 80)).toBe(false);
  });

  it("walks along a wall without touching it", () => {
    expect(check(192, 20, 192, 150)).toBe(true);
  });

  it("leaves a seat rect only from the seat point and only through the seat cell", () => {
    expect(check(112, 144, 80, 144)).toBe(true);
    // Not a seat point: nobody else may start inside a rect.
    expect(check(110, 144, 80, 144)).toBe(false);
    const counter = createWalkModel({
      ...hall,
      collision: hall.collision.map((r, i) => (i === 1 ? { x: 64, y: 128, width: 96, height: 32 } : r)),
    });
    expect(counter.canMove({ x: 112, y: 144 }, { x: 48, y: 144 })).toBe(false);
    expect(counter.canMove({ x: 112, y: 144 }, { x: 112, y: 112 })).toBe(true);
  });

  it("refuses a target inside a rect even in a walkable cell", () => {
    expect(check(240, 48, 250, 48)).toBe(false);
  });

  it("refuses leaving the map", () => {
    expect(check(10, 48, -1, 48)).toBe(false);
    expect(check(300, 240, 320, 240)).toBe(false);
    expect(check(300, 240, 300, 256)).toBe(false);
  });
});
