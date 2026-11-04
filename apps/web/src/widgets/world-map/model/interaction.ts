import type { MapModel, Point, Rect } from "./map-format";
import type { Cell } from "./pathfinder";
import type { WalkModel } from "./walk";

/** Server rules (W2 WorldSettings, ruling R25): feet within 48 px of the seat point. */
export const SEAT_REACH_PX = 48;
/** Server rules: feet inside the elevator area grown by 32 px. */
export const ELEVATOR_MARGIN_PX = 32;
/** Door rects cover the approach cells; a little slack for feet on the edge. */
const DOOR_MARGIN_PX = 8;
/** Door sprites stand on the wall above their approach rect: a click there means the door too. */
const DOOR_SPRITE_HEIGHT_PX = 64;

export type InteractionTarget =
  | { kind: "seat"; seatId: string }
  | { kind: "elevator" }
  /** Studio and public-studio doors: "준비 중" in M2. */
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

const studioDoors = (map: MapModel) => map.doors.filter((d) => d.target !== "elevator" && d.target !== "exit");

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
    if (within(door.rect, feet, DOOR_MARGIN_PX)) {
      found.push({ target: { kind: "door", target: door.target }, distance: distanceToRect(door.rect, feet) });
    }
  }
  return found;
}

const sameTarget = (a: InteractionTarget, b: InteractionTarget) =>
  a.kind === b.kind &&
  (a.kind !== "seat" || a.seatId === (b as { seatId: string }).seatId) &&
  (a.kind !== "door" || a.target === (b as { target: string }).target);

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
    const cx = Math.floor(seat.x / map.tile) * map.tile;
    const cy = Math.floor(seat.y / map.tile) * map.tile;
    if (within({ x: cx, y: cy, width: map.tile, height: map.tile }, p, 0)) return { kind: "seat", seatId: seat.id };
  }
  for (const door of map.doors) {
    const sprite = { ...door.rect, y: door.rect.y - DOOR_SPRITE_HEIGHT_PX, height: door.rect.height + DOOR_SPRITE_HEIGHT_PX };
    if (door.target === "elevator") {
      if (within(door.rect, p, 0)) return { kind: "elevator" };
    } else if (door.target !== "exit" && within(sprite, p, 0)) {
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
