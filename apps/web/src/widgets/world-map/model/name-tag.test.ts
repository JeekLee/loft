import { describe, expect, it } from "vitest";
import { DEPTH, labelDepth } from "./depth";
import { layoutNameTag } from "./name-tag";

describe("away name tag rendering layout", () => {
  it.each([2, 3, 4])("keeps the away line beneath the name, above the avatar at zoom %s", zoom => {
    const bottom = 100;
    const height = 10 / zoom;
    const tag = layoutNameTag(144, bottom, true, height);
    expect(tag.awayY).toBe(bottom);
    expect(tag.nameY + height).toBeLessThan(tag.awayY!);
    expect(tag.awayY).toBeLessThan(144);
    expect(tag.depth).toBe(labelDepth(144));
    expect(tag.depth).toBeGreaterThan(DEPTH.vignette);
    expect(tag.depth).toBeLessThan(DEPTH.prompt);
  });
  it("removes the away line without changing the M8 label depth on return", () => {
    const active = layoutNameTag(144, 100, false, 5);
    const away = layoutNameTag(144, 100, true, 5);
    expect(active.awayY).toBeNull();
    expect(active.nameY).toBe(100);
    expect(active.depth).toBe(away.depth);
  });
});
