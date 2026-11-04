import { Facing } from "@loft/protocol";
import { describe, expect, it } from "vitest";

import { createInterpolator, INTERPOLATION_DELAY_MS } from "./interpolation";

const at = (x: number, y = 0, moving = true) => ({ x, y, facing: Facing.RIGHT, moving });

describe("remote interpolation", () => {
  it("renders 100 ms in the past, linearly between the two bracketing samples", () => {
    expect(INTERPOLATION_DELAY_MS).toBe(100);
    const i = createInterpolator();
    i.push("u", 1000, at(0));
    i.push("u", 1050, at(10));
    i.push("u", 1100, at(20));
    expect(i.sample("u", 1125)).toMatchObject({ x: 5 });
    expect(i.sample("u", 1175)).toMatchObject({ x: 15 });
  });

  it("holds the oldest sample before the buffer and the newest after it (no extrapolation)", () => {
    const i = createInterpolator();
    i.push("u", 1000, at(0));
    i.push("u", 1050, at(10, 0, false));
    expect(i.sample("u", 1000)).toMatchObject({ x: 0 });
    expect(i.sample("u", 2000)).toMatchObject({ x: 10, moving: false });
    expect(i.sample("nobody", 2000)).toBeNull();
  });

  it("snaps instead of sliding across the map on a jump (elevator, correction, seat)", () => {
    const i = createInterpolator();
    i.push("u", 1000, at(0));
    i.push("u", 1050, at(300));
    expect(i.sample("u", 1100)).toMatchObject({ x: 300 });
    expect(i.sample("u", 1120)).toMatchObject({ x: 300 });
  });

  it("forgets people who left and keeps a bounded buffer", () => {
    const i = createInterpolator();
    for (let k = 0; k < 100; k++) i.push("u", 1000 + k * 50, at(k));
    expect(i.size("u")).toBeLessThanOrEqual(20);
    i.remove("u");
    expect(i.sample("u", 9999)).toBeNull();
  });
});
