import type { Point } from "./map-format";
import type { WalkModel } from "./walk";

export type Cell = { cx: number; cy: number };

const SQRT2 = Math.SQRT2;
const ORTHOGONAL = [
  [1, 0],
  [-1, 0],
  [0, 1],
  [0, -1],
] as const;
const DIAGONAL = [
  [1, 1],
  [1, -1],
  [-1, 1],
  [-1, -1],
] as const;

const octile = (a: Cell, b: Cell) => {
  const dx = Math.abs(a.cx - b.cx);
  const dy = Math.abs(a.cy - b.cy);
  return Math.max(dx, dy) + (SQRT2 - 1) * Math.min(dx, dy);
};

/**
 * Neighbours of `c` on the walk grid: 4-neighbour steps per the walk model (R22), and diagonal steps only when
 * both orthogonal neighbours are walkable, all four steps around the 2×2 block are free and the diagonal
 * segment itself passes the server's move check (so a small rect at the shared corner also blocks it).
 * A blocked start (seated on furniture) may step to a walkable 4-neighbour the server lets it reach from the
 * seat point `from` (standing up leaves the seat rect through the seat cell).
 */
function neighbours(walk: WalkModel, c: Cell, from: Point | null): { cell: Cell; cost: number }[] {
  const out: { cell: Cell; cost: number }[] = [];
  const fromBlocked = walk.isBlocked(c.cx, c.cy);
  for (const [dx, dy] of ORTHOGONAL) {
    const n = { cx: c.cx + dx, cy: c.cy + dy };
    if (walk.isBlocked(n.cx, n.cy)) continue;
    const free = fromBlocked
      ? from !== null && walk.canMove(from, walk.centreOf(n.cx, n.cy))
      : !walk.isStepBlocked(c.cx, c.cy, n.cx, n.cy);
    if (free) out.push({ cell: n, cost: 1 });
  }
  if (fromBlocked) return out;
  for (const [dx, dy] of DIAGONAL) {
    const n = { cx: c.cx + dx, cy: c.cy + dy };
    const h = { cx: c.cx + dx, cy: c.cy };
    const v = { cx: c.cx, cy: c.cy + dy };
    if (walk.isBlocked(n.cx, n.cy) || walk.isBlocked(h.cx, h.cy) || walk.isBlocked(v.cx, v.cy)) continue;
    if (
      walk.isStepBlocked(c.cx, c.cy, h.cx, h.cy) ||
      walk.isStepBlocked(h.cx, h.cy, n.cx, n.cy) ||
      walk.isStepBlocked(c.cx, c.cy, v.cx, v.cy) ||
      walk.isStepBlocked(v.cx, v.cy, n.cx, n.cy)
    ) {
      continue;
    }
    if (!walk.canMove(walk.centreOf(c.cx, c.cy), walk.centreOf(n.cx, n.cy))) continue;
    out.push({ cell: n, cost: SQRT2 });
  }
  return out;
}

/**
 * A* from `start` to the nearest of `goals` (cells). Returns the cells from start to goal inclusive, or null
 * when no goal is reachable. `startPoint` = where the feet are (needed to leave a seat on a blocked cell).
 * Maps are small (≤ 16×8 tiles), so a sorted open list is plenty.
 */
export function findPath(walk: WalkModel, start: Cell, goals: readonly Cell[], startPoint: Point | null = null): Cell[] | null {
  const key = (c: Cell) => c.cy * walk.columns + c.cx;
  const goalKeys = new Set(goals.filter((g) => !walk.isBlocked(g.cx, g.cy) || key(g) === key(start)).map(key));
  if (goalKeys.size === 0) return null;
  const goalCells = goals.filter((g) => goalKeys.has(key(g)));
  const h = (c: Cell) => Math.min(...goalCells.map((g) => octile(c, g)));

  type Node = { cell: Cell; g: number; f: number; order: number };
  const open: Node[] = [{ cell: start, g: 0, f: h(start), order: 0 }];
  const best = new Map<number, number>([[key(start), 0]]);
  const cameFrom = new Map<number, Cell>();
  const closed = new Set<number>();
  let order = 1;

  while (open.length > 0) {
    open.sort((a, b) => a.f - b.f || a.order - b.order);
    const node = open.shift()!;
    const k = key(node.cell);
    if (closed.has(k)) continue;
    closed.add(k);
    if (goalKeys.has(k)) {
      const path = [node.cell];
      let at = cameFrom.get(k);
      while (at) {
        path.unshift(at);
        at = cameFrom.get(key(at));
      }
      return path;
    }
    for (const { cell, cost } of neighbours(walk, node.cell, k === key(start) ? startPoint : null)) {
      const nk = key(cell);
      if (closed.has(nk)) continue;
      const g = node.g + cost;
      if (g >= (best.get(nk) ?? Infinity)) continue;
      best.set(nk, g);
      cameFrom.set(nk, node.cell);
      open.push({ cell, g, f: g + h(cell), order: order++ });
    }
  }
  return null;
}

/** `cell` if walkable, else the closest walkable cell (by distance; null when the map has none). */
export function nearestWalkable(walk: WalkModel, cell: Cell): Cell | null {
  if (!walk.isBlocked(cell.cx, cell.cy)) return cell;
  let found: Cell | null = null;
  let bestDistance = Infinity;
  for (let cy = 0; cy < walk.rows; cy++) {
    for (let cx = 0; cx < walk.columns; cx++) {
      if (walk.isBlocked(cx, cy)) continue;
      const d = Math.hypot(cx - cell.cx, cy - cell.cy);
      if (d < bestDistance) {
        bestDistance = d;
        found = { cx, cy };
      }
    }
  }
  return found;
}
