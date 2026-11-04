import type { MapDoor, MapModel, MapSeat, Point, Rect } from "./map-format";
import type { Cell } from "./pathfinder";
import type { WalkModel } from "./walk";

/** Server rules (W2 WorldSettings, ruling R25): feet within 48 px of the seat point. */
export const SEAT_REACH_PX = 48;
/** Server rules: feet inside the elevator area grown by 32 px. */
export const ELEVATOR_MARGIN_PX = 32;
/** Door sprites stand on the wall above their approach rect: a click there means the door too. */
const DOOR_SPRITE_HEIGHT_PX = 64;

export type InteractionTarget =
  | { kind: "seat"; seatId: string }
  | { kind: "elevator" }
  /** Studio and public-studio doors, and a studio's `exit` door (M4). */
  | { kind: "door"; target: string };
export type Interaction = InteractionTarget | { kind: "stand" };

export type InteractionContext = {
  /** Seats someone else sits on. */
  occupied: ReadonlySet<string>;
  /** The seat the viewer sits on, if any. */
  seatedOn: string | null;
};

const within = (r: Rect, p: Point, margin: number) =>
  p.x >= r.x - margin && p.x < r.x + r.width + margin && p.y >= r.y - margin && p.y < r.y + r.height + margin;

const distanceToRect = (r: Rect, p: Point) => {
  const dx = Math.max(r.x - p.x, 0, p.x - (r.x + r.width));
  const dy = Math.max(r.y - p.y, 0, p.y - (r.y + r.height));
  return Math.hypot(dx, dy);
};

/** Every door but the elevator's: studio doors on floors, the studio's exit door inside (M4). */
const studioDoors = (map: MapModel) => map.doors.filter((d) => d.target !== "elevator");

/** Cells an object rect covers: those whose centre it contains (packages/art/README.md "Object semantics"). */
export function cellsOf(map: Pick<MapModel, "tile" | "columns" | "rows">, r: Rect): Cell[] {
  const cells: Cell[] = [];
  for (let cy = 0; cy < map.rows; cy++) {
    for (let cx = 0; cx < map.columns; cx++) {
      if (within(r, { x: cx * map.tile + map.tile / 2, y: cy * map.tile + map.tile / 2 }, 0)) cells.push({ cx, cy });
    }
  }
  return cells;
}

export const doorCellsOf = (map: Pick<MapModel, "tile" | "columns" | "rows">, door: MapDoor) => cellsOf(map, door.rect);

/** A seat maps to the cell of its point. */
export const seatCellOf = (map: Pick<MapModel, "tile">, seat: MapSeat): Cell => ({
  cx: Math.floor(seat.x / map.tile),
  cy: Math.floor(seat.y / map.tile),
});

const onDoor = (map: MapModel, door: MapDoor, feet: Point) => {
  const cx = Math.floor(feet.x / map.tile);
  const cy = Math.floor(feet.y / map.tile);
  return doorCellsOf(map, door).some((c) => c.cx === cx && c.cy === cy);
};

/** Every target in reach of `feet`, with its distance (the nearest one wins). */
function inReach(map: MapModel, feet: Point, ctx: InteractionContext): { target: InteractionTarget; distance: number }[] {
  const found: { target: InteractionTarget; distance: number }[] = [];
  for (const seat of map.seats) {
    if (ctx.occupied.has(seat.id)) continue;
    const distance = Math.hypot(seat.x - feet.x, seat.y - feet.y);
    if (distance <= SEAT_REACH_PX) found.push({ target: { kind: "seat", seatId: seat.id }, distance });
  }
  for (const area of map.elevators) {
    if (within(area, feet, ELEVATOR_MARGIN_PX)) found.push({ target: { kind: "elevator" }, distance: distanceToRect(area, feet) });
  }
  for (const door of studioDoors(map)) {
    if (onDoor(map, door, feet)) {
      found.push({ target: { kind: "door", target: door.target }, distance: distanceToRect(door.rect, feet) });
    }
  }
  return found;
}

