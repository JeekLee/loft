import { describe, expect, it } from "vitest";

import { loadTestMap as loadMap } from "./testing/maps";
import { findPath, nearestWalkable } from "./pathfinder";
import { createWalkModel } from "./walk";

const grid = (collision: { x: number; y: number; width: number; height: number }[], columns = 5, rows = 5) =>
  createWalkModel({ tile: 32, columns, rows, widthPx: columns * 32, heightPx: rows * 32, collision });
const cells = (path: { cx: number; cy: number }[] | null) => path?.map((c) => `${c.cx},${c.cy}`);

describe("findPath (A* on the walk grid)", () => {
  it("goes diagonally across open floor", () => {
    expect(cells(findPath(grid([]), { cx: 0, cy: 0 }, [{ cx: 3, cy: 3 }]))).toEqual(["0,0", "1,1", "2,2", "3,3"]);
  });

  it("never cuts a corner: a diagonal needs both orthogonal neighbours and all four steps free", () => {
    // (1,0) blocked: 0,0 → 1,1 is not allowed, the path goes down first.
    const path = findPath(grid([{ x: 32, y: 0, width: 32, height: 32 }]), { cx: 0, cy: 0 }, [{ cx: 1, cy: 1 }]);
    expect(cells(path)).toEqual(["0,0", "0,1", "1,1"]);
  });

  it("respects thin walls (blocked steps) between walkable cells", () => {
    // 8-px wall between columns 1 and 2 on rows 0..3, open on row 4.
    const walk = grid([{ x: 60, y: 0, width: 8, height: 128 }]);
    const path = findPath(walk, { cx: 1, cy: 0 }, [{ cx: 2, cy: 0 }])!;
    expect(path.some((c) => c.cy === 4)).toBe(true);
    for (let i = 1; i < path.length; i++) {
      const a = path[i - 1]!;
      const b = path[i]!;
      expect(walk.segmentHitsCollision(walk.centreOf(a.cx, a.cy), walk.centreOf(b.cx, b.cy))).toBe(false);
    }
  });

  it("returns null when no goal is reachable and [start] when already there", () => {
    const walled = grid([{ x: 0, y: 64, width: 160, height: 32 }]);
    expect(findPath(walled, { cx: 0, cy: 0 }, [{ cx: 0, cy: 4 }])).toBeNull();
    expect(cells(findPath(walled, { cx: 0, cy: 0 }, [{ cx: 0, cy: 0 }]))).toEqual(["0,0"]);
  });

  it("can start on a blocked cell (seated on furniture) and steps off to a walkable neighbour", () => {
    const seat = { x: 80, y: 70 };
    const walk = createWalkModel({
      tile: 32,
      columns: 5,
      rows: 5,
      widthPx: 160,
      heightPx: 160,
      collision: [{ x: 64, y: 64, width: 32, height: 32 }],
      seats: [seat],
    });
    const path = findPath(walk, { cx: 2, cy: 2 }, [{ cx: 2, cy: 4 }], seat)!;
    expect(cells(path)?.[0]).toBe("2,2");
    expect(path.slice(1).every((c) => !walk.isBlocked(c.cx, c.cy))).toBe(true);
    expect(walk.canMove(seat, walk.centreOf(path[1]!.cx, path[1]!.cy))).toBe(true);
    // Without the seat point nobody can start inside the rect.
    expect(findPath(walk, { cx: 2, cy: 2 }, [{ cx: 2, cy: 4 }])).toBeNull();
  });

  it("picks the closest of several goals", () => {
    expect(cells(findPath(grid([]), { cx: 0, cy: 0 }, [{ cx: 4, cy: 4 }, { cx: 0, cy: 2 }]))?.at(-1)).toBe("0,2");
  });

  for (const mapId of ["hall-1f", "floor-template", "studio"]) {
    it(`${mapId}: spawn reaches every door and seat, and every path step passes the server move check`, async () => {
      const map = await loadMap(mapId);
      const walk = createWalkModel(map);
      const spawn = walk.cellOf({ x: map.spawns[0]!.x + 16, y: map.spawns[0]!.y + 16 });
      const doorCells = map.doors.map((d) => walk.cellOf({ x: d.rect.x + 16, y: d.rect.y + 16 }));
      const seatCells = map.seats.map((s) => walk.cellOf(s));
      for (const target of doorCells) expect(findPath(walk, spawn, [target]), JSON.stringify(target)).not.toBeNull();
      for (const seat of seatCells) {
        const around = [
          { cx: seat.cx + 1, cy: seat.cy },
          { cx: seat.cx - 1, cy: seat.cy },
          { cx: seat.cx, cy: seat.cy + 1 },
          { cx: seat.cx, cy: seat.cy - 1 },
        ];
        expect(findPath(walk, spawn, around), JSON.stringify(seat)).not.toBeNull();
      }
      for (let cy = 0; cy < map.rows; cy++) {
        for (let cx = 0; cx < map.columns; cx++) {
          const path = findPath(walk, spawn, [{ cx, cy }]);
          for (let i = 1; i < (path?.length ?? 0); i++) {
            const a = path![i - 1]!;
            const b = path![i]!;
            expect(walk.canMove(walk.centreOf(a.cx, a.cy), walk.centreOf(b.cx, b.cy))).toBe(true);
          }
        }
      }
    });
  }
});

describe("nearestWalkable", () => {
  it("returns the cell itself when walkable, else the closest walkable cell", () => {
    const walk = grid([{ x: 64, y: 64, width: 32, height: 32 }]);
    expect(nearestWalkable(walk, { cx: 1, cy: 1 })).toEqual({ cx: 1, cy: 1 });
    const near = nearestWalkable(walk, { cx: 2, cy: 2 })!;
    expect(Math.abs(near.cx - 2) + Math.abs(near.cy - 2)).toBe(1);
  });
});
