import type { Point, Rect } from "./map-format";

/**
 * The walk model (ruling R22, binding contract in packages/art/README.md "Walk model"), computed from the
 * map's `collision` rects only:
 * - a cell is blocked iff its centre lies in a rect (half-open `[x, x+w) × [y, y+h)`) or it is outside the map;
 * - a step between two 4-adjacent walkable cells is blocked iff the closed centre-to-centre segment intersects a rect.
 *
 * `canMove` mirrors the server's move check (world-domain `MovementValidator`, tested with the same vectors):
 * the target is inside the map, in a walkable cell and in no rect; the swept segment hits no rect; the cells
 * it crosses are linked by unblocked walk-model steps, and an exact grid-corner crossing needs both orthogonal
 * routes free. Only a move that starts on a seat point may start inside a rect (standing up), and it must
 * leave that rect within the seat cell; its first step is exempt from the step check.
 */
export type WalkModel = {
  readonly tile: number;
  readonly columns: number;
  readonly rows: number;
  isBlocked(cx: number, cy: number): boolean;
  /** For 4-adjacent cells. */
  isStepBlocked(ax: number, ay: number, bx: number, by: number): boolean;
  /** True when the point lies in some collision rect (e.g. feet still on the furniture after standing up). */
  insideCollision(p: Point): boolean;
  /** True when the segment from `a` to `b` intersects some collision rect. */
  segmentHitsCollision(a: Point, b: Point): boolean;
  canMove(from: Point, to: Point): boolean;
  cellOf(p: Point): { cx: number; cy: number };
  centreOf(cx: number, cy: number): Point;
};

export type WalkMapInput = {
  tile: number;
  columns: number;
  rows: number;
  widthPx: number;
  heightPx: number;
  collision: readonly Rect[];
  /** Seat points (a move starting exactly on one is a stand-up move). */
  seats?: readonly Point[];
};

const contains = (r: Rect, px: number, py: number) => px >= r.x && px < r.x + r.width && py >= r.y && py < r.y + r.height;

/**
 * True when some point of the closed segment a..b lies in the half-open rect: Liang–Barsky clip against the
 * closed rect, then test the clipped part's midpoint (same as the server's `Area.intersects`).
 */
export function segmentIntersects(r: Rect, a: Point, b: Point): boolean {
  const dx = b.x - a.x;
  const dy = b.y - a.y;
  let t0 = 0;
  let t1 = 1;
  const clip = (p: number, q: number): boolean => {
    if (p === 0) return q >= 0;
    const ratio = q / p;
    if (p < 0) {
      if (ratio > t1) return false;
      t0 = Math.max(t0, ratio);
    } else {
      if (ratio < t0) return false;
      t1 = Math.min(t1, ratio);
    }
    return true;
  };
  if (!clip(-dx, a.x - r.x) || !clip(dx, r.x + r.width - a.x) || !clip(-dy, a.y - r.y) || !clip(dy, r.y + r.height - a.y)) {
    return false;
  }
  const mid = (t0 + t1) / 2;
  return contains(r, a.x + dx * mid, a.y + dy * mid);
}

/** Fraction along a..b where the segment leaves the rect it starts in (server `Area.exitFraction`). */
function exitFraction(r: Rect, a: Point, b: Point): number {
  const dx = b.x - a.x;
  const dy = b.y - a.y;
  let t0 = 0;
  let t1 = 1;
  const clip = (p: number, q: number): boolean => {
    if (p === 0) return q >= 0;
    const ratio = q / p;
    if (p < 0) {
      if (ratio > t1) return false;
      t0 = Math.max(t0, ratio);
    } else {
      if (ratio < t0) return false;
      t1 = Math.min(t1, ratio);
    }
    return true;
  };
  // Every edge must narrow the interval (no short-circuit).
  let touches = clip(-dx, a.x - r.x);
  touches = clip(dx, r.x + r.width - a.x) && touches;
  touches = clip(-dy, a.y - r.y) && touches;
  touches = clip(dy, r.y + r.height - a.y) && touches;
  return touches ? t1 : 0;
}

