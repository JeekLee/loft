export type RateLimiter = {
  /** True (and counted) when another action fits in the window; false (not counted) otherwise. */
  tryTake(): boolean;
  /** Whether another action fits now, without counting it (check, act, then `take()` on success). */
  canTake(): boolean;
  /** Counts an action that was done. */
  take(): void;
};

export type RateLimiterOptions = { max: number; windowMs: number; now: () => number };

/**
 * Sliding-window limiter: at most `max` accepted actions in any `windowMs`. Client-side soft limits mirror
 * the server's limits so people get a message instead of a server error; the server stays the authority.
 */
export function createRateLimiter({ max, windowMs, now }: RateLimiterOptions): RateLimiter {
  let taken: number[] = [];
  const canTake = () => {
    const t = now();
    taken = taken.filter((at) => t - at < windowMs);
    return taken.length < max;
  };
  const take = () => {
    taken.push(now());
  };
  return {
    tryTake() {
      if (!canTake()) return false;
      take();
      return true;
    },
    canTake,
    take,
  };
}
