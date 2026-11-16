import { describe, expect, it } from "vitest";
import { placePopover } from "./popover-placement";

const bounds = { left: 0, top: 0, right: 1000, bottom: 800 };
const size = { width: 260, height: 200 };
describe("placePopover (R22: beside the click point, inside the map viewport)", () => {
  it("opens to the right of the click with a gap", () => expect(placePopover({ x: 300, y: 300 }, size, bounds)).toEqual({ left: 316, top: 284 }));
  it("flips to the left when the right side has no room", () => expect(placePopover({ x: 900, y: 300 }, size, bounds)).toEqual({ left: 624, top: 284 }));
  it("clamps into the viewport when neither side fits", () => expect(placePopover({ x: 130, y: 300 }, { width: 900, height: 200 }, bounds).left).toBe(0));
  it("clamps vertically near the bottom and the top", () => {
    expect(placePopover({ x: 300, y: 790 }, size, bounds).top).toBe(600);
    expect(placePopover({ x: 300, y: 2 }, size, bounds).top).toBe(0);
  });
  it("respects a viewport that does not start at the window origin (panel on the right)", () => {
    const narrowed = { left: 0, top: 60, right: 700, bottom: 800 };
    const placed = placePopover({ x: 650, y: 70 }, size, narrowed);
    expect(placed.left + size.width).toBeLessThanOrEqual(700);
    expect(placed.top).toBeGreaterThanOrEqual(60);
  });
});