const sameTarget = (a: InteractionTarget, b: InteractionTarget) =>
  a.kind === b.kind &&
  (a.kind !== "seat" || a.seatId === (b as { seatId: string }).seatId) &&
  (a.kind !== "door" || a.target === (b as { target: string }).target);

/**
 * Where the small "E 또는 탭으로 열기" prompt sits (user decision: doors and the elevator open only on E, a click/tap
 * on them or the hint button, never by walking onto them): over the nearest door or elevator in reach, whatever E
 * would pick (a nearer seat must not hide it, review W9 M6) — the top centre of that door, or of the elevator's
 * door (else its area) nearest the feet. Null when none is in reach or while seated.
 */
export function promptAnchor(map: MapModel, feet: Point, ctx: InteractionContext): Point | null {
  if (ctx.seatedOn !== null) return null;
  const target = inReach(map, feet, ctx)
    .filter((f) => f.target.kind === "door" || f.target.kind === "elevator")
    .sort((a, b) => a.distance - b.distance)[0]?.target;
  if (!target) return null;
  const topCentre = (r: Rect): Point => ({ x: r.x + r.width / 2, y: r.y });
  const nearest = (rects: Rect[]) =>
    rects.reduce<Rect | null>((best, r) => (best === null || distanceToRect(r, feet) < distanceToRect(best, feet) ? r : best), null);
  const rect =
    target.kind === "door"
      ? nearest(map.doors.filter((d) => d.target === target.target).map((d) => d.rect))
      : (nearest(map.doors.filter((d) => d.target === "elevator").map((d) => d.rect)) ?? nearest(map.elevators));
  return rect ? topCentre(rect) : null;
}

/** What E (or a tap on the hint) does right now: stand up when seated, else the nearest target in reach. */
export function availableInteraction(map: MapModel, feet: Point, ctx: InteractionContext): Interaction | null {
  if (ctx.seatedOn !== null) return { kind: "stand" };
  const found = inReach(map, feet, ctx).sort((a, b) => a.distance - b.distance);
  return found[0]?.target ?? null;
}

export function canInteract(map: MapModel, feet: Point, target: InteractionTarget, ctx: InteractionContext): boolean {
  return inReach(map, feet, ctx).some((f) => sameTarget(f.target, target));
}

/** The target under a click/tap in map pixels: a seat's cell, the elevator, a door (its sprite included). */
export function hitTarget(map: MapModel, p: Point): InteractionTarget | null {
  for (const seat of map.seats) {
    const cell = seatCellOf(map, seat);
    const rect = { x: cell.cx * map.tile, y: cell.cy * map.tile, width: map.tile, height: map.tile };
    if (within(rect, p, 0)) return { kind: "seat", seatId: seat.id };
  }
  for (const door of map.doors) {
    const sprite = { ...door.rect, y: door.rect.y - DOOR_SPRITE_HEIGHT_PX, height: door.rect.height + DOOR_SPRITE_HEIGHT_PX };
    if (door.target === "elevator") {
      if (within(door.rect, p, 0)) return { kind: "elevator" };
    } else if (within(sprite, p, 0)) {
      return { kind: "door", target: door.target };
    }
  }
  for (const area of map.elevators) if (within(area, p, 0)) return { kind: "elevator" };
  return null;
}

/** Walkable cells whose centre is in reach of `target`: where click-to-interact walks to. */
export function approachCells(map: MapModel, walk: WalkModel, target: InteractionTarget): Cell[] {
  const ctx: InteractionContext = { occupied: new Set(), seatedOn: null };
  const cells: Cell[] = [];
  for (let cy = 0; cy < walk.rows; cy++) {
    for (let cx = 0; cx < walk.columns; cx++) {
      if (walk.isBlocked(cx, cy)) continue;
      if (canInteract(map, walk.centreOf(cx, cy), target, ctx)) cells.push({ cx, cy });
    }
  }
  return cells;
}
