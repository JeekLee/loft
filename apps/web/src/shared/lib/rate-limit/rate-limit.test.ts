import { describe, expect, it } from "vitest";

import { createRateLimiter } from "./rate-limit";

describe("createRateLimiter", () => {
  it("allows `max` actions per sliding window", () => {
    let t = 0;
    const limiter = createRateLimiter({ max: 2, windowMs: 1000, now: () => t });
    expect(limiter.tryTake()).toBe(true);
    t = 100;
    expect(limiter.tryTake()).toBe(true);
    t = 500;
    expect(limiter.tryTake()).toBe(false);
    t = 999;
    expect(limiter.tryTake()).toBe(false);
    t = 1000;
    expect(limiter.tryTake()).toBe(true); // the first one left the window
    t = 1099;
    expect(limiter.tryTake()).toBe(false);
  });

  it("does not count refused attempts", () => {
    let t = 0;
    const limiter = createRateLimiter({ max: 1, windowMs: 1000, now: () => t });
    limiter.tryTake();
    t = 900;
    limiter.tryTake();
    t = 1000;
    expect(limiter.tryTake()).toBe(true);
  });

  it("can check before acting and count only what was done", () => {
    let t = 0;
    const limiter = createRateLimiter({ max: 1, windowMs: 1000, now: () => t });
    expect(limiter.canTake()).toBe(true);
    expect(limiter.canTake()).toBe(true);
    limiter.take();
    expect(limiter.canTake()).toBe(false);
    t = 1000;
    expect(limiter.canTake()).toBe(true);
  });
});
