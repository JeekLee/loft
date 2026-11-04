import { describe, expect, it } from "vitest";

import { parseAvatarManifest } from "./manifest";
import { nextDirection, randomLook } from "./look";

const raw = import.meta.glob<string>("../../../../public/assets/art/avatar/avatar-manifest.json", {
  query: "?raw",
  import: "default",
  eager: true,
});
const manifest = parseAvatarManifest(JSON.parse(Object.values(raw)[0]!));

describe("avatar look helpers", () => {
  it("exposes each axis with its i18n key and options in manifest order", () => {
    expect(manifest.axes.map((a) => a.id)).toEqual(["skin", "hairStyle", "hairColor", "outfit", "accessory"]);
    expect(manifest.axes.map((a) => a.options.length)).toEqual([5, 6, 8, 8, 5]);
    expect(manifest.axes[0]!.nameKey).toBe("avatar.axis.skin");
    expect(manifest.axes[4]!.options.map((o) => o.nameKey)).toContain("avatar.accessory.headphones");
  });

  it("randomLook picks one option of every axis from the injected random source", () => {
    expect(randomLook(manifest, () => 0)).toEqual(
      Object.fromEntries(manifest.axes.map((a) => [a.id, a.options[0]!.id])),
    );
    expect(randomLook(manifest, () => 0.9999)).toEqual(
      Object.fromEntries(manifest.axes.map((a) => [a.id, a.options.at(-1)!.id])),
    );
  });

  it("nextDirection turns the preview through all four directions", () => {
    const seen = [manifest.directions[0]!];
    for (let i = 0; i < 4; i++) seen.push(nextDirection(manifest, seen.at(-1)!));
    expect(new Set(seen.slice(0, 4))).toEqual(new Set(["down", "left", "right", "up"]));
    expect(seen[4]).toBe(seen[0]);
  });
});
