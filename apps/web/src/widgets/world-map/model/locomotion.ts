import { Facing } from "@loft/protocol";

import type { Point } from "./map-format";

/** The move check a predicted step must pass (`walk.canMove`, seat-aware in the controller). */
export type MoveCheck = (from: Point, to: Point) => boolean;

/** Walking speed: 4 tiles per second (plan "이동"), the server's MovementRules speed. */
export const SPEED_PX_PER_S = 128;
/** A frame longer than this (tab asleep, debugger) moves only this far: no teleporting past the speed check. */
const MAX_FRAME_MS = 250;

export type SelfState = { x: number; y: number; facing: Facing; moving: boolean };
export type KeyDirection = { dx: number; dy: number };

/** Diagonals face the horizontal direction (world.proto Facing); no input keeps the facing. */
export function facingFor(dx: number, dy: number, previous: Facing): Facing {
  if (dx < 0) return Facing.LEFT;
  if (dx > 0) return Facing.RIGHT;
  if (dy < 0) return Facing.UP;
  if (dy > 0) return Facing.DOWN;
  return previous;
}

const budget = (dtMs: number) => (SPEED_PX_PER_S * Math.min(Math.max(dtMs, 0), MAX_FRAME_MS)) / 1000;

/**
 * One frame of keyboard movement (client prediction): diagonal input is normalised, a blocked move slides
 * along the free axis, and every accepted step passes the same check the server runs (`canMove`).
 */
export function stepWithKeys(canMove: MoveCheck, s: SelfState, dir: KeyDirection, dtMs: number): SelfState {
  const facing = facingFor(dir.dx, dir.dy, s.facing);
  const length = Math.hypot(dir.dx, dir.dy);
  if (length === 0) return { ...s, moving: false };
  const distance = budget(dtMs);
  const mx = (dir.dx / length) * distance;
  const my = (dir.dy / length) * distance;
  const from = { x: s.x, y: s.y };
  const tries: Point[] = [{ x: s.x + mx, y: s.y + my }];
  if (mx !== 0 && my !== 0) tries.push({ x: s.x + mx, y: s.y }, { x: s.x, y: s.y + my });
  for (const to of tries) {
    if (canMove(from, to)) return { x: to.x, y: to.y, facing, moving: true };
  }
  return { ...s, facing, moving: false };
}

/**
 * One frame along a click-to-move path (waypoints = cell centres from A*). A leg the server would refuse
 * (map changed under us, a correction moved us) drops the rest of the path.
 */
export function stepAlongPath(
  canMove: MoveCheck,
  s: SelfState,
  waypoints: readonly Point[],
  dtMs: number,
): { state: SelfState; rest: Point[] } {
  let left = budget(dtMs);
  let x = s.x;
  let y = s.y;
  let facing = s.facing;
  const rest = [...waypoints];
  let moved = false;
  while (rest.length > 0 && left > 0) {
    const target = rest[0]!;
    const dx = target.x - x;
    const dy = target.y - y;
    const distance = Math.hypot(dx, dy);
    if (distance === 0) {
      rest.shift();
      continue;
    }
    if (!canMove({ x, y }, target)) {
      return { state: { x, y, facing, moving: false }, rest: [] };
    }
    facing = facingFor(Math.abs(dx) < 1e-9 ? 0 : dx, Math.abs(dy) < 1e-9 ? 0 : dy, facing);
    if (distance <= left) {
      x = target.x;
      y = target.y;
      left -= distance;
      rest.shift();
    } else {
      x += (dx / distance) * left;
      y += (dy / distance) * left;
      left = 0;
    }
    moved = true;
  }
  return { state: { x, y, facing, moving: moved && rest.length > 0 }, rest };
}
