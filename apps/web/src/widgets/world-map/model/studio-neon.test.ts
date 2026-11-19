import { NeonSign } from "@loft/protocol";
import { expect, it } from "vitest";
import { createNeonFlicker, neonLayout } from "./studio-neon";
import { loadTestMap } from "./testing/maps";

it("places lit signs over allocated doors only, within door width", async () => {
  const map = await loadTestMap("floor-template");
  const slots = { 1: { studioId: "a" }, 2: { studioId: "b" } };
  const signs = neonLayout(map, slots, { a: NeonSign.LIVE, b: NeonSign.LISTEN, hall: NeonSign.LIVE });
  expect(signs.map(s => s.text)).toEqual(["LIVE", "LISTEN"]);
  for (const sign of signs) {
    const door = map.props.find(p => p.slot === (sign.studioId === "a" ? 1 : 2))!;
    expect(sign.x).toBe(door.x + door.width / 2);
    expect(sign.y).toBeLessThan(door.y);
    expect(sign.width).toBeLessThanOrEqual(door.width);
  }
  expect(neonLayout(map, slots, {})).toEqual([]);
});
it("places public signs on the two hall doors, never the hall or room exit", async () => {
  const signs = neonLayout(await loadTestMap("hall-1f"), {}, { "public-1": NeonSign.LISTEN, "public-2": NeonSign.LIVE, hall: NeonSign.LIVE });
  expect(signs.map(s => s.studioId)).toEqual(["public-1", "public-2"]);
  expect(neonLayout(await loadTestMap("studio"), {}, { "public-1": NeonSign.LIVE })).toEqual([]);
});
it("dims one frame per independently randomized 8–20 second interval", () => {
  let now = 0;
  const values = [0, 1, 0.5];
  const flicker = createNeonFlicker({ now: () => now, random: () => values.shift() ?? 0 });
  expect(flicker.alpha("a", false)).toBe(1);
  expect(flicker.alpha("b", false)).toBe(1);
  now = 7999; expect(flicker.alpha("a", false)).toBe(1);
  now = 8000; expect(flicker.alpha("a", false)).toBe(0.25);
  expect(flicker.alpha("a", false)).toBe(1);
  now = 19999; expect(flicker.alpha("b", false)).toBe(1);
  now = 20000; expect(flicker.alpha("b", false)).toBe(0.25);
  now = 22000; expect(flicker.alpha("a", false)).toBe(0.25);
});
it("never flickers in reduced motion and forgets removed signs", () => {
  let now = 0;
  const flicker = createNeonFlicker({ now: () => now, random: () => 0 });
  expect(flicker.alpha("a", false)).toBe(1);
  now = 8000; expect(flicker.alpha("a", true)).toBe(1);
  expect(flicker.alpha("a", false)).toBe(1);
  flicker.retain([]);
  now = 16000; expect(flicker.alpha("a", false)).toBe(1);
});