export function createWalkModel(map: WalkMapInput): WalkModel {
  const { tile, columns, rows, collision } = map;
  const blocked = new Uint8Array(columns * rows);
  for (let cy = 0; cy < rows; cy++) {
    for (let cx = 0; cx < columns; cx++) {
      const x = cx * tile + tile / 2;
      const y = cy * tile + tile / 2;
      blocked[cy * columns + cx] = collision.some((r) => contains(r, x, y)) ? 1 : 0;
    }
  }

  const isBlocked = (cx: number, cy: number) =>
    cx < 0 || cy < 0 || cx >= columns || cy >= rows || blocked[cy * columns + cx] === 1;
  const centreOf = (cx: number, cy: number): Point => ({ x: cx * tile + tile / 2, y: cy * tile + tile / 2 });
  const cellOf = (p: Point) => ({ cx: Math.floor(p.x / tile), cy: Math.floor(p.y / tile) });
  const segmentHitsCollision = (a: Point, b: Point) => collision.some((r) => segmentIntersects(r, a, b));

  const stepFree = (ax: number, ay: number, bx: number, by: number, exempt: boolean) =>
    !isBlocked(bx, by) && (exempt || !segmentHitsCollision(centreOf(ax, ay), centreOf(bx, by)));

  /** Exact grid traversal checking cells and steps on the way (server: `followsSteps`). */
  const followsSteps = (from: Point, to: Point, fromSeat: boolean): boolean => {
    const end = cellOf(to);
    let { cx, cy } = cellOf(from);
    let firstStep = true;
    const adx = Math.abs(to.x - from.x);
    const ady = Math.abs(to.y - from.y);
    const stepX = Math.sign(to.x - from.x);
    const stepY = Math.sign(to.y - from.y);
    while (cx !== end.cx || cy !== end.cy) {
      const crossX = cx !== end.cx;
      const crossY = cy !== end.cy;
      const nx = crossX ? Math.abs((stepX > 0 ? (cx + 1) * tile : cx * tile) - from.x) : 0;
      const ny = crossY ? Math.abs((stepY > 0 ? (cy + 1) * tile : cy * tile) - from.y) : 0;
      const order = !crossX ? 1 : !crossY ? -1 : Math.sign(nx * ady - ny * adx);
      const exempt = firstStep && fromSeat;
      let nextX = cx;
      let nextY = cy;
      if (order === 0) {
        nextX = cx + stepX;
        nextY = cy + stepY;
        if (
          !stepFree(cx, cy, nextX, cy, exempt) ||
          !stepFree(nextX, cy, nextX, nextY, false) ||
          !stepFree(cx, cy, cx, nextY, exempt) ||
          !stepFree(cx, nextY, nextX, nextY, false)
        ) {
          return false;
        }
      } else {
        if (order < 0) nextX = cx + stepX;
        else nextY = cy + stepY;
        if (!stepFree(cx, cy, nextX, nextY, exempt)) return false;
      }
      cx = nextX;
      cy = nextY;
      firstStep = false;
    }
    return true;
  };

  const seats = map.seats ?? [];
  const leavesWithinCell = (r: Rect, from: Point, to: Point) => {
    const t = exitFraction(r, from, to);
    const ex = from.x + (to.x - from.x) * t;
    const ey = from.y + (to.y - from.y) * t;
    const { cx, cy } = cellOf(from);
    return ex >= cx * tile && ex <= cx * tile + tile && ey >= cy * tile && ey <= cy * tile + tile;
  };

  return {
    tile,
    columns,
    rows,
    isBlocked,
    isStepBlocked(ax, ay, bx, by) {
      return segmentHitsCollision(centreOf(ax, ay), centreOf(bx, by));
    },
    segmentHitsCollision,
    insideCollision: (p) => collision.some((r) => contains(r, p.x, p.y)),
    canMove(from, to) {
      if (to.x < 0 || to.y < 0 || to.x >= map.widthPx || to.y >= map.heightPx) return false;
      const target = cellOf(to);
      if (isBlocked(target.cx, target.cy) || collision.some((r) => contains(r, to.x, to.y))) return false;
      const fromSeat = seats.some((s) => s.x === from.x && s.y === from.y);
      for (const r of collision) {
        if (!contains(r, from.x, from.y)) {
          if (segmentIntersects(r, from, to)) return false;
        } else if (!fromSeat || !leavesWithinCell(r, from, to)) {
          return false;
        }
      }
      return followsSteps(from, to, fromSeat);
    },
    cellOf,
    centreOf,
  };
}
