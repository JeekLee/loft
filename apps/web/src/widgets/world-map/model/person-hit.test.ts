import { describe, expect, it, vi } from "vitest";
import { routePersonClick } from "./person-hit";
const avatars = [
  { userId: "me", bounds: { x: 10, y: 10, width: 20, height: 30 }, depth: 1 },
  { userId: "other", bounds: { x: 50, y: 10, width: 20, height: 30 }, depth: 2 },
];
describe("avatar pointer routing", () => {
  it.each([[true, 55, "other"], [true, 15, null], [true, 100, null], [false, 55, null]] as const)("flag %s at %s hits %s", (enabled, x, expected) => {
    const clicked = vi.fn(), walk = vi.fn();
    routePersonClick({ enabled, selfUserId: "me", avatars, point: { x, y: 20 }, onPerson: clicked, walk });
    if (expected) { expect(clicked).toHaveBeenCalledWith(expected); expect(walk).not.toHaveBeenCalled(); }
    else { expect(clicked).not.toHaveBeenCalled(); expect(walk).toHaveBeenCalledWith({ x, y: 20 }); }
  });
  it("picks the frontmost sprite and lets my own sprite walk even when overlapping", () => {
    const clicked = vi.fn(), walk = vi.fn();
    routePersonClick({ enabled: true, selfUserId: "me", avatars: [...avatars, { userId: "me", bounds: avatars[1]!.bounds, depth: 3 }], point: { x: 55, y: 20 }, onPerson: clicked, walk });
    expect(walk).toHaveBeenCalled(); expect(clicked).not.toHaveBeenCalled();
  });
});
