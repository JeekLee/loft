export type RateLimiter = {
  /** True (and counted) when another action fits in the window; false (not counted) otherwise. */
  tryTake(): boolean;
};

export type RateLimiterOptions = { max: number; windowMs: number; now: () => number };

/**
 * Sliding-window limiter: at most `max` accepted actions in any `windowMs`. Client-side soft limits mirror
 * the server's limits so people get a message instead of a server error; the server stays the authority.
 */
export function createRateLimiter({ max, windowMs, now }: RateLimiterOptions): RateLimiter {
  let taken: number[] = [];
  return {
    tryTake() {
      const t = now();
      taken = taken.filter((at) => t - at < windowMs);
      if (taken.length >= max) return false;
      taken.push(t);
      return true;
    },
  };
}
