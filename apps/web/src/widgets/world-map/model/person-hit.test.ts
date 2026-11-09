import { describe, expect, it, vi } from "vitest";
import { routePersonClick } from "./person-hit";
import { hitTarget } from "./interaction";
import { loadTestMap } from "./testing/maps";
import type { Rect } from "./map-format";

const hall = await loadTestMap("hall-1f");
const studio = await loadTestMap("studio");
const corridor = await loadTestMap("floor-template");

const avatars = [
  { userId: "me", bounds: { x: 10, y: 10, width: 20, height: 30 } },
  { userId: "other", bounds: { x: 50, y: 10, width: 20, height: 30 } },
];
describe("avatar pointer routing", () => {
  it.each([[true, 55, "other"], [true, 15, null], [true, 100, null], [false, 55, null]] as const)("flag %s at %s hits %s", (enabled, x, expected) => {
    expect(hitTarget(hall, { x, y: 20 })).toBeNull();
    const clicked = vi.fn(), walk = vi.fn();
    routePersonClick({ map: hall, enabled, selfUserId: "me", avatars, point: { x, y: 20 }, onPerson: clicked, walk });
    if (expected) { expect(clicked).toHaveBeenCalledWith(expected); expect(walk).not.toHaveBeenCalled(); }
    else { expect(clicked).not.toHaveBeenCalled(); expect(walk).toHaveBeenCalledWith({ x, y: 20 }); }
  });
  it("picks the frontmost sprite and lets my own sprite walk even when overlapping", () => {
    const clicked = vi.fn(), walk = vi.fn();
    routePersonClick({ map: hall, enabled: true, selfUserId: "me", avatars: [...avatars, { userId: "me", bounds: avatars[1]!.bounds }], point: { x: 55, y: 20 }, onPerson: clicked, walk });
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
    routePersonClick({ map: hall, enabled: true, selfUserId: "me", avatars: order.map(userId => ({ userId, bounds })), point: { x: 55, y: 20 }, onPerson, walk });
    if (expected) { expect(onPerson).toHaveBeenCalledWith(expected); expect(walk).not.toHaveBeenCalled(); }
    else { expect(walk).toHaveBeenCalled(); expect(onPerson).not.toHaveBeenCalled(); }
  });
  it("honors the display order retained after an earlier depth reorder", () => {
    // Created A, B; a previous frame put A above B, and now both have equal depth.
    const displayOrder = ["b", "a"];
    const onPerson = vi.fn();
    routePersonClick({ map: hall, enabled: true, selfUserId: "me", avatars: displayOrder.map(userId => ({ userId, bounds })), point: { x: 55, y: 20 }, onPerson, walk: vi.fn() });
    expect(onPerson).toHaveBeenCalledWith("a");
  });
});

describe("real map interaction precedence over overlapping avatars", () => {
  const centre = (rect: Rect) => ({ x: rect.x + rect.width / 2, y: rect.y + rect.height / 2 });
  const publicDoor = hall.doors.find(door => door.target === "public-studio:1")!;
  const allocatedDoor = corridor.doors.find(door => door.target === "studio:2")!;
  const exit = studio.doors.find(door => door.target === "exit")!;
  it.each([
    ["public door", hall, centre(publicDoor.rect), { kind: "door", target: publicDoor.target }],
    ["allocated door", corridor, centre(allocatedDoor.rect), { kind: "door", target: allocatedDoor.target }],
    ["studio exit", studio, centre(exit.rect), { kind: "door", target: "exit" }],
    ["seat", hall, hall.seats[0]!, { kind: "seat", seatId: hall.seats[0]!.id }],
    ["computer", studio, centre(studio.computers[0]!), { kind: "computer" }],
    ["board", hall, centre(hall.boards[0]!), { kind: "board" }],
    ["elevator", hall, centre(hall.elevators[0]!), { kind: "elevator" }],
  ] as const)("forwards %s to the controller", (_name, map, point, target) => {
    expect(hitTarget(map, point)).toEqual(target);
    const onPerson = vi.fn(), walk = vi.fn();
    routePersonClick({ map, enabled: true, selfUserId: "me",
      avatars: [{ userId: "other", bounds: { x: point.x - 10, y: point.y - 10, width: 20, height: 30 } }],
      point, onPerson, walk });
    expect(walk).toHaveBeenCalledExactlyOnceWith(point);
    expect(onPerson).not.toHaveBeenCalled();
  });
});
