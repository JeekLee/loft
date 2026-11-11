import { readFileSync } from "node:fs";
import { expect, it } from "vitest";
import { studioDesigns } from "./designs";

it.each(["default", "listening", "recording", "vinyl", "live"])("keeps %s seat copy aligned with generated art", (id) => {
  const design = studioDesigns.find((entry) => entry.id === id)!;
  const map = JSON.parse(readFileSync(new URL(`../../../../public/assets/art/maps/${design.mapId}.json`, import.meta.url), "utf8"));
  const seats = map.layers.flatMap((layer: { objects?: { type?: string; class?: string }[] }) => layer.objects ?? []).filter((object: { type?: string; class?: string }) => object.type === "seat" || object.class === "seat");
  expect(seats).toHaveLength(design.seats);
});
