import { describe, expect, it } from "vitest";

import { nextReconnectDelay } from "./backoff";

describe("nextReconnectDelay", () => {
  it("starts at 250..500ms for the first attempt", () => {
    expect(nextReconnectDelay(0, () => 0)).toBe(250);
    expect(nextReconnectDelay(0, () => 1)).toBe(500);
  });

  it("grows exponentially with the attempt count", () => {
    expect(nextReconnectDelay(1, () => 1)).toBe(1000);
    expect(nextReconnectDelay(3, () => 0)).toBe(2000);
  });

  it("caps the delay at 30s (Review Focus 5)", () => {
    expect(nextReconnectDelay(10, () => 1)).toBe(30_000);
    expect(nextReconnectDelay(20, () => 0)).toBe(15_000);
  });

  it("stays within the cap for very large attempt counts", () => {
    expect(nextReconnectDelay(10_000, () => 1)).toBe(30_000);
  });
});
