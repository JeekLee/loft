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
  | { kind: "board" }
  | { kind: "computer" }
  | { kind: "easel"; slot: number }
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

const distanceToCentre = (r: Rect, p: Point) => Math.hypot(p.x - r.x - r.width / 2, p.y - r.y - r.height / 2);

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
    const besideEasel = map.easels?.some(easel => easel.slot === door.slot) ?? false;
    // R22: adjacent door/easel centres share a midpoint. Keep the door eligible there (well within
    // the server's 48px entry margin), compare centres, and retain its stable first position on ties.
    // Without an easel, the original door-cell eligibility and rectangle distance remain unchanged.
    if (onDoor(map, door, feet) || besideEasel && within(door.rect, feet, map.tile / 2)) {
      found.push({ target: { kind: "door", target: door.target }, distance: besideEasel ? distanceToCentre(door.rect, feet) : distanceToRect(door.rect, feet) });
    }
  }
  for (const [kind, rects] of [["board", map.boards], ["computer", map.computers]] as const) {
    for (const rect of rects) if (within(rect, feet, ELEVATOR_MARGIN_PX)) {
      found.push({ target: { kind }, distance: distanceToRect(rect, feet) });
    }
  }
  for (const easel of map.easels ?? []) {
    if (within(easel.rect, feet, map.tile / 2)) found.push({ target: { kind: "easel", slot: easel.slot }, distance: distanceToCentre(easel.rect, feet) });
  }
  return found;
}

const sameTarget = (a: InteractionTarget, b: InteractionTarget) =>
  a.kind === b.kind &&
  (a.kind !== "easel" || a.slot === (b as { slot: number }).slot) &&
  (a.kind !== "seat" || a.seatId === (b as { seatId: string }).seatId) &&
  (a.kind !== "door" || a.target === (b as { target: string }).target);

/** M6 user decision: one prompt follows E's nearest target, under the avatar. */
export function promptAnchor(map: MapModel, feet: Point, ctx: InteractionContext): Point | null {
  return availableInteraction(map, feet, ctx) ? { x: feet.x, y: feet.y } : null;
}

/** What E does right now: stand up when seated, else the nearest target in reach. */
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
  for (const easel of map.easels ?? []) {
    if (within({ ...easel.rect, y: easel.rect.y - map.tile }, p, 0)) return { kind: "easel", slot: easel.slot };
  }
  for (const [kind, rects] of [["board", map.boards], ["computer", map.computers]] as const) {
    for (const rect of rects) if (within(rect, p, 0)) return { kind };
  }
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
