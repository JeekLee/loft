import { expect, it } from "vitest";
import { litMapRegions, plateLightCutouts } from "./lighting";

it("preserves every lit pixel except the exact chamfered emissive plate surfaces", () => {
  const cutouts = [
    ...plateLightCutouts({ x: 5, y: 6, width: 22, height: 8 }),
    ...plateLightCutouts({ x: 40, y: 6, width: 22, height: 8 }),
  ];
  const regions = litMapRegions(80, 40, cutouts);
  const contains = (r: { x: number; y: number; width: number; height: number }, x: number, y: number) =>
    x >= r.x && x < r.x + r.width && y >= r.y && y < r.y + r.height;
  for (let y = 0; y < 40; y++) for (let x = 0; x < 80; x++) {
    const excluded = cutouts.some(r => contains(r, x, y));
    expect(regions.filter(r => contains(r, x, y))).toHaveLength(excluded ? 0 : 1);
  }
});

it("restores all lighting when the last filled door becomes empty or management is off", () => {
  expect(litMapRegions(544, 256, [])).toEqual([{ x: 0, y: 0, width: 544, height: 256 }]);
});
