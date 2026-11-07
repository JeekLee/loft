import { StudioSlotState } from "@loft/protocol";
import { describe, expect, it } from "vitest";

import { doorPresentation, doorSpriteName, doorSprites, fitText, litDoorPlate } from "./doors";
import { color } from "@/shared/ui/tokens";
import { contrastRatio } from "@/shared/ui/tokens/contrast";
import { avatarDepth } from "./depth";
import { NIGHT_ALPHA } from "./lighting";
import { loadTestMap } from "./testing/maps";

describe("studio door sprites (Ruling R3)", () => {
  it("names the sprite by state and slot colour: 1 violet, 2 mint, 3 amber, 4 pink", () => {
    expect(doorSpriteName(1, StudioSlotState.OCCUPIED)).toBe("studio-door-occupied");
    expect(doorSpriteName(2, StudioSlotState.OCCUPIED)).toBe("studio-door-occupied-mint");
    expect(doorSpriteName(3, StudioSlotState.LOCKED)).toBe("studio-door-locked-amber");
    expect(doorSpriteName(4, StudioSlotState.LOCKED)).toBe("studio-door-locked-pink");
    expect(doorSpriteName(2, StudioSlotState.LOCKED)).toBe("studio-door-locked-mint");
    expect(doorSpriteName(1, StudioSlotState.LOCKED)).toBe("studio-door-locked");
    // Empty (or unknown) slots share the one dark plate.
    expect(doorSpriteName(3, StudioSlotState.EMPTY)).toBe("studio-door-empty");
    expect(doorSpriteName(4, StudioSlotState.UNSPECIFIED)).toBe("studio-door-empty");
    expect(doorSpriteName(7, StudioSlotState.OCCUPIED)).toBe("studio-door-occupied");
  });

  it("resolves each slot's door prop and every state's gid on the floor template", async () => {
    const map = await loadTestMap("floor-template");
    const doors = doorSprites(map);
    expect(doors.map((d) => d.slot)).toEqual([1, 2, 3, 4]);
    const second = doors[1]!;
    expect(map.tileImages.get(second.gidOf(StudioSlotState.LOCKED)!)?.url).toBe(
      "/assets/art/fixtures/studio-door-locked-mint.png",
    );
    expect(map.tileImages.get(second.gidOf(StudioSlotState.EMPTY)!)?.url).toBe("/assets/art/fixtures/studio-door-empty.png");
    expect(second.plate).toEqual({ x: 229, y: 38, width: 22, height: 8 });
    expect(second.prop.slot).toBe(2);
  });

  it("a state sprite missing from the tileset resolves to null, not silently to the placed sprite (review S6 M3)", async () => {
    const map = await loadTestMap("floor-template");
    const tileGids = new Map(map.tileGids);
    tileGids.delete("fixtures/studio-door-locked-mint");
    const [, second] = doorSprites({ ...map, tileGids });
    expect(second!.gidOf(StudioSlotState.LOCKED)).toBeNull();
    expect(second!.gidOf(StudioSlotState.OCCUPIED)).not.toBeNull();
  });

  it("has no slotted doors on the hall or the studio", async () => {
    expect(doorSprites(await loadTestMap("hall-1f"))).toEqual([]);
    expect(doorSprites(await loadTestMap("studio"))).toEqual([]);
  });
});

describe("nameplate text", () => {
  const width = (text: string) => [...text].length * 10;

  it("keeps a name that fits", () => {
    expect(fitText("솔의 방", 80, width)).toBe("솔의 방");
  });

  it("cuts a long name with an ellipsis (by code point, emoji safe)", () => {
    expect(fitText("아주 긴 작업실 이름", 50, width)).toBe("아주 긴…");
    expect(fitText("🎵🎵🎵🎵🎵🎵", 30, width)).toBe("🎵🎵…");
    expect(fitText("abc", 5, width)).toBe("…");
  });
});

describe("M12 customized doors", () => {
  it.each(["VIOLET", "MINT", "AMBER", "PINK", "SKY", "ORANGE", "LEAF", "BONE"])("uses explicit %s on any slot", (colour) => {
    const suffix = colour === "VIOLET" ? "" : `-${colour.toLowerCase()}`;
    expect(doorSpriteName(2, StudioSlotState.OCCUPIED, colour)).toBe(`studio-door-occupied${suffix}`);
    expect(doorSpriteName(1, StudioSlotState.LOCKED, colour)).toBe(`studio-door-locked${suffix}`);
    expect(doorSpriteName(1, StudioSlotState.EMPTY, colour)).toBe("studio-door-empty");
  });
  it("reads the photo rect from the selected tile metadata", async () => {
    const map = await loadTestMap("floor-template");
    const door = doorSprites(map)[0]!;
    expect(door.photoRect(StudioSlotState.OCCUPIED, "SKY")).toEqual({ x: 6, y: 18, width: 20, height: 20 });
    const gid = door.gidOf(StudioSlotState.OCCUPIED, "SKY")!;
    const tilePhotoRects = new Map(map.tilePhotoRects).set(gid, { x: 2, y: 3, width: 4, height: 5 });
    expect(doorSprites({ ...map, tilePhotoRects })[0]!.photoRect(StudioSlotState.OCCUPIED, "SKY")).toEqual({ x: 2, y: 3, width: 4, height: 5 });
    expect(door.photoRect(StudioSlotState.EMPTY)).toBeNull();
  });
});

it("flag off selects the original unframed door and slot default despite customization", async () => {
  const { doorPresentation } = await import("./doors");
  const presentation = doorPresentation(false, 1, StudioSlotState.OCCUPIED, "SKY");
  expect(presentation).toMatchObject({ sprite: "studio-door-occupied-legacy", textColor: "#ece6f5", depth: 3, showPhoto: false });
  expect(doorPresentation(true, 1, StudioSlotState.OCCUPIED, "SKY")).toMatchObject({ sprite: "studio-door-occupied-sky", textColor: "#15121d", showPhoto: true });
  expect(doorPresentation(true, 1, StudioSlotState.EMPTY, "SKY").depth).toBe(3);

});

// avatarDepth is increasing for y >= 0, so y=0 proves the entire walkable band.
it.each([false, true])("all door parts stay below every walkable avatar (management=%s)", (enabled) => {
  for (const state of Object.values(StudioSlotState).filter((v): v is StudioSlotState => typeof v === "number")) {
    for (const plate of ["", ...Object.keys(color.doorPlate)]) {
      for (const slot of [1, 2, 3, 4]) {
        const { depth } = doorPresentation(enabled, slot, state, plate);
        for (const offset of [0, 0.1, 0.2, 0.5]) expect(depth + offset).toBeLessThan(avatarDepth(0));
      }
    }
  }
});

it.each(Object.keys(color.doorPlate))("compensated %s plate keeps AA INK contrast after night tint", (plate) => {
  const fill = litDoorPlate(1, plate);
  const ink = Number.parseInt(color.bg.slice(1), 16);
  const tinted = [16, 8, 0].map(shift => Math.round(((fill >> shift) & 255) * (1 - NIGHT_ALPHA) + ((ink >> shift) & 255) * NIGHT_ALPHA));
  const hex = "#" + tinted.map(c => c.toString(16).padStart(2, "0")).join("");
  expect(contrastRatio(color.bg, hex)).toBeGreaterThanOrEqual(4.5);
});
