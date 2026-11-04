import type { WorldMove } from "@/entities/world";

import type { SelfState } from "./locomotion";

/** At most one Move per tick (20 Hz). */
export const MOVE_INTERVAL_MS = 50;

export type MoveSender = {
  /** Called every frame with the predicted self state; sends when due. */
  update(state: SelfState): void;
  /** The authoritative position was applied (correction, snapshot, seat): nothing to report for it. */
  reset(state: SelfState): void;
  /** True when the server already has this (stopped) state: nothing left to send. */
  settled(state: SelfState): boolean;
};

/**
 * Turns the predicted self state into Move messages (client.proto Move): whole feet pixels (floored, so the
 * cell is the one the prediction checked), at most every 50 ms while walking, then one final `moving = false`.
 * A turn on the spot is sent once as a stopped Move.
 */
export function createMoveSender(options: {
  now: () => number;
  send: (move: WorldMove) => number;
  intervalMs?: number;
}): MoveSender {
  const { now, send, intervalMs = MOVE_INTERVAL_MS } = options;
  let last: WorldMove | null = null;
  let lastAt = -Infinity;

  const quantise = (s: SelfState): WorldMove => ({
    x: Math.floor(s.x),
    y: Math.floor(s.y),
    facing: s.facing,
    moving: s.moving,
  });
  const same = (a: WorldMove, b: WorldMove) =>
    a.x === b.x && a.y === b.y && a.facing === b.facing && a.moving === b.moving;

  return {
    update(state) {
      const move = quantise(state);
      if (last !== null && same(last, move)) return;
      // Walking: report position changes; stopped: report the stop or a turn, once.
      if (move.moving && last !== null && last.moving && last.x === move.x && last.y === move.y) return;
      if (now() - lastAt < intervalMs) return;
      if (send(move) > 0) {
        last = move;
        lastAt = now();
      }
    },
    settled(state) {
      return last !== null && same(last, quantise(state));
    },
    reset(state) {
      last = quantise({ ...state, moving: false });
    },
  };
}
