import type { WorldMove } from "@/entities/world";

import type { MoveCheck, SelfState } from "./locomotion";

/** At most one Move per tick (20 Hz), except the turn points below. */
export const MOVE_INTERVAL_MS = 50;

export type MoveSender = {
  /** Called every frame with the predicted self state; sends when due. */
  update(state: SelfState): void;
  /** The authoritative position was applied (correction, snapshot, seat): nothing to report for it. */
  reset(state: SelfState): void;
  /** True when the server already has this (stopped) state: nothing left to send. */
  settled(state: SelfState): boolean;
};

type Point = { x: number; y: number };
const EPSILON = 1e-6;
const sign = (v: number) => (Math.abs(v) < EPSILON ? 0 : Math.sign(v));

/**
 * Turns the predicted self state into Move messages (client.proto Move): whole feet pixels (floored, so the
 * cell is the one the prediction checked), at most every 50 ms while walking, then one final `moving = false`.
 * A turn on the spot is sent once as a stopped Move.
 *
 * Invariant (I2, ruling R32): the server judges each Move by the chord from the last accepted position, so
 * every chord between two consecutive sent Moves passes the same move check (`canMove`). Two rules keep it:
 * - when the walk changes direction (key change, slide axis, A* vertex) the turn point is sent at once, so a
 *   chord never cuts a convex corner (still inside the server's distance budget);
 * - a due position whose chord would still fail falls back to the latest frame position since the last send
 *   whose chord passes (or waits).
 */
export function createMoveSender(options: {
  now: () => number;
  send: (move: WorldMove) => number;
  canMove?: MoveCheck;
  intervalMs?: number;
}): MoveSender {
  const { now, send, canMove = () => true, intervalMs = MOVE_INTERVAL_MS } = options;
  let last: WorldMove | null = null;
  let lastAt = -Infinity;
  /** Frame positions (whole px) since the last send: fallback chord ends. */
  let trail: WorldMove[] = [];
  let previous: SelfState | null = null;
  let previousDirection: [number, number] = [0, 0];

  const quantise = (s: SelfState): WorldMove => ({
    x: Math.floor(s.x),
    y: Math.floor(s.y),
    facing: s.facing,
    moving: s.moving,
  });
  const same = (a: WorldMove, b: WorldMove) =>
    a.x === b.x && a.y === b.y && a.facing === b.facing && a.moving === b.moving;
  const samePlace = (a: Point, b: Point) => a.x === b.x && a.y === b.y;

  const emit = (move: WorldMove): boolean => {
    if (send(move) <= 0) return false;
    last = move;
    lastAt = now();
    const at = trail.findIndex((p) => samePlace(p, move));
    trail = at >= 0 ? trail.slice(at + 1) : [];
    return true;
  };

  /** Sends `move`, or the latest trail point whose chord from the last send passes; false when none does. */
  const emitChecked = (move: WorldMove): boolean => {
    if (last === null || samePlace(last, move) || canMove(last, move)) return emit(move);
    for (let i = trail.length - 1; i >= 0; i--) {
      const point = trail[i]!;
      if (!samePlace(point, last) && canMove(last, point)) return emit({ ...point, moving: true });
    }
    return false;
  };

  return {
    update(state) {
      const move = quantise(state);
      // A turn: the direction of travel changed since the last frame; report the corner first.
      const direction: [number, number] = previous ? [sign(state.x - previous.x), sign(state.y - previous.y)] : [0, 0];
      const turning =
        state.moving &&
        previous !== null &&
        (direction[0] !== 0 || direction[1] !== 0) &&
        (previousDirection[0] !== 0 || previousDirection[1] !== 0) &&
        (direction[0] !== previousDirection[0] || direction[1] !== previousDirection[1]);
      if (turning && previous && last) {
        const corner = quantise({ ...previous, moving: true });
        if (!samePlace(corner, last)) emitChecked(corner);
      }
      if (direction[0] !== 0 || direction[1] !== 0) previousDirection = direction;
      if (!state.moving) previousDirection = [0, 0];
      previous = state;
      if (trail.length === 0 || !samePlace(trail.at(-1)!, move)) trail.push(move);

      if (last !== null && same(last, move)) return;
      // Walking: report position changes; stopped: report the stop or a turn, once.
      if (move.moving && last !== null && last.moving && samePlace(last, move)) return;
      if (now() - lastAt < intervalMs) return;
      emitChecked(move);
    },
    settled(state) {
      return last !== null && same(last, quantise(state));
    },
    reset(state) {
      last = quantise({ ...state, moving: false });
      trail = [];
      previous = null;
      previousDirection = [0, 0];
    },
  };
}
