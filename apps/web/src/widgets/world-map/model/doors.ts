import { StudioSlotState } from "@loft/protocol";

import { color } from "@/shared/ui/tokens";
import { DEPTH } from "./depth";
import { resolveDoorPlate } from "@/shared/lib/studio";

import type { MapModel, MapProp, Rect } from "./map-format";

/**
 * Studio doors on an allocated floor (M4, Ruling R3): the door prop and the name plate share the door `slot`
 * (1..4). The sprite follows the slot's state — `studio-door-empty` (dark plate), `studio-door-occupied[-c]`,
 * `studio-door-locked[-c]` — with the plate colour by slot: 1 violet (no suffix), 2 mint, 3 amber, 4 pink.
 * M12 explicit plateColor overrides the slot default (eight art-palette colours).
 * Sprites are found by tileset + tile name (loft-art), never by number.
 */
const DOOR_TILESET = "fixtures";
export function doorSpriteName(slot: number, state: StudioSlotState, plateColor = "", studioManagement = true): string {
  const selected = resolveDoorPlate(slot, studioManagement ? plateColor : "");
  const colour = selected === "VIOLET" ? "" : `-${selected.toLowerCase()}`;
  switch (state) {
    case StudioSlotState.OCCUPIED:
      return `studio-door-occupied${colour}${studioManagement ? "" : "-legacy"}`;
    case StudioSlotState.LOCKED:
      return `studio-door-locked${colour}${studioManagement ? "" : "-legacy"}`;
    default:
      return "studio-door-empty";
  }
}

export type DoorSprite = {
  slot: number;
  /** The door prop as placed on the map (its position and size). */
  prop: MapProp;
  /** Where the studio name goes; null when the map has no plate for this slot. */
  plate: Rect | null;
  /** Gid of the sprite for a state; null when the tileset has no tile of that name (the caller reports it). */
  gidOf(state: StudioSlotState, plateColor?: string, studioManagement?: boolean): number | null;
  photoRect(state: StudioSlotState, plateColor?: string): Rect | null;
};

/** The map's slotted studio doors in slot order (floor template only; none on the hall or in a studio). */
export function doorSprites(map: MapModel): DoorSprite[] {
  return map.props
    .filter((prop): prop is MapProp & { slot: number } => prop.slot !== null)
    .sort((a, b) => a.slot - b.slot)
    .map((prop) => ({
      slot: prop.slot,
      prop,
      plate: map.nameplates.find((p) => p.slot === prop.slot)?.rect ?? null,
      gidOf: (state: StudioSlotState, plateColor?: string, studioManagement = true) => map.tileGids.get(`${DOOR_TILESET}/${doorSpriteName(prop.slot, state, plateColor, studioManagement)}`) ?? null,
      photoRect: (state: StudioSlotState, plateColor?: string) => {
        const gid = map.tileGids.get(`${DOOR_TILESET}/${doorSpriteName(prop.slot, state, plateColor)}`);
        return gid === undefined ? null : map.tilePhotoRects?.get(gid) ?? null;
      },
    }));
}

const ELLIPSIS = "…";

/** `text` cut to fit `maxWidth` (by `measure`), ending in "…" when cut; code points, so emoji stay whole. */
export function fitText(text: string, maxWidth: number, measure: (text: string) => number): string {
  if (measure(text) <= maxWidth) return text;
  const chars = [...text];
  for (let n = chars.length - 1; n > 0; n--) {
    const candidate = chars.slice(0, n).join("").trimEnd() + ELLIPSIS;
    if (measure(candidate) <= maxWidth) return candidate;
  }
  return ELLIPSIS;
}

/** R-HF-DOOR-2: lighten only the plate fill before the shared night tint.
 * A 70% white mix preserves each hue and keeps INK text above 4.5:1 after the 42% tint.
 * This is a lighting overlay; generated palette sprites remain unchanged.
 */
export function litDoorPlate(slot: number, plateColor = ""): number {
  const rgb = Number.parseInt(color.doorPlate[resolveDoorPlate(slot, plateColor)].slice(1), 16);
  return [16, 8, 0].reduce((result, shift) => {
    const channel = (rgb >> shift) & 255;
    return result | (Math.round(channel + (255 - channel) * 0.7) << shift);
  }, 0);
}

/** R-HF-DOOR-1: all door parts are wall-mounted, below every avatar and the night tint. */
export function doorPresentation(studioManagement: boolean, slot: number, state: StudioSlotState, plateColor = "") {
  const filled = state === StudioSlotState.OCCUPIED || state === StudioSlotState.LOCKED;
  return { sprite: doorSpriteName(slot, state, plateColor, studioManagement),
    textColor: studioManagement && filled ? color.bg : color.text.DEFAULT,
    depth: DEPTH.wall,
    plateFill: studioManagement && filled ? litDoorPlate(slot, plateColor) : null,
    showPhoto: studioManagement && filled };
}
