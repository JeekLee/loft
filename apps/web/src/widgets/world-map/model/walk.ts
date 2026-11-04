import type { Point, Rect } from "./map-format";

/**
 * The walk model (ruling R22, binding contract in packages/art/README.md "Walk model"), computed from the
 * map's `collision` rects only:
 * - a cell is blocked iff its centre lies in a rect (half-open `[x, x+w) × [y, y+h)`) or it is outside the map;
 * - a step between two 4-adjacent walkable cells is blocked iff the closed centre-to-centre segment intersects a rect.
 *
 * `canMove` mirrors the server's move check (world-domain `MovementValidator`): inside the map, the swept
 * segment hits no rect (rects containing the start are ignored so standing up from a seat works), and every
 * cell crossed after the start cell is walkable (an exact grid-corner crossing needs both side cells walkable).
 */
export type WalkModel = {
  readonly tile: number;
  readonly columns: number;
  readonly rows: number;
  isBlocked(cx: number, cy: number): boolean;
  /** For 4-adjacent cells. */
  isStepBlocked(ax: number, ay: number, bx: number, by: number): boolean;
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

  /** Exact grid traversal from the start cell to the target cell (server: `passesBlockedCell`). */
  const passesBlockedCell = (from: Point, to: Point): boolean => {
    const start = cellOf(from);
    const end = cellOf(to);
    let { cx, cy } = start;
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
      if (order === 0) {
        if (isBlocked(cx + stepX, cy) || isBlocked(cx, cy + stepY)) return true;
        cx += stepX;
        cy += stepY;
      } else if (order < 0) {
        cx += stepX;
      } else {
        cy += stepY;
      }
      if (isBlocked(cx, cy)) return true;
    }
    return false;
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
    canMove(from, to) {
      if (to.x < 0 || to.y < 0 || to.x >= map.widthPx || to.y >= map.heightPx) return false;
      for (const r of collision) {
        if (!contains(r, from.x, from.y) && segmentIntersects(r, from, to)) return false;
      }
      return !passesBlockedCell(from, to);
    },
    cellOf,
    centreOf,
  };
}
