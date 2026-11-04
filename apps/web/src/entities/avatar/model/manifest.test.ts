import { describe, expect, it } from "vitest";

import { appearanceKey, parseAvatarManifest, resolveAppearance, sheetsFor } from "./manifest";

const raw = import.meta.glob<string>("../../../../public/assets/art/avatar/avatar-manifest.json", {
  query: "?raw",
  import: "default",
  eager: true,
});
const manifest = parseAvatarManifest(JSON.parse(Object.values(raw)[0]!));

describe("avatar manifest", () => {
  it("reads the layer order, frames and default from the art manifest", () => {
    expect(manifest.layerOrder).toEqual(["body", "outfit", "hair", "accessory"]);
    expect(manifest.directions).toEqual(["down", "left", "right", "up"]);
    expect(manifest.frame("right", "sit")).toEqual({ x: 96, y: 64, w: 32, h: 32 });
    expect(manifest.default).toEqual({ skin: "tone-2", hairStyle: "short", hairColor: "brown", outfit: "tee", accessory: "none" });
  });

  it("composites in manifest layer order: body → outfit → hair → accessory; `none` has no sheet", () => {
    const look = { skin: "tone-4", hairStyle: "bob", hairColor: "mint", outfit: "hoodie", accessory: "glasses" };
    expect(sheetsFor(manifest, look)).toEqual([
      "avatar/body/tone-4.png",
      "avatar/outfit/hoodie.png",
      "avatar/hair/bob-mint.png",
      "avatar/accessory/glasses.png",
    ]);
    expect(sheetsFor(manifest, { ...look, accessory: "none" })).toHaveLength(3);
  });

  it("replaces unknown or missing ids per axis with the manifest default (R11)", () => {
    const resolved = resolveAppearance(manifest, { skin: "tone-9", hairStyle: "", hairColor: "mint", outfit: "tee" });
    expect(resolved).toEqual({ skin: "tone-2", hairStyle: "short", hairColor: "mint", outfit: "tee", accessory: "none" });
    expect(sheetsFor(manifest, {})).toEqual(["avatar/body/tone-2.png", "avatar/outfit/tee.png", "avatar/hair/short-brown.png"]);
  });

  it("keys equal looks equally after resolving", () => {
    expect(appearanceKey(manifest, { skin: "nope" })).toBe(appearanceKey(manifest, manifest.default));
    expect(appearanceKey(manifest, { skin: "tone-1" })).not.toBe(appearanceKey(manifest, manifest.default));
  });

  it("rejects a manifest without the expected shape", () => {
    expect(() => parseAvatarManifest({ version: 2 })).toThrow();
  });
});
