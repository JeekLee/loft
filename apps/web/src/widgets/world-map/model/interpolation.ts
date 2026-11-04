import type { Facing } from "@loft/protocol";

/** Remote avatars are drawn this far in the past, between two received positions (plan: 100 ms). */
export const INTERPOLATION_DELAY_MS = 100;
/** A jump longer than this between two samples is a teleport (elevator, seat, correction): snap. */
const SNAP_DISTANCE_PX = 96;
const MAX_SAMPLES = 20;
/** Server batches come every 50 ms (20 Hz tick); a longer silence means the person was standing still. */
const BATCH_INTERVAL_MS = 50;

export type RemoteSample = { x: number; y: number; facing: Facing; moving: boolean };
type Timed = RemoteSample & { t: number };

export type Interpolator = {
  push(userId: string, receivedAt: number, sample: RemoteSample): void;
  /** Position to draw at `now`, or null when nothing was received for that person. */
  sample(userId: string, now: number): RemoteSample | null;
  remove(userId: string): void;
  size(userId: string): number;
};

export function createInterpolator(delayMs = INTERPOLATION_DELAY_MS): Interpolator {
  const buffers = new Map<string, Timed[]>();
  return {
    push(userId, receivedAt, s) {
      let buffer = buffers.get(userId);
      const previous = buffer?.at(-1);
      if (!buffer || (previous && Math.hypot(s.x - previous.x, s.y - previous.y) > SNAP_DISTANCE_PX)) {
        buffer = [];
        buffers.set(userId, buffer);
      }
      // After a silence (> 2 batches; ordinary jitter stays below) the previous sample is old: re-anchor it one
      // batch before the new one, so the walk starts from where the person stood, not a batch ahead (M2).
      const last = buffer.at(-1);
      if (last && receivedAt - last.t > 2 * BATCH_INTERVAL_MS) buffer.push({ ...last, t: receivedAt - BATCH_INTERVAL_MS });
      buffer.push({ ...s, t: receivedAt });
      if (buffer.length > MAX_SAMPLES) buffer.splice(0, buffer.length - MAX_SAMPLES);
    },
    sample(userId, now) {
      const buffer = buffers.get(userId);
      if (!buffer || buffer.length === 0) return null;
      const at = now - delayMs;
      const first = buffer[0]!;
      if (buffer.length === 1 || at <= first.t) return strip(first);
      for (let i = 1; i < buffer.length; i++) {
        const b = buffer[i]!;
        if (at <= b.t) {
          const a = buffer[i - 1]!;
          const k = b.t === a.t ? 1 : (at - a.t) / (b.t - a.t);
          return { x: a.x + (b.x - a.x) * k, y: a.y + (b.y - a.y) * k, facing: b.facing, moving: b.moving };
        }
      }
      return strip(buffer.at(-1)!);
    },
    remove(userId) {
      buffers.delete(userId);
    },
    size(userId) {
      return buffers.get(userId)?.length ?? 0;
    },
  };
}

const strip = ({ x, y, facing, moving }: Timed): RemoteSample => ({ x, y, facing, moving });
