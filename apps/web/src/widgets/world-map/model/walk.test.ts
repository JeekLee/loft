import { describe, expect, it } from "vitest";

import { cellsOf, doorCellsOf, seatCellOf } from "./interaction";
import { loadTestMap as loadMap, testMapIds, walkVectorOf } from "./testing/maps";
import { createWalkModel } from "./walk";

describe("walk model vs maps/conformance loft-walk-v2 (R22, packages/art/README.md)", () => {
  it("covers every map", () => {
    expect(testMapIds()).toEqual(["floor-template", "hall-1f", "studio"]);
  });

  for (const mapId of ["hall-1f", "floor-template", "studio"]) {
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

describe("move check (mirrors the server's MovementValidator)", () => {
  const map = {
    tile: 32,
    columns: 4,
    rows: 3,
    widthPx: 128,
    heightPx: 96,
    // a thin wall between columns 1 and 2 on row 0 only, and a solid block on cell (3,2)
    collision: [
      { x: 60, y: 0, width: 8, height: 32 },
      { x: 96, y: 64, width: 32, height: 32 },
    ],
  };
  const walk = createWalkModel(map);

  it("blocks a segment through a thin wall even though both cells are walkable", () => {
    expect(walk.isBlocked(1, 0)).toBe(false);
    expect(walk.isBlocked(2, 0)).toBe(false);
    expect(walk.isStepBlocked(1, 0, 2, 0)).toBe(true);
    expect(walk.canMove({ x: 48, y: 16 }, { x: 80, y: 16 })).toBe(false);
    expect(walk.canMove({ x: 48, y: 48 }, { x: 80, y: 48 })).toBe(true);
  });

  it("blocks entering a blocked cell and leaving the map", () => {
    expect(walk.canMove({ x: 80, y: 80 }, { x: 100, y: 80 })).toBe(false);
    expect(walk.canMove({ x: 10, y: 10 }, { x: -1, y: 10 })).toBe(false);
  });

  it("lets the feet leave a rect they start in (standing up from a seat)", () => {
    expect(walk.canMove({ x: 110, y: 80 }, { x: 80, y: 80 })).toBe(true);
  });

  it("does not squeeze diagonally through a grid corner between two blocked cells", () => {
    const corner = createWalkModel({
      ...map,
      collision: [
        { x: 32, y: 0, width: 32, height: 32 },
        { x: 0, y: 32, width: 32, height: 32 },
      ],
    });
    expect(corner.canMove({ x: 16, y: 16 }, { x: 48, y: 48 })).toBe(false);
  });
});
