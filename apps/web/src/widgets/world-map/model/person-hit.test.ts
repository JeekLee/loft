import { describe, expect, it, vi } from "vitest";
import { routePersonClick } from "./person-hit";
const avatars = [
  { userId: "me", bounds: { x: 10, y: 10, width: 20, height: 30 } },
  { userId: "other", bounds: { x: 50, y: 10, width: 20, height: 30 } },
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
    routePersonClick({ enabled: true, selfUserId: "me", avatars: [...avatars, { userId: "me", bounds: avatars[1]!.bounds }], point: { x: 55, y: 20 }, onPerson: clicked, walk });
    expect(walk).toHaveBeenCalled(); expect(clicked).not.toHaveBeenCalled();
  });
});

// Engine supplies the actual back-to-front display list, including its stable tie ordering.
describe("rendered order rather than numeric depth or creation order", () => {
  const bounds = { x: 50, y: 10, width: 20, height: 30 };
  it.each([
    [["a", "b"], "b"],
    [["other", "me"], null],
    [["me", "other"], "other"],
  ] as const)("rendered %j selects %s", (order, expected) => {
    const onPerson = vi.fn(), walk = vi.fn();
    routePersonClick({ enabled: true, selfUserId: "me", avatars: order.map(userId => ({ userId, bounds })), point: { x: 55, y: 20 }, onPerson, walk });
    if (expected) { expect(onPerson).toHaveBeenCalledWith(expected); expect(walk).not.toHaveBeenCalled(); }
    else { expect(walk).toHaveBeenCalled(); expect(onPerson).not.toHaveBeenCalled(); }
  });
  it("honors the display order retained after an earlier depth reorder", () => {
    // Created A, B; a previous frame put A above B, and now both have equal depth.
    const displayOrder = ["b", "a"];
    const onPerson = vi.fn();
    routePersonClick({ enabled: true, selfUserId: "me", avatars: displayOrder.map(userId => ({ userId, bounds })), point: { x: 55, y: 20 }, onPerson, walk: vi.fn() });
    expect(onPerson).toHaveBeenCalledWith("a");
  });
});

// Doors remain usable when another person stands in their approach area.
it("routes a door click past an overlapping avatar", () => {
  const onPerson = vi.fn(), walk = vi.fn();
  routePersonClick({ enabled: true, selfUserId: "me", avatars, point: { x: 55, y: 20 },
    door: true, onPerson, walk });
  expect(walk).toHaveBeenCalledWith({ x: 55, y: 20 });
  expect(onPerson).not.toHaveBeenCalled();
});
